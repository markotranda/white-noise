plugins {
    alias(libs.plugins.android.application)
}

// Version from the tag in CI: ./gradlew assembleRelease -PversionName=1.2.3 -PversionCode=1002003
val appVersionName = providers.gradleProperty("versionName").getOrElse("0.0.0-dev")
val appVersionCode = providers.gradleProperty("versionCode").getOrElse("1").let {
    requireNotNull(it.toIntOrNull()?.takeIf { code -> code >= 1 }) { "-PversionCode must be a positive integer, got '$it'" }
}
// Spike builds (spike-v* tags) install side by side with the real app: -PappIdSuffix=.spike
val appIdSuffix = providers.gradleProperty("appIdSuffix").getOrElse("").also {
    require(it.isEmpty() || it.startsWith(".")) { "-PappIdSuffix must be empty or start with '.', got '$it'" }
}

// Release signing comes only from the environment (CI secrets or a local shell), never from the repo.
// Blank counts as missing: GitHub Actions passes "" for an absent secret. If any value is missing,
// AGP's validateSigningRelease fails the build ("Keystore file not set for signing config release"),
// so no unsigned or debug-signed release APK is ever produced.
val signingEnv = listOf("WN_KEYSTORE_FILE", "WN_KEYSTORE_PASSWORD", "WN_KEY_ALIAS", "WN_KEY_PASSWORD")
    .associateWith { providers.environmentVariable(it).orNull?.takeIf { v -> v.isNotBlank() } }
if (signingEnv.values.any { it != null } && signingEnv.values.any { it == null }) {
    // AGP's own message would only say "Keystore file not set"; name what is actually missing.
    logger.warn("Release signing disabled, missing or blank: " + signingEnv.filterValues { it == null }.keys.joinToString())
}

android {
    namespace = "io.github.markotranda.whitenoise"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "io.github.markotranda.whitenoise"
        applicationIdSuffix = appIdSuffix
        minSdk = 33
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (signingEnv.values.all { it != null }) {
                storeFile = file(signingEnv.getValue("WN_KEYSTORE_FILE")!!)
                storePassword = signingEnv["WN_KEYSTORE_PASSWORD"]
                keyAlias = signingEnv["WN_KEY_ALIAS"]
                keyPassword = signingEnv["WN_KEY_PASSWORD"]
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        warningsAsErrors = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "1g"
            // Long-run tests (8 h of noise) only when asked: ./gradlew testDebugUnitTest -Pslow=true
            it.systemProperty("slow", providers.gradleProperty("slow").getOrElse("false"))
            it.testLogging { events("passed", "failed", "skipped") }
        }
    }
}

dependencies {
    // Test-only. The app itself has no library dependencies (NF-0003.2).
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    // Instrumented smoke test on the CI emulator (W-0006); test APK only.
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
