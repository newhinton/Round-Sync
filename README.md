<p align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" width="96" height="96" alt="CloudBridge cloud and linked-chain logo">
</p>

<h1 align="center">CloudBridge</h1>

<p align="center"><strong>Your files. Your connections.</strong><br>A cloud file manager for Android, powered by rclone.</p>

<p align="center">
  <a href="https://github.com/thies2005/CloudBridge/releases/latest"><strong>Download stable</strong></a> ·
  <a href="https://github.com/thies2005/CloudBridge/releases/tag/development">Latest beta</a> ·
  <a href="https://thies2005.github.io/CloudBridge/">Documentation</a> ·
  <a href="https://github.com/thies2005/CloudBridge/issues">Report an issue</a>
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPLv3-blue" alt="License: GPLv3"></a>
  <a href="https://github.com/thies2005/CloudBridge/releases/latest"><img src="https://img.shields.io/github/v/release/thies2005/CloudBridge" alt="Latest stable release"></a>
  <a href="https://github.com/thies2005/CloudBridge/actions/workflows/lint.yml"><img src="https://github.com/thies2005/CloudBridge/actions/workflows/lint.yml/badge.svg" alt="Android lint and unit tests"></a>
</p>

![CloudBridge: Your files. Your connections. Powered by rclone for Android.](fastlane/metadata/android/en-US/images/featureGraphic.jpg)

> [!NOTE]
> **Google Play Closed Testing and F-Droid**
>
> CloudBridge is currently in **Google Play Closed Testing** (Google requires 12 testers opted in for 14 days before unlocking the public Play Store listing). To install and test it:
>
> 1. Join the [CloudBridge testing group](https://groups.google.com/g/thies2005).
> 2. Open the [Google Play opt-in page](https://play.google.com/apps/testing/de.schuelken.cloudbridge) and click **Become a tester**.
> 3. Install from [Google Play](https://play.google.com/store/apps/details?id=de.schuelken.cloudbridge), keep it installed for 14 days, and [report bugs or feedback](https://github.com/thies2005/CloudBridge/issues).
>
> Use the same Google account for the group, the opt-in page, and the Play Store app on your Android device (if you use multiple Google accounts in your browser, open the opt-in link in an Incognito tab). Joining the group alone does not install the app.
>
> F-Droid submission: [in review](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/56366); not listed yet. [Progress and publishing steps](docs/FDROID.md).

CloudBridge is an actively maintained continuation of [Round-Sync](https://github.com/newhinton/Round-Sync) (RCX / rcloneExplorer) that brings your cloud storage and local files together on your Android phone or tablet. It bundles **rclone directly on your device** — your credentials stay in local private storage and files transfer straight between your device and your cloud provider with no server in the middle.

**Android 6.0+ · Open source (GPLv3) · Material 3 · Light, dark & AMOLED themes**

## What you can do

| | Features |
|---|---|
| **Manage files** | Browse, view, upload, download, move, rename, and delete files and folders across cloud and local storage. |
| **Connect your storage** | Use rclone-compatible providers directly in the app or import an existing `rclone.conf`, including **Internxt** and **Drime**. |
| **Persistent Internxt 2FA** | Sign in to Internxt with a one-time 6-digit 2FA code, or enable **Auto-Login (2FA Seed)** so CloudBridge automatically renews expiring sessions and keeps scheduled syncs running. |
| **Search across drives** | Search the current folder, include subfolders, or use **Global Search** with an optional offline index and file type, size, and date filters. |
| **Plan & track transfers** | Create copy or sync tasks, run them on scheduled triggers, and follow live transfer progress and ETA in Current Processes. |
| **Use encryption** | Configure rclone Crypt remotes to encrypt files before uploading them. |
| **Stream and serve** | Stream media or serve files and directories over HTTP, WebDAV, FTP, or DLNA. |
| **Work with Android** | Share files from other apps and use the Storage Access Framework for SD cards and USB storage. |

Provider capabilities depend on the selected service and configuration. CloudBridge connects to your storage; it does not provide cloud storage itself.

## A look inside

<table>
  <tr>
    <td align="center" width="33%"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="220" alt="CloudBridge remotes list showing local storage and configured storage connections"><br><strong>Your storage</strong></td>
    <td align="center" width="33%"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="220" alt="File browser showing folders and files in Material 3 dark theme"><br><strong>Your files</strong></td>
    <td align="center" width="33%"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="220" alt="Global Search across indexed remotes with drive, type, size, and date filters"><br><strong>Global search</strong></td>
  </tr>
</table>

<details>
<summary>More screenshots: providers and settings</summary>

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="220" alt="Selection of rclone storage types, including Azure, Backblaze B2, and Box">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="220" alt="CloudBridge settings for language, file access, appearance, and configuration backups">
</p>

</details>

## Get started

1. Install a signed APK from the [latest stable release](https://github.com/thies2005/CloudBridge/releases/latest).
2. Add a storage connection in CloudBridge, or import your existing rclone configuration. Use your own account for the chosen provider.
3. Open a connection to browse folders and transfer files. You can also share a file from another Android app to CloudBridge.
4. For recurring transfers, create a task and add a scheduled trigger.

Copy tasks transfer new or changed files. Sync tasks can also delete destination files to match the source; choose the direction and operation that fit your workflow.

### Choose your download

| APK variant | Suitable devices |
|---|---|
| **`arm64-v8a`** | Most modern Android phones and tablets |
| `armeabi-v7a` | Older 32-bit ARM devices |
| `x86_64` | 64-bit Intel/AMD devices and emulators |
| `x86` | 32-bit Intel/AMD devices and emulators |
| **`universal`** | All supported architectures; a larger download |

If you are unsure, choose `cloudbridge_v<version>-oss-universal-release.apk`. Download the APK to install on a device; Android App Bundles (`.aab`) are intended for distribution through Google Play.

The [automatic development build](https://github.com/thies2005/CloudBridge/releases/tag/development) follows `master` and may contain unfinished changes. Use the stable release for everyday use.

### Updates with Obtainium

[Add CloudBridge to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522de.schuelken.cloudbridge%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fthies2005%252FCloudBridge%2522%252C%2522author%2522%253A%2522thies2005%2522%252C%2522name%2522%253A%2522CloudBridge%2522%252C%2522preferredApkIndex%2522%253A0%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522includePrereleases%255C%2522%253Afalse%252C%255C%2522fallbackToOlderReleases%255C%2522%253Afalse%252C%255C%2522sortMethodChoice%255C%2522%253A%255C%2522date%255C%2522%252C%255C%2522verifyLatestTag%255C%2522%253Afalse%252C%255C%2522apkFilterRegEx%255C%2522%253A%255C%2522%255Ecloudbridge_v%255B0-9%255D%252B%255C%255C%255C%255C.%255B0-9%255D%252B%255C%255C%255C%255C.%255B0-9%255D%252B-oss-universal-release%255C%255C%255C%255C.apk%2524%255C%2522%252C%255C%2522invertAPKFilter%255C%2522%253Afalse%252C%255C%2522autoApkFilterByArch%255C%2522%253Afalse%252C%255C%2522trackOnly%255C%2522%253Afalse%252C%255C%2522versionDetection%255C%2522%253Atrue%257D%2522%257D) to track signed stable universal APKs from GitHub. Review the import settings, then add the app. Development prereleases are excluded. See the [publishing and signing guide](docs/PUBLISHING.md) for Play, F-Droid and manual Obtainium setup.

F-Droid inclusion is [in review](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/56366). See [progress and publishing steps](docs/FDROID.md).

## Documentation and support

- [User and project documentation](https://thies2005.github.io/CloudBridge/)
- [How CloudBridge works](https://thies2005.github.io/CloudBridge/internals.html)
- [Privacy policy](https://thies2005.github.io/CloudBridge/privacy.html)
- [Bug reports and feature requests](https://github.com/thies2005/CloudBridge/issues)

Contributions and pull requests are welcome. When reporting a problem, include your app version, Android version, provider, and steps to reproduce it. Remove credentials and tokens from any logs you share.

## Build and contribute

CloudBridge contains the Android app, an rclone build module, and the SAF/WebDAV bridge library.

| Requirement | Version or location |
|---|---|
| Java | JDK 21 (CI & F-Droid; Java 17 bytecode target) |
| Go | At least the version pinned in [gradle.properties](gradle.properties), currently 1.26.0 |
| Android SDK and NDK | Install the SDK and the NDK version pinned in [gradle.properties](gradle.properties) |
| SDK location | Set `sdk.dir` in `local.properties` or configure `ANDROID_HOME` |

```sh
# Clone with the pinned rclone submodule (or run `git submodule update --init`)
git clone --recurse-submodules https://github.com/thies2005/CloudBridge.git

# Build the open-source edition
./gradlew assembleOssDebug
./gradlew assembleOssRelease

# Run unit tests and lint
./gradlew testOssDebugUnitTest
./gradlew lint -x :rclone:buildAll
```

App builds trigger rclone cross-compilation from the `rclone/src` Git submodule (or download/cache rclone under `rclone/cache/` on non-recursive clones). Debug APKs are written to `app/build/outputs/apk/oss/debug/`; debug installs use the `.debug` application ID suffix.

For rclone upgrades, update and stage the `rclone/src` submodule pointer together with `de.schuelken.cloudbridge.rCloneRef` in [gradle.properties](gradle.properties), then rebuild. Keep fetched caches under `rclone/cache/` untouched. See [AGENTS.md](AGENTS.md) for repository conventions and required checks.

### Start a task from another app

Create a task in CloudBridge and copy its ID from the task's three-dot menu. Automation apps can start it with this intent:

| Field | Value |
|---|---|
| Package | `de.schuelken.cloudbridge` |
| Class | `ca.pkay.rcloneexplorer.Services.SyncService` |
| Action | `START_TASK` |
| Integer extra | `task`: the task ID |
| Boolean extra | `notification`: `true` or `false` |

## Built on open source

CloudBridge is a fork of [Round-Sync](https://github.com/newhinton/Round-Sync) by **Felix Nüsse (newhinton)**, which is a fork of [RCX](https://github.com/x0b/rcx) by **x0b**, originally derived from [rcloneExplorer](https://github.com/patrykcoding/rcloneExplorer) by **Patryk Kaczmarkiewicz**. It is powered by [rclone](https://github.com/rclone/rclone), created by **Nick Craig-Wood and contributors**.

This fork adds maintenance, rclone updates, and provider integration work, including Internxt automatic token renewal and Drime support. Thank you to the upstream authors and contributors who made it possible.

<details>
<summary>Libraries and acknowledgements</summary>

- [rclone](https://github.com/rclone/rclone) - Calling this a library is an understatement. Without rclone, there would not be CloudBridge. See https://rclone.org/donate/ to support rclone.
- [Jetpack AndroidX](https://developer.android.com/license) - AppCompat, RecyclerView, ConstraintLayout, WorkManager, DataStore, Lifecycle, SplashScreen and more.
- [Material Components](https://github.com/material-components/material-components-android) - Material 3 widgets and theming.
- [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines) and [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) - Async work and JSON serialization.
- [Floating Action Button SpeedDial](https://github.com/leinardi/FloatingActionButtonSpeedDial) - A Floating Action Button Speed Dial implementation for Android that follows the Material Design specification.
- [Glide](https://github.com/bumptech/glide) - An image loading and caching library for Android focused on smooth scrolling.
- [MarkdownJ](https://github.com/myabc/markdownj) - converts markdown into HTML.
- [OkHttp](https://github.com/square/okhttp) - HTTP client used for provider APIs and authentication.
- [Jackson](https://github.com/FasterXML/jackson-core) - JSON processing.
- [NanoHTTPD](https://github.com/NanoHttpd/NanoHttpd) - Embedded HTTP server used for serving files and the SAF/WebDAV bridge.
- [Recyclerview Animators](https://github.com/wasabeef/recyclerview-animators) - An Android Animation library which easily add itemanimator to RecyclerView items.
- [Toasty](https://github.com/GrenderG/Toasty) - The usual Toast, but with steroids.
- [AppIntro](https://github.com/AppIntro/AppIntro) - Onboarding introduction screens.
- [RFC 3339 Date Parser](https://github.com/x0b/rfc3339parser) - Timestamp parsing.
- [App Update Checker](https://github.com/Sharkaboi/AppUpdateChecker) - Checks GitHub for new app versions.
- [android-retrofuture / android-retrostreams](https://github.com/streamsupport/streamsupport) - Java 8+ streams and CompletableFuture backports.
- [Artwork provenance and licenses](ASSETS.md), including current CloudBridge artwork and historical third-party credits.

</details>

## License

CloudBridge is released under the [GNU General Public License v3](LICENSE). Contributions are provided under the same license.

If you distribute a modified fork, please use a distinct name, app icon, and package ID, and preserve the upstream attribution to avoid confusion.
