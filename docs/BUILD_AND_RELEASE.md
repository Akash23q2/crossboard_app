# Build, Test & Release Guide

## Prerequisites

- **JDK 17+** (Gradle compile target is Java 11 bytecode; AGP requires JDK 17+ at runtime)
- **Android SDK** with `compileSdk = 36` (`minSdk = 24`, `targetSdk = 36`)
- **Gradle** (`gradle` in `PATH` or `./gradlew` if generated locally)

## Build Variants

| Variant | Debuggable | R8 Minification | Resource Shrinking | Signing Config |
| --- | --- | --- | --- | --- |
| `debug` | `true` | `false` | `false` | `debug.keystore` (`androiddebugkey`) |
| `release` | `false` | `true` (`proguard-android-optimize.txt` + `proguard-rules.pro`) | `true` | `release` (`KEYSTORE_PATH` / `my-upload-key.jks`, alias `upload`) |

## Common Gradle Commands

### Assemble Debug APK

```bash
gradle :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

### Run JVM & Robolectric Unit Tests

```bash
gradle :app:testDebugUnitTest
```

The test suite (`app/src/test/java/com/example/`) covers:
- `CrossBoardBridgeTest.kt`: Embedded `DeviceHttpServer`, `SecureTokenStore`, `JwtUtils`, `SubnetScanner` parsing, and `UdpDiscoveryResponder` behavior.
- `FileBrowserClientTest.kt`: Dual JSON/HTML `/listfiles` parsing, RFC-3986 `/getfile/{path}` encoding, `POST /uploadfile` multipart + query parameters, and streaming download verification.
- `ExampleRobolectricTest.kt` / `ExampleUnitTest.kt`: Baseline Robolectric and JVM sanity checks.

## Automated Production Release Builds (`appbuild_script.sh`)

To build signed, R8-optimized production release binaries (Play Store `.aab` and sideloadable `.apk`), run the bundled release script from the repository root:

```bash
# Build both signed Release AAB and Release APK
bash appbuild_script.sh

# Build only the Android App Bundle (.aab)
bash appbuild_script.sh aab

# Build only the Release APK (.apk)
bash appbuild_script.sh apk
```

### How Keystore Signing Works

1. **First run**: If no keystore exists at `KEYSTORE_PATH` (default `./my-upload-key.jks`), `appbuild_script.sh` generates a 2048-bit RSA PKCS12 upload keystore with alias `upload`, stores generated credentials in `.release-signing.env` (`chmod 600`), and compiles the release bundle.
2. **Subsequent runs**: The script automatically sources `.release-signing.env` (or honors explicit `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` environment variables for CI/CD).
3. **Git safety**: Both `*.jks`, `my-upload-key.jks`, and `.release-signing.env` are listed in `.gitignore` and must never be committed. Back up your upload keystore and credentials securely so future app updates remain signed with the same certificate.

### CI/CD Environment Variables

```bash
export KEYSTORE_PATH="/secure/path/my-upload-key.jks"
export STORE_PASSWORD="..."
export KEY_PASSWORD="..."
bash appbuild_script.sh aab
```

### Release Artifacts

- **Play Store App Bundle**: `app/build/outputs/bundle/release/app-release.aab`
- **Signed Release APK**: `app/build/outputs/apk/release/app-release.apk`
