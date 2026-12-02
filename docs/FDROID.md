# F-Droid publishing progress and procedure

## Status — 2 December 2026 (Track B hardening for v1.1.2)

[MR !56366](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/56366) remains
open on `v1.0.6` (`32710`) with a passing CI pipeline since 11 November 2026.
To remove the remaining review friction before cutting `v1.1.2` and pinging
`@linsui`, the repository now implements the full Track B packaging cleanup:

- **GitHub CI aligned to JDK 21** (matching F-Droid's default Debian trixie
  JDK), removing the Debian bookworm JDK 17 `sudo` workaround.
- **`rclone/src` tracked as a Git submodule** pinned to
  `de.schuelken.cloudbridge.rCloneRef`, eliminating runtime `git clone` and
  `./gradlew` execution from `prebuild`.
- **Single-ABI Gradle builds (`-PtargetAbi=<abi>`)** supporting four per-ABI
  F-Droid build entries (`armeabi-v7a` `+6`, `arm64-v8a` `+7`, `x86` `+8`,
  `x86_64` `+9`, ~30–33 MB each instead of one 110 MB universal APK).
- **Source-built Go (`srclibs: go@go1.26.0`)** via
  `de.schuelken.cloudbridge.goExecutable`, dropping the precompiled Go tarball
  and the Gradle GitHub-API download workaround from `sudo`.
- **Version-agnostic fixture pruning** in `scripts/fdroid_prepare.py` and glob
  `scanignore` for `x/net@*/publicsuffix/data/{nodes,children}`, unlocking
  `AutoUpdateMode: Version`, `UpdateCheckMode: Tags ^v[\d.]+$`, and
  `VercodeOperation` (`%c + 6`..`%c + 9`).

After tagging and verifying `v1.1.2`, update MR `!56366` with the four enabled
per-ABI entries pinned to the full release SHA, verify all four per-ABI
reproducible builds (`apksigcopier compare --unsigned` and F-Droid CI), update
the MR checklist/description, and post a reply pinging `@linsui`.

## Earlier status — 11 November 2026 (initial v1.0.5 submission, later updated to v1.0.6)

CloudBridge **1.0.5** was initially submitted to official F-Droid. The app is
**not listed yet**: inclusion review, acceptance and repository publication
remain pending. The merge-request pipeline passed. A maintainer closed the
request on 8 November because its description did not follow the required
template. The description and title were corrected, and linsui reopened the
merge request on 9 November. Their open review thread asked for the build
preparation helper to live in CloudBridge itself. MR `!56366` was subsequently
updated from `v1.0.5` (`32650`) to `v1.0.6` (`32710`, commit
`ccea16c3645a0d2b3cadea38eda90531153f5169`) with the helper moved upstream into
`scripts/fdroid_prepare.py`.

Initial local v1.0.6 validation: preparation passed with Go 1.26.0 and the exact
pinned rclone checkout, with the same production inputs before and after
cleanup on all four ABIs. The offline unsigned OSS release build and release
lint passed. The universal and four split APKs had the expected package,
version and version codes (32710 and 32716–32719).

- [Packaging merge request !56366](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/56366)
- [Original packaging request #4754](https://gitlab.com/fdroid/rfp/-/work_items/4754)
- [Passed pre-submission pipeline: all nine jobs](https://gitlab.com/thies.schuelken/fdroiddata/-/pipelines/3041762458)
- [Merge-request pipeline](https://gitlab.com/thies.schuelken/fdroiddata/-/pipelines/3042051820)
- [Published v1.0.5 release](https://github.com/thies2005/CloudBridge/releases/tag/v1.0.5)

The initial v1.0.5 application source was
`ca270e3b54911291f1d8c75ef6343e53834b96b7` (universal APK/AAB version code
**32650**); the current live MR `!56366` entry is `v1.0.6` (`32710`, commit
`ccea16c3645a0d2b3cadea38eda90531153f5169`) with application ID
`de.schuelken.cloudbridge`.

## What has been completed

The source scan, full unsigned Android build, APK scanner and signed-APK
verification passed. Local comparison also passed using both
`apksigcopier compare --unsigned` and F-Droid's own APK comparator. Published
APK/AAB identities, signatures and release checksums were verified.

The Android build uses the pinned rclone fork with `noselfupdate,nogui`, omitting
the unused embedded browser GUI. The packaging helper checks all four ABI
dependency graphs and protects production compiler/embedded inputs before
removing unused dependency fixtures and foreign-language bindings. Narrow scanner
exceptions cover tracked test fixtures, the uncompiled GUI archive and two
non-executable publicsuffix lookup tables. Automated checks do not replace
F-Droid's license and inclusion review.

The existing developer signing certificate is retained:

```text
a352eceb86e3d2fdd6a68ff68ab0637e978b843c8d885fa79e87e16b0cd06993
```

Per-ABI `binary:` entries (replacing the earlier top-level `Binaries`) and
`AllowedAPKSigningKeys` require the original developer-signed APK to match the
source rebuild. F-Droid receives no private signing key.

## Template correction and remaining review items

The original description used custom build/validation sections and omitted the
required new-app checklist. Successful CI did not satisfy that submission
requirement. The correction uses the [official new-app template](https://gitlab.com/fdroid/fdroiddata/-/blob/master/.gitlab/merge_request_templates/Default.md),
retains all 28 items in order, embeds release screenshots and links dated
CloudBridge development history. The exact corrected description is saved in
[FDROID_MR.md](FDROID_MR.md).

All 19 Reports-tab entries are explained: three minor permission notices and
16 informational entries covering permissions, reproducible APK, optimizer,
ABI/size, certificate and localized Fastlane metadata. The recipe and published
release were not changed for this description-only correction.

In the archived v1.0.5 MR description ([FDROID_MR.md](FDROID_MR.md)), three
boxes were left unchecked rather than claiming unsupported compliance:
full inclusion-policy compliance, external rclone fetched rather than a Git
submodule, and universal-only F-Droid distribution rather than separate ABI
entries. The manual-update exception was also explained. Track B addresses the
submodule, per-ABI, and auto-update items; full inclusion-policy compliance
remains for maintainer review.

The posted description checks original-author notification, but the linked
evidence only establishes consent from the maintainer of the CloudBridge fork.
Leave that item unchecked in the follow-up unless there is a verifiable reply
from the relevant original author. Preserve the fork history and attribution.

For every future new-app submission, retrieve the current template, retain all
required headings/items, verify each assertion, explain exceptions and inspect
the Reports tab even when CI passes. Never tick every box automatically.

## Continue the current submission (Track B — v1.1.2 per-ABI splits)

1. Publish the `v1.1.2` stable release from `master` with the existing signing
   identity (`a352eceb86e3d2fdd6a68ff68ab0637e978b843c8d885fa79e87e16b0cd06993`).
   Calculate the base version code from full Git history (`commit_count * 20 + 10`);
   the four per-ABI APKs use offsets `+6` (`armeabi-v7a`), `+7` (`arm64-v8a`),
   `+8` (`x86`), and `+9` (`x86_64`).
2. Copy [fdroid/metadata/de.schuelken.cloudbridge.yml](../fdroid/metadata/de.schuelken.cloudbridge.yml)
   to `metadata/de.schuelken.cloudbridge.yml` on your `fdroiddata` fork's
   `de.schuelken.cloudbridge` branch, replace `commit: v1.1.2` with the tag's
   **full 40-character commit SHA**, verify the four per-ABI version codes and
   `CurrentVersionCode`, and remove the `disable:` lines.
3. Run `fdroid readmeta`, `fdroid rewritemeta de.schuelken.cloudbridge`,
   `fdroid lint de.schuelken.cloudbridge`, and
   `fdroid build --verbose de.schuelken.cloudbridge` (or let F-Droid GitLab CI
   build all four entries). Require all four per-ABI unsigned APKs to pass
   `apksigcopier compare --unsigned` against the four developer-signed GitHub
   Release APKs and retain both `binary:` and `AllowedAPKSigningKeys`.
4. Update MR `!56366`'s description with the `v1.1.2` release links, screenshots,
   Reports-tab summary, and updated checklist, then **post a comment pinging
   `@linsui`** noting the upstream `scripts/fdroid_prepare.py` move, `rclone/src`
   submodule, per-ABI splits, `srclibs` Go build, `AutoUpdateMode: Version`, and
   passing CI pipeline.

## Prepare a later release

1. Follow the [shared release and signing guide](PUBLISHING.md): bump version
   name/code, update `rclone/src` and `rCloneRef` together if upgrading rclone,
   add release notes and Fastlane changelogs, run required checks, and publish
   an immutable signed GitHub release.
2. With `AutoUpdateMode: Version`, `UpdateCheckMode: Tags ^v[\d.]+$`,
   `VercodeOperation` (`%c + 6`..`%c + 9`), and `UpdateCheckData` enabled,
   F-Droid's `checkupdates` detects new `vX.Y.Z` tags automatically and builds
   all four per-ABI entries using `bash ../scripts/prepare-fdroid.sh --prune-fixtures`
   and `-PunsignedRelease=true -PrcloneOffline=true -PtargetAbi=<abi>`.
3. For manual local verification of any single ABI before tagging:

   ```sh
   bash scripts/prepare-fdroid.sh --prune-fixtures
   ./gradlew :app:assembleOssRelease -PunsignedRelease=true -PrcloneOffline=true -PtargetAbi=arm64-v8a --no-daemon
   ```

   Compare all four per-ABI unsigned outputs (`armeabi-v7a`, `arm64-v8a`, `x86`,
   `x86_64`) against the corresponding signed GitHub Release APKs with
   `apksigcopier compare --unsigned`.

## Historical notes — v1.0.5 / v1.0.6 universal-only submission

The steps below record the original single-APK (`v1.0.5` / `v1.0.6`, universal
code `32710`, manual `AutoUpdateMode: None`) procedure superseded by Track B:

1. Review [the upstream helper](../scripts/fdroid_prepare.py) and the
   [follow-up recipe](../fdroid/metadata/de.schuelken.cloudbridge.yml).
   Its `prebuild` called `bash scripts/prepare-fdroid.sh --prune-fixtures`.
2. Replaced v1.0.5 with v1.0.6 (`32710`), removed `fdroid-prepare.patch`, and
   verified the universal APK against GitHub Release v1.0.6.

## Historical note — download failures during v1.0.5/v1.0.6 submission

During the earlier v1.0.5/v1.0.6 submission, GitHub temporarily returned HTTP
503/504 for Gradle and the signed reference APK. Those failures happened during
downloads rather than Android compilation. The v1.0.6 recipe temporarily worked
around them by fetching Gradle through GitHub's API; Track B removes that
workaround so `gradlew-fdroid` uses the pinned `distributionSha256Sum` natively.

A separate download-only CI diagnostic subsequently passed all four tested
routes, including the exact canonical APK URL and F-Droid downloader. Retrying
the full job then passed. The diagnostic CI configuration lives on an isolated
branch and is not included in the packaging merge request.

For a similar failure, inspect the first error above the artifact-upload logs.
`No files to upload` can be a secondary consequence of an earlier failure.
Confirm download availability before retrying the failed job; a retry creates
a new job URL while the old job remains marked failed. Never remove the signing
pin or APK comparison to work around a network error.
