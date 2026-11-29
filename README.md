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
