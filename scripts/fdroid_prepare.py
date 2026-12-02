#!/usr/bin/env python3
"""Prepare only F-Droid packaging inputs; never alter compiled Go sources."""
from __future__ import annotations

import fnmatch
import json
import os
import re
import shutil
import stat
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
INPUT_FIELDS = (
    'GoFiles', 'CgoFiles', 'CFiles', 'CXXFiles', 'MFiles', 'HFiles', 'FFiles',
    'SFiles', 'SwigFiles', 'SwigCXXFiles', 'SysoFiles', 'EmbedFiles',
)
PRUNE_DIR_NAMES = frozenset({'testdata', 'tests'})
PRUNE_MODULE_DIR_PATTERNS = (
    'github.com/!proton!mail/go-srp@*/dist',
    'github.com/golang-jwt/jwt/v*@*/test',
    'github.com/google/flatbuffers@*/android',
    'github.com/google/flatbuffers@*/dart',
    'github.com/google/flatbuffers@*/kotlin',
    'github.com/google/flatbuffers@*/rust',
    '*/fuzz/*/corpus',
    '*/internal/fuzz/*',
)
PRUNE_FILE_NAMES = frozenset({'package.json'})


def resolve_rclone_dir(root: Path = ROOT) -> Path:
    """Prefer the tracked rclone/src submodule; fall back to rclone/cache/rclone-src."""
    submodule = root / 'rclone/src'
    if (submodule / '.git').exists():
        return submodule
    return root / 'rclone/cache/rclone-src'


def production_inputs(root: Path = ROOT, rclone_dir: Path | None = None, modules_dir: Path | None = None) -> set[Path]:
    """Protect every production Go source/embed on all four packaged ABIs."""
    rclone_dir = rclone_dir or resolve_rclone_dir(root)
    modules_dir = modules_dir or (root / 'rclone/cache/gopath/pkg/mod')
    build_script = (root / 'rclone/build.gradle').read_text()
    match = re.search(r"['\"]-tags['\"]\s*,\s*['\"]([^'\"]+)['\"]", build_script)
    if not match or 'nogui' not in match.group(1).replace(',', ' ').split():
        raise SystemExit('The actual Gradle native build must use the nogui tag')
    tags = match.group(1)
    inputs: set[Path] = set()
    decoder = json.JSONDecoder()
    for arch in ('arm', 'arm64', '386', 'amd64'):
        env = dict(os.environ, GOPATH=str(modules_dir.parent.parent), GOMODCACHE=str(modules_dir),
                   GOOS='linux', GOARCH=arch, CGO_ENABLED='0',
                   GOTOOLCHAIN='local', GOPROXY='off', GOSUMDB='off')
        if arch == 'arm':
            env['GOARM'] = '7'
        output = subprocess.check_output([
            'go', 'list', '-deps', '-tags', tags,
            '-json=' + ','.join(('ImportPath', 'Dir', *INPUT_FIELDS)), '.',
        ], cwd=rclone_dir, env=env, text=True)
        position = 0
        while position < len(output):
            while position < len(output) and output[position].isspace():
                position += 1
            if position == len(output):
                break
            package, position = decoder.raw_decode(output, position)
            if package.get('ImportPath') == 'github.com/rclone/rclone/cmd/gui':
                raise SystemExit('GUI is still a production dependency; select the nogui release')
            for field in INPUT_FIELDS:
                inputs.update((Path(package['Dir']) / name).resolve()
                              for name in package.get(field, []))
    return inputs


def build_protected_dirs(modules_dir: Path, protected: set[Path]) -> set[Path]:
    """Return every directory inside modules_dir that contains a protected input."""
    modules_dir = modules_dir.resolve()
    protected_dirs: set[Path] = set()
    for path in protected:
        for parent in path.parents:
            if parent == modules_dir or not parent.is_relative_to(modules_dir):
                break
            protected_dirs.add(parent)
    return protected_dirs


def discover_prune_targets(
    modules_dir: Path,
    protected: set[Path],
    protected_dirs: set[Path] | None = None,
) -> list[Path]:
    """Discover unused fixture/foreign-binding paths without hardcoded module versions."""
    modules_dir = modules_dir.resolve()
    if protected_dirs is None:
        protected_dirs = build_protected_dirs(modules_dir, protected)

    targets: list[Path] = []
    # Module ZIPs are redundant after extraction; preserve .ziphash provenance.
    download_cache = modules_dir / 'cache/download'
    if download_cache.is_dir():
        targets.extend(sorted(download_cache.rglob('*.zip')))

    cache_root = modules_dir / 'cache'
    for dirpath_str, dirnames, filenames in os.walk(modules_dir, topdown=True, followlinks=False):
        dirpath = Path(dirpath_str)
        if dirpath == cache_root or dirpath.is_relative_to(cache_root):
            dirnames[:] = []
            continue

        kept_dirs: list[str] = []
        for dirname in sorted(dirnames):
            candidate = dirpath / dirname
            if candidate == cache_root or candidate.is_symlink():
                continue
            rel = candidate.relative_to(modules_dir).as_posix()
            is_prunable_dir = (
                dirname in PRUNE_DIR_NAMES
                or any(fnmatch.fnmatch(rel, pat) for pat in PRUNE_MODULE_DIR_PATTERNS)
            )
            if is_prunable_dir and candidate not in protected_dirs and candidate not in protected:
                targets.append(candidate)
            else:
                kept_dirs.append(dirname)
        dirnames[:] = kept_dirs

        for filename in sorted(filenames):
            candidate = dirpath / filename
            if candidate.is_symlink() or candidate in protected:
                continue
            if filename in PRUNE_FILE_NAMES or filename.endswith('.zip'):
                targets.append(candidate)

    return sorted(set(targets))


def _ensure_writable_in_modules(path: Path, modules_dir: Path) -> None:
    """Grant owner write permission inside modules_dir for read-only Go caches."""
    if path.is_symlink():
        raise SystemExit(f'Refusing chmod through a symlink: {path}')
    resolved = path.resolve()
    if not resolved.is_relative_to(modules_dir):
        raise SystemExit(f'Refusing chmod outside the module cache: {resolved}')
    mode = os.lstat(resolved).st_mode
    add_bits = stat.S_IWUSR | (stat.S_IXUSR if stat.S_ISDIR(mode) else 0)
    os.chmod(resolved, stat.S_IMODE(mode) | add_bits)


def _remove_target(target: Path, modules_dir: Path) -> None:
    def _handle_err(func, path_str, _exc):
        failed = Path(path_str)
        if failed.parent != modules_dir and failed.parent.is_relative_to(modules_dir):
            _ensure_writable_in_modules(failed.parent, modules_dir)
        if failed.exists() and not failed.is_symlink():
            _ensure_writable_in_modules(failed, modules_dir)
        func(path_str)

    if target.is_dir():
        if sys.version_info >= (3, 12):
            shutil.rmtree(target, onexc=_handle_err)
        else:
            shutil.rmtree(target, onerror=_handle_err)
    elif target.exists():
        try:
            target.unlink()
        except PermissionError:
            if target.parent != modules_dir and target.parent.is_relative_to(modules_dir):
                _ensure_writable_in_modules(target.parent, modules_dir)
            _ensure_writable_in_modules(target, modules_dir)
            target.unlink()


def prune_fixtures(root: Path = ROOT, rclone_dir: Path | None = None, modules_dir: Path | None = None) -> int:
    modules_dir = modules_dir or (root / 'rclone/cache/gopath/pkg/mod')
    if not modules_dir.is_dir() or modules_dir.resolve() != modules_dir:
        raise SystemExit('Expected a disposable module cache inside the source checkout')
    protected = production_inputs(root=root, rclone_dir=rclone_dir, modules_dir=modules_dir)
    protected_dirs = build_protected_dirs(modules_dir, protected)
    targets = discover_prune_targets(modules_dir, protected, protected_dirs)
    for target in targets:
        if (
            target == modules_dir
            or not target.is_relative_to(modules_dir)
            or target.is_symlink()
            or target.resolve() != target
        ):
            raise SystemExit(f'Refusing cleanup outside the module cache or through a symlink: {target}')
        if target in protected or target in protected_dirs:
            raise SystemExit(f'Cleanup would remove a production input: {target}')
    for target in targets:
        _remove_target(target, modules_dir)
    if production_inputs(root=root, rclone_dir=rclone_dir, modules_dir=modules_dir) != protected:
        raise SystemExit('Production Go input list changed during cleanup')
    print(f'Pruned {len(targets)} unused fixture/foreign-binding paths; all ABI inputs unchanged')
    return len(targets)


if __name__ == '__main__':
    prune_fixtures()
