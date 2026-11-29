# White Noise

A tiny, private Android app that plays white, pink or brown noise for sleep. One dark screen, no network access, no ads, no tracking, and no third-party libraries.

Status: walking skeleton. The app builds and shows its dark screen; playback comes next.

- Android 13 (API 33) or newer; targets Android 17 (API 37).
- Kotlin with plain platform Views. No AndroidX, no third-party libraries.
- Application ID: `io.github.markotranda.whitenoise`.

## Requirements

- **JDK 21** (for example Temurin 21).
- **Android SDK** with `platforms;android-37.2` and `build-tools;36.0.0`. AGP downloads missing packages on the first build if the SDK licenses are accepted.
- Nothing else: Gradle comes through the wrapper (`./gradlew`).

Set `JAVA_HOME` in your shell. Point Gradle at the SDK with `ANDROID_HOME`, or with `sdk.dir=` in a `local.properties` file (which is gitignored):

```sh
export JAVA_HOME=$HOME/.local/opt/jdk-21
export ANDROID_HOME=$HOME/Android/Sdk
```

`gradle.properties` keeps the Gradle heap at 1.5 GB and runs the Kotlin compiler in-process, so builds fit a machine with 7 GB of RAM.

## Build

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew lint                 # any lint warning fails the build
```

### Release build

Release builds are signed with a key that never lives in the repo. Gradle reads it from four environment variables; a blank value counts as missing, and without all four `assembleRelease` fails (`validateSigningRelease`), so no unsigned release APK is ever produced.

```sh
WN_KEYSTORE_FILE=/absolute/path/to/release.p12 \
WN_KEYSTORE_PASSWORD=... WN_KEY_ALIAS=... WN_KEY_PASSWORD=... \
  ./gradlew --no-configuration-cache assembleRelease -PversionName=1.2.3 -PversionCode=1002003
```

- Output: `app/build/outputs/apk/release/app-release.apk` (minified with R8).
- Use an absolute keystore path: a relative one is resolved against `app/`.
- `--no-configuration-cache` keeps the passwords out of Gradle's configuration cache.
- Optional Gradle properties:

  | Property | Default | Meaning |
  |---|---|---|
  | `-PversionName` | `0.0.0-dev` | Version shown to the user |
  | `-PversionCode` | `1` | Version code: `X*1000000 + Y*1000 + Z` for `X.Y.Z` |
  | `-PappIdSuffix` | empty | Appended to the application ID; must start with `.`. Spike builds use `.spike`, so they install beside the real app. |

## Tests

```sh
./gradlew testDebugUnitTest
```

JVM unit tests with JUnit 4, and Robolectric for anything that needs the Android framework (it runs on the JVM, so no emulator or device is needed). Tests live in `app/src/test/kotlin/`.

To run the whole local check:

```sh
./gradlew testDebugUnitTest lint assembleDebug
```

## Releasing

Releases are built and published by GitHub Actions (`.github/workflows/release.yml`) when a version tag is pushed. No manual build or upload step is needed, and nothing in it costs money: it runs on GitHub's free hosted runners.

### Cut a release

```sh
git checkout main && git pull
git push origin main              # the tagged commit must already be on origin/main
git tag v1.2.3
git push origin v1.2.3            # one tag per push
```

- **Push each tag on its own** (`git push origin v<X.Y.Z>`), **never `git push --tags`**: GitHub starts no workflow at all when more than three tags arrive in one push.
- **Push main before the tag.** A `v*` tag whose commit isn't reachable from `origin/main` fails the run. If that happens, push main and re-run the failed run from the Actions tab.
- Tags are `v<X.Y.Z>` with no leading zeros, X ≤ 2099 and Y, Z ≤ 999. The version name is `X.Y.Z` and the version code is `X*1000000 + Y*1000 + Z` (so `v1.2.3` gives 1002003), which grows with every release.
- The result is a GitHub release named after the tag with two assets: `white-noise-<X.Y.Z>.apk` and `white-noise-<X.Y.Z>.apk.sha256`. The release notes start as GitHub's generated notes and can be edited afterwards.
- Re-running a run for the same tag replaces the assets on the existing release. Draft releases aren't supported: create none for a tag before pushing it.

### Spike builds

A `spike-v<X.Y.Z>` tag builds the same way, from any branch, but publishes a **pre-release** whose APK has the application ID `io.github.markotranda.whitenoise.spike`, so it installs next to the real app and never updates it. Assets: `white-noise-spike-<X.Y.Z>.apk` and its `.sha256`.

### What the workflow checks

Every check runs before anything is published, so a failed run leaves no release and no APK:

1. The tag is a valid version (above).
2. All four signing secrets are set and non-empty.
3. A `v*` tag's commit is on `origin/main`.
4. Unit tests and lint pass (`testDebugUnitTest lint`; lint warnings count as errors).
5. Gradle's signing validation passes (`assembleRelease` fails without a complete key).
6. The APK has exactly one signer, and its certificate SHA-256 is the pinned `WN_CERT_SHA256` in the workflow (`b9dea39e…1ad907`). An APK signed with any other key is refused. The check reads both `apksigner` output formats (build-tools 36 and 37).
7. The APK's application ID, version name and version code match the tag.
8. The APK requests neither `INTERNET` nor `ACCESS_NETWORK_STATE`.
9. The APK is at most 10 MB (`MAX_APK_BYTES`, 10,000,000 bytes).

### Check a release

```sh
gh release view v1.2.3 -R markotranda/white-noise
gh release download v1.2.3 -R markotranda/white-noise -D /tmp/wn && cd /tmp/wn && sha256sum -c *.sha256
```

`-R markotranda/white-noise` is needed whenever `gh release` runs outside the repo's checkout; without it `gh` fails with "not a git repository".

In run logs, asset names show as `***-<X.Y.Z>.apk` and the repo as `markotranda/***`: the key alias secret is `white-noise`, and GitHub masks every occurrence of a secret value. That is cosmetic; the release itself shows the real names.

### Signing key

The release key is one PKCS12 keystore that never enters the repo. It lives on the maintainer's machine in `~/.config/white-noise-signing/` (folder mode 700): the keystore `white-noise-release.p12`, its password, the key alias, and a `README.txt` that explains each file and how to re-set the secrets.

**Back up that whole folder offline** (a password manager, a USB stick). GitHub secrets can't be read back, so if the folder is lost no future APK can install over the installed app: Android only accepts updates signed with the same key, and users would have to uninstall and lose their settings.

The workflow reads the key from these repository secrets (Settings → Secrets and variables → Actions, or `gh secret set`):

| Secret | Holds |
|---|---|
| `WN_KEYSTORE_BASE64` | the keystore, as single-line base64 (`base64 -w0 white-noise-release.p12`) |
| `WN_KEYSTORE_PASSWORD` | the keystore password |
| `WN_KEY_ALIAS` | the key alias (`white-noise`) |
| `WN_KEY_PASSWORD` | the key password (the same as the keystore password for PKCS12) |

If the key ever has to change (which breaks updates for everyone who installed the app), set the four secrets again and replace `WN_CERT_SHA256` in the workflow with the new certificate's SHA-256 (`keytool -list -v -keystore <file>` shows it).
