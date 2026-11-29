---
id: W-0004
title: Empty dark-screen app as a Gradle project with Kotlin and platform Views
type: build
status: done
effort: medium
priority: normal
sprint: sprint-0002
covers: [NF-0003.1, NF-0003.2, NF-0004.1, NF-0005.1, NF-0006.1]
from_notes: [N-0001, N-0002, N-0005, N-0008, N-0009]
depends_on: []
files: [settings.gradle.kts, build.gradle.kts, gradle.properties, gradle/, gradlew, gradlew.bat, app/, .gitignore, README.md]
---

The walking skeleton's app: an Android project at the repo root that builds an empty app showing one dark, soft-blue screen (S-0001's colors, no controls yet). It follows the stack in W-0001's findings: Kotlin and platform Views, no AndroidX, no third-party libraries.

## Requirements
- **App:**
  - Application ID `io.github.markotranda.whitenoise`; this is permanent (N-0005).
  - `minSdk 33`, `targetSdk 37`, `compileSdk { version = release(37) { minorApiLevel = 2 } }` with build-tools 36.0.0 (N-0001).
  - App name "White Noise".
- **Versions:** the version name and code come from `-PversionName` / `-PversionCode`, with sensible local defaults (W-0001 Findings §7).
- **Release signing:**
  - Reads the `WN_*` environment variables, treating blank values as missing (`.takeIf { it.isNotBlank() }`).
  - The release build fails without them.
  - `-PappIdSuffix` sets `applicationIdSuffix`, which spike builds use (N-0008, W-0002 Findings §5).
- **Gradle memory:** `gradle.properties` uses `org.gradle.jvmargs=-Xmx1536m` and `kotlin.compiler.execution.strategy=in-process`, so builds fit this 7 GB laptop (N-0002).
- **Lint fixes from the spike (N-0009):**
  - a real launcher icon (a simple adaptive icon is fine)
  - `dataExtractionRules` and `fullBackupContent` (or `allowBackup` set deliberately)
  - no locked orientation
  - edge-to-edge insets handled
- **Tests:** JVM unit tests run with `./gradlew testDebugUnitTest`, with one trivial test to prove the setup. Robolectric is wired up, as W-0001 verified.
- **`.gitignore`:** covers the build outputs, `local.properties`, `.gradle/`, `.idea/` and `.claude/`.
- **`README.md`:** what the app is, how to build it (JDK 21, Android SDK, commands), and how to run the tests.

## Acceptance criteria
- The merged manifest of the release build declares **no permissions at all**: no `INTERNET` or `ACCESS_NETWORK_STATE` (NF-0003.1). The skeleton needs none yet.
- The dependency list has no ads, analytics, crash-reporting or account SDKs (NF-0003.2). The goal is no library dependencies beyond the test ones.
- `minSdk` is 33 and `targetSdk` is 37 (NF-0004.1).
- Every build tool and library is free and open-source (NF-0005.1).
- The release APK is ≤10 MB (NF-0006.1); expected well under 100 KB.
- `./gradlew testDebugUnitTest lint assembleDebug` passes. `assembleRelease` fails without the `WN_*` variables and succeeds with a throwaway local keystore.
- No keystore or password is committed.

## Look at
- W-0001 Findings (§1, §6, §7) and the scratch code on local branch `explore/W-0001-spike`.
- W-0002 Findings §5, and local branch `explore/W-0002-ci`.
- `proto/W-0003-noise-spike` for a working build setup.

## Plan

### Approach
Lift the working Gradle setup from `proto/W-0003-noise-spike` (`spike/`) to the repo root, strip it to an empty app, and add what the spike lacked: Robolectric (as on `explore/W-0001-spike`), a launcher icon, backup rules, a theme and edge-to-edge insets.

- **Build:** AGP 9.5.3 with built-in Kotlin (Kotlin 2.4.21 pinned through the buildscript classpath, no `kotlin-android` plugin), Gradle 9.9.3 wrapper with its `distributionSha256Sum`, JDK 21, Java/Kotlin target 17. `compileSdk { version = release(37) { minorApiLevel = 2 } }`, `minSdk 33`, `targetSdk 37`, build-tools 36.0.0 (AGP's default, stated explicitly with `buildToolsVersion = "36.0.0"`). Versions in `gradle/libs.versions.toml`. The only dependencies are `testImplementation` JUnit 4.13.2 and Robolectric 4.18.1.
- **Inputs (W-0002 Findings §5 contract, unchanged):** `-PversionName` (default `0.0.0-dev`), `-PversionCode` (default `1`), `-PappIdSuffix` (default empty) and the env vars `WN_KEYSTORE_FILE`, `WN_KEYSTORE_PASSWORD`, `WN_KEY_ALIAS`, `WN_KEY_PASSWORD`, each blank-as-missing. `-PappIdSuffix` must be empty or start with `.`; anything else fails the configuration with a clear message (a missing dot would silently give `…whitenoisespike`). `WN_KEYSTORE_FILE` should be an absolute path (`file()` resolves a relative one against `app/`). The release signing config is filled only when all four are present, so without them AGP's `validateSigningRelease` fails the release build. Release: R8 + resource shrinking.
- **App:** one `MainActivity : android.app.Activity`, plain Views, no layout XML. Its content is a `FrameLayout` (id `R.id.root`) with the navy background; it pads itself by the system-bar and display-cutout insets (`setOnApplyWindowInsetsListener`), so edge-to-edge (enforced from targetSdk 35) is handled and later controls never sit under the bars. The theme `Theme.WhiteNoise` (parent `android:Theme.Material.NoActionBar`, a fixed dark theme, not DayNight, and not vendor-styled like DeviceDefault) sets `windowBackground` to the navy and light (white-icon) status and navigation bar icons and `android:enforceNavigationBarContrast=false` (no translucent scrim behind 3-button navigation, so the bars blend into the navy as S-0001 asks), so the screen is dark from the first frame and in the system light theme too. No controls yet.
- **Colors (S-0001):** `res/values/colors.xml`: `background` `#0A1020` (HSL lightness 8%, under S-0001.2's 10% cap; the spike's `#10182A` is 11%, over the cap), and `accent` `#7F9CC9` (soft muted blue, lightness 64%, under the 75% cap), used by the launcher icon now and the controls later.
- **Launcher icon:** an adaptive icon (`mipmap-anydpi/ic_launcher.xml`, minSdk 33 needs no PNGs): navy background, a vector foreground of three soft-blue wave lines, and the same drawable as the `monochrome` layer for themed icons.
- **Lint fixes (N-0009):** `allowBackup="false"` set deliberately plus `dataExtractionRules` excluding every domain from cloud backup (D-0001: "excluded from cloud backup"); edge-to-edge as above; the icon as above. `fullBackupContent` is skipped: it only applies to Android 11 and lower, and minSdk is 33. Orientation: see Decisions.

### Interface
- Package / namespace / applicationId: `io.github.markotranda.whitenoise`; label `@string/app_name` = "White Noise".
- `class MainActivity : android.app.Activity`, launcher activity, `exported="true"`.
- `R.id.root` (declared in `res/values/ids.xml`): the activity's content view, i.e. `findViewById<ViewGroup>(android.R.id.content).getChildAt(0)`, a `FrameLayout` whose background is a `ColorDrawable` with `color == getColor(R.color.background)`. The insets listener is set on the root itself: after `root.dispatchApplyWindowInsets(insets)` its padding equals, per side, `insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())`, i.e. the larger of the two.
- `R.color.background` = `#0A1020`, `R.color.accent` = `#7F9CC9`.
- `R.style.Theme_WhiteNoise`: `android:windowBackground` = `@color/background`, `android:windowLightStatusBar` = false, `android:windowLightNavigationBar` = false, `android:enforceNavigationBarContrast` = false.
- `R.mipmap.ic_launcher`: the application icon.
- The merged manifest requests no permissions.
- Gradle: `./gradlew testDebugUnitTest lint assembleDebug`; `./gradlew assembleRelease [-PversionName=X.Y.Z -PversionCode=N -PappIdSuffix=.spike]` with the four `WN_*` env vars. Outputs `app/build/outputs/apk/{debug,release}/app-{debug,release}.apk`.

### Files
- `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.{jar,properties}`, `gradlew`, `gradlew.bat`: from the spike, at the root; `gradle.properties` drops `android.useAndroidX` unless Robolectric's AndroidX test deps need it.
- `app/build.gradle.kts`: as described above, plus `unitTests.isIncludeAndroidResources = true`, test `maxHeapSize = "1g"`.
- `app/src/main/AndroidManifest.xml`: no permissions, `allowBackup="false"`, `dataExtractionRules`, icon, theme, one activity.
- `app/src/main/kotlin/io/github/markotranda/whitenoise/MainActivity.kt`
- `app/src/main/res/values/{colors,strings,themes,ids}.xml` (`ids.xml` declares `root`), `app/src/main/res/xml/data_extraction_rules.xml`, `app/src/main/res/mipmap-anydpi/ic_launcher.xml`, `app/src/main/res/drawable/{ic_launcher_background,ic_launcher_foreground}.xml`
- `app/src/test/kotlin/io/github/markotranda/whitenoise/ColorMathTest.kt` (plain JUnit), `ColorMath.kt` (test helper: HSL lightness), `MainActivityTest.kt` (Robolectric)
- `.gitignore`, `README.md`

### Tests
- **Plain JVM (the trivial setup test):** `ColorMathTest`: the test helper `hslLightness(argb)` gives 0 for black, 1 for white, 0.5 for pure red.
- **Robolectric, `@Config(sdk = [37])`, `MainActivityTest`:**
  - the activity starts, and its content view is `R.id.root` with background color `R.color.background`;
  - `R.color.background` has HSL lightness ≤ 0.10 and `R.color.accent` ≤ 0.75 (S-0001.2);
  - dispatching `WindowInsets.Builder().setInsets(Type.systemBars(), Insets.of(0, 63, 0, 48)).setInsets(Type.displayCutout(), Insets.of(0, 80, 0, 0)).build()` to the root leaves it padded (0, 80, 0, 48) (edge-to-edge, cutout included);
  - the installed package requests no permissions (`PackageInfo.requestedPermissions` null or empty). This reads the debug unit-test manifest, so it is only a regression guard; the evidence for NF-0003.1 is `aapt2 dump permissions` on the release APK;
  - the app label is "White Noise", the application ID is `io.github.markotranda.whitenoise`, and the application has an icon.
- **Build checks, run by hand and recorded in the Result:**
  - `./gradlew testDebugUnitTest lint assembleDebug` passes. `lint { warningsAsErrors = true }` makes any lint warning fail the build; version-check IDs (`GradleDependency`, `NewerVersionAvailable`, `AndroidGradlePluginVersion`) are disabled if they show up, since they depend on what was released since and aren't about this code;
  - `assembleRelease` with no `WN_*` vars, and with them set to blank strings, fails at `validateSigningRelease`;
  - `assembleRelease` with a throwaway PKCS12 keystore in a temp dir outside the repo succeeds; `apksigner verify`, `aapt2 dump badging` (versionName/versionCode from `-P`, minSdk 33, targetSdk 37, application ID with `-PappIdSuffix=.spike`) and `aapt2 dump permissions` (none) on the APK; `stat -c %s` ≤ 10 MB (NF-0006.1);
  - `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` lists nothing but the Kotlin standard library (`kotlin-stdlib` and `org.jetbrains:annotations`, both Apache-2.0, added by AGP's built-in Kotlin; R8 strips what's unused) (NF-0003.2). The Result names each tool's license (NF-0005.1);
  - `git ls-files` contains no `*.jks`, `*.p12`, `*.keystore` or passwords.

### Decisions
- **Orientation:** keep `android:screenOrientation="portrait"` and suppress the lint warning with `tools:ignore` and a comment, rather than dropping the lock as the item's Requirements say. *Decided by the definition:* S-0001 says "Portrait only", S-0001.5 says rotating the phone doesn't rotate the screen, and landscape is out of scope. Android 16+ ignores the lock only on large screens (smallest width ≥ 600 dp); phones like the S24 FE still honour it. Reported as a `NOTE:` so the review can confirm. Reversing it is one manifest attribute.
- **Backup:** `allowBackup="false"` plus cloud-backup-excluding `dataExtractionRules`; no `fullBackupContent` (minSdk 33). On Android 12+ `allowBackup="false"` already turns cloud backup off, so the cloud exclusions are belt-and-braces and satisfy lint. Device-to-device transfer stays allowed, so settings can move to a new phone; D-0001 only excludes cloud backup. *Definition* (D-0001) and *convention*.
- **Theme parent** `android:Theme.Material.NoActionBar` rather than DeviceDefault, so One UI's vendor styling can't change it; `enforceNavigationBarContrast=false` for S-0001's "bars blend into the background". *Convention*.
- **`launchMode`:** the spike's `singleTask` is dropped; a later item can add it when notification taps need it. *Convention*.
- **`-PappIdSuffix` validated** (empty or starting with `.`). *Convention*.
- **`android.useAndroidX`** is left out unless Robolectric's test dependencies need it; it never affects the APK. *Convention*.
- **Colors** `#0A1020` / `#7F9CC9`: *convention* within S-0001.2's limits; the real palette is S-0001's item's to tune.
- **Version defaults** `0.0.0-dev` / `1`, as in the spike: *convention*.
- **Configuration cache stays on** (as in the spike). The README says to pass `--no-configuration-cache` for a release build with the real key, as CI does, so the passwords are never written to the cache. *Convention*, following W-0002.
- **Lint warnings fail the build** (`warningsAsErrors`). *Convention*.
- **Empty screen** with no text: "no controls yet" per the item; *convention*.
- **Robolectric SDK** pinned with `@Config(sdk = [37])`: *convention* (W-0001 verified it).

### Risks
- Robolectric 4.18.1 pulls AndroidX test libraries, which may force `android.useAndroidX=true` even though the app uses no AndroidX. That setting doesn't add anything to the APK.
- Lint's `GradleDependency`/`NewerVersionAvailable` checks may warn about newer versions; those are informational and left alone unless they fail the build.

## Result

Branch `w/W-0004-app-skeleton` (5 commits). The Android project now sits at the repo root:
- **Build setup:** AGP 9.5.3 with built-in Kotlin 2.4.21, and the Gradle 9.9.3 wrapper.
- **SDK levels:** compileSdk 37.2, build-tools 36.0.0, minSdk 33, targetSdk 37.
- **App:** one `MainActivity` showing an empty navy (`#0A1020`) screen that pads itself by the system-bar and cutout insets.
- **Theme:** always dark, light bar icons, and no navigation-bar contrast scrim.
- **Icon and backup:** an adaptive wave icon with a themed (monochrome) layer; `allowBackup="false"` plus `dataExtractionRules`.
- **Tests:** JUnit plus Robolectric 4.18.1.
- **Docs:** README and `.gitignore`.

**Checks (all run):**
- `./gradlew testDebugUnitTest lint assembleDebug` passes: 12 tests, and lint finds "No issues found" with `warningsAsErrors = true`.
- **Red check:** with `MainActivity` stubbed out, the 3 behavior tests (root view, background, insets) failed. The 6 resource and manifest tests already passed, because the resources had been written before the tests.
- **Signing failures:** `assembleRelease` fails at `validateSigningRelease` when the `WN_*` variables are missing, and also when they are blank.
- **Signed release:** with a throwaway PKCS12 keystore in a temp dir outside the repo (deleted afterwards), the build succeeds:
  - v2-signed;
  - `-PversionName=1.2.3 -PversionCode=1002003 -PappIdSuffix=.spike` gives `io.github.markotranda.whitenoise.spike` 1.2.3 / 1002003;
  - minSdk 33 and targetSdk 37 (aapt2 badging).
- **Permissions (NF-0003.1):** `aapt2 dump permissions` lists none, and the merged release manifest has no `<uses-permission>`.
- **Size (NF-0006.1):** the release APK is 24,750 bytes.
- **Dependencies (NF-0003.2):** the release runtime classpath holds only `kotlin-stdlib` 2.4.21 and `org.jetbrains:annotations` 13.0, both Apache-2.0 and added by AGP's built-in Kotlin. There are no other libraries.
- **Licenses (NF-0005.1):**
  - Gradle, AGP, Kotlin and Robolectric (MIT) are Apache-2.0 or MIT.
  - JUnit 4 is EPL-1.0.
  - Temurin JDK is GPLv2 with the Classpath Exception.
  - The Android SDK is free; its terms were accepted in W-0001.
- **No secrets:** no keystore or password is committed. `.gitignore` excludes `*.jks`, `*.keystore` and `*.p12`.

**Deviations from the plan:**
- **Portrait lock kept** against the item's "no locked orientation", as the plan's Decisions say. S-0001 and S-0001.5 call for portrait only. Lint's `LockedOrientationActivity` and `DiscouragedApi` are suppressed with a comment; both were confirmed to fire without the suppression.
- **Added after the build review:** a clear error for a non-numeric or <1 `-PversionCode`, and a warning naming the missing `WN_*` variables when only some are set.
- **`android.useAndroidX` not needed:** Robolectric runs without it.
