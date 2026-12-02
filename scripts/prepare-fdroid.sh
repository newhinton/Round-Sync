#!/usr/bin/env bash
# Run in the network-enabled preparation phase, before the offline rebuild.
set -euo pipefail
prune_fixtures=false
case "${1-}" in
    --prune-fixtures) prune_fixtures=true; shift ;;
esac
if (( $# )); then
    echo 'Usage: bash scripts/prepare-fdroid.sh [--prune-fixtures]' >&2
    exit 2
fi
repo_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
cd "$repo_dir"

required_go=$(sed -n 's/^de\.schuelken\.cloudbridge\.goVersion=//p' gradle.properties | tr -d '\r')
actual_go=$(GOTOOLCHAIN=local go version | awk '{print $3}')
if [[ "$actual_go" != "go$required_go" ]]; then
    echo "Use Go $required_go on PATH (found $actual_go); match the GitHub release toolchain." >&2
    exit 1
fi

required_rclone_ref=$(sed -n 's/^de\.schuelken\.cloudbridge\.rCloneRef=//p' gradle.properties | tr -d '\r')
if [[ ! "$required_rclone_ref" =~ ^[0-9a-f]{40}$ ]]; then
    echo "de.schuelken.cloudbridge.rCloneRef must be a full 40-character SHA (got: $required_rclone_ref)." >&2
    exit 1
fi

if [[ -e "$repo_dir/rclone/src/.git" ]]; then
    source_dir="$repo_dir/rclone/src"
    actual_rclone_ref=$(git -C "$source_dir" rev-parse HEAD)
    if [[ "$actual_rclone_ref" != "$required_rclone_ref" ]]; then
        echo "rclone/src submodule is at $actual_rclone_ref, expected $required_rclone_ref." >&2
        exit 1
    fi
else
    GOTOOLCHAIN=local ./gradlew :rclone:checkoutRclone -PunsignedRelease=true --no-daemon --console=plain
    source_dir="$repo_dir/rclone/cache/rclone-src"
fi

if [[ -n "$(git -C "$source_dir" status --porcelain --untracked-files=all)" ]]; then
    echo 'The pinned rclone checkout must be clean before preparation.' >&2
    exit 1
fi
(
    cd "$source_dir"
    # Keep the compiler outside this cache: downloaded toolchain binaries would
    # otherwise enter F-Droid's source scan and source archive.
    export GOPATH="$repo_dir/rclone/cache/gopath" GOTOOLCHAIN=local
    if "$prune_fixtures"; then
        # Keep this disposable module cache writable for the scanner preparation.
        export GOFLAGS=-modcacherw GOMODCACHE="$GOPATH/pkg/mod"
    fi
    go mod download
)
if "$prune_fixtures"; then
    python3 scripts/fdroid_prepare.py
fi
echo 'Source and Go modules prepared. Next: an unsigned rebuild with -PrcloneOffline=true.'
