# Windows Local Build Guide for Ryzen 8845HS
# Session Guardian Edition

## Prerequisites

### Required Software

1. **Java Development Kit (JDK) 21** (bytecode targets Java 17)
   - Download: https://adoptium.net/temurin/releases/?version=21
   - Or use: `winget install EclipseAdoptium.Temurin.21.JDK`
   - Set `JAVA_HOME` environment variable

2. **Android SDK**
   - Download Android Studio: https://developer.android.com/studio
   - Or download SDK tools only: https://developer.android.com/studio#cmd-tools-only
   - Set `ANDROID_HOME` environment variable to SDK path
   - Add `%ANDROID_HOME%\cmdline-tools\latest\bin` to PATH

3. **Android NDK 29.0.14206865**
   - Install via Android Studio SDK Manager
   - Or run: `sdkmanager "ndk;29.0.14206865"`
   - Ensure NDK is installed to `%ANDROID_HOME%\ndk\29.0.14206865`

4. **Go 1.26.0** (minimum version pinned in `gradle.properties`)
   - Download: https://go.dev/dl/go1.26.0.windows-amd64.zip
   - Extract and add to PATH
   - Or use: `winget install Golang.Go`
   - Verify: `go version` (should show go1.26.0 or newer)

5. **Git** (for cloning the repository)
   - Download: https://git-scm.com/download/win
   - Or use: `winget install Git.Git`

## Build Steps

### 1. Clone or Update Repository

```bash
cd C:\Projects
git clone --recurse-submodules https://github.com/thies2005/CloudBridge.git
cd CloudBridge
git pull origin master
git submodule update --init
```

### 2. Verify Environment Variables

Open a **new** PowerShell window and check:

```powershell
# Check Java
echo $env:JAVA_HOME
java -version  # Should show version 21.x

# Check Android SDK
echo $env:ANDROID_HOME

# Check Go
go version  # Should show go1.26.0 (or newer)
```

If any are missing, set them temporarily for this session:

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.6.7-hotspot"
$env:ANDROID_HOME = "C:\Users\$env:USERNAME\AppData\Local\Android\Sdk"
```

### 3. Clean Previous Builds

```bash
./gradlew clean
./gradlew :rclone:clean
```

### 4. Build rclone for Android ARM64

```bash
./gradlew :rclone:buildArm64
```

This will:
- Use the pinned `rclone/src` submodule (or clone into `rclone/cache/rclone-src` on non-recursive clones) and download Go dependencies
- Build `librclone.so` for arm64-v8a (Pixel 9)

**Expected output location:**
```
app/lib/arm64-v8a/librclone.so
```

### 5. Build APK

```bash
# Build OSS Debug APK for all architectures
./gradlew assembleOssDebug

# Or build only ARM64 (faster)
./gradlew.bat :rclone:buildArm64
./gradlew.bat assembleOssDebug
```

**APK output location:**
```
app/build/outputs/apk/oss/debug/cloudbridge_v*-oss-arm64-v8a-debug.apk
```

### 6. Build All Architectures (Optional)

```bash
# This builds APKs for all architectures:
# - armeabi-v7a (32-bit ARM)
# - arm64-v8a (64-bit ARM - for Pixel 9)
# - x86 (32-bit Intel)
# - x86_64 (64-bit Intel)
# - universal

./gradlew assembleOssDebug
```

## Session Guardian Features Included

Your built APK will include:

1. **TOTP Time Windows** - Handles clock skew with T, T-1, T+1 retries
2. **Exponential Backoff** - 1m → 5m → 15m → 1h → 1h with ±10% jitter
3. **Soft Circuit Breaker** - Max 5 retries, resets on success
4. **8-Hour Health Checks** - WorkManager background service
5. **Manual Re-Auth UI** - "Re-authenticate" option in remote menu
6. **Session Expiry Notifications** - Alerts when manual intervention needed

## Troubleshooting

### Go version mismatch
```
The required go version is: 1.26.0
You are running: go version go1.25.x windows/amd64
```
**Solution:** Install Go 1.26.0 or newer (matching `de.schuelken.cloudbridge.goVersion` in `gradle.properties`); the build verifies the minimum required version.

### NDK not found
```
Couldn't find a ndk bundle
```
**Solution:**
```powershell
sdkmanager "ndk;29.0.14206865"
```

### Gradle out of memory
```
Gradle build daemon needs more memory
```
**Solution:** Edit `gradle.properties`:
```properties
org.gradle.jvmargs=-Xmx6144M
```

### rclone compilation fails
If rclone build fails, check:
1. Go version: `go version` (must be >= 1.26.0, matching `gradle.properties`)
2. NDK path: `echo $env:ANDROID_HOME\ndk`
3. Available disk space (need ~2GB for Go module cache)

## Output Files

After successful build:

```
app/
├── build/
│   └── outputs/
│       └── apk/
│           └── oss/
│               └── debug/
│                   ├── cloudbridge_v*-oss-armeabi-v7a-debug.apk
│                   ├── cloudbridge_v*-oss-arm64-v8a-debug.apk  <-- FOR PIXEL 9
│                   ├── cloudbridge_v*-oss-x86-debug.apk
│                   ├── cloudbridge_v*-oss-x86_64-debug.apk
│                   └── cloudbridge_v*-oss-universal-debug.apk
└── lib/
    ├── armeabi-v7a/librclone.so
    ├── arm64-v8a/librclone.so
    ├── x86/librclone.so
    └── x86_64/librclone.so
```

## Installing on Pixel 9

1. Enable "Install from unknown sources" in Android settings
2. Transfer `cloudbridge_v*-oss-arm64-v8a-debug.apk` to Pixel 9
3. Install the APK
4. Test Session Guardian features:
   - Configure an Internxt remote with 2FA
   - Wait for 8 hours to see first health check
   - Try accessing files to trigger background token refresh
   - Check for notifications if re-auth needed

## Quick Reference

```bash
# Full build (all APKs + rclone)
./gradlew assembleOssDebug

# Clean everything
./gradlew clean

# Clean only rclone
./gradlew :rclone:clean

# Build only rclone ARM64
./gradlew :rclone:buildArm64

# Skip tests (faster)
./gradlew assembleOssDebug -x test
```

## Build Time Estimates

- **First build:** ~15-20 minutes (downloads Go modules)
- **Incremental build:** ~5-8 minutes (uses cached modules)

Your Ryzen 8845HS should handle this well!
