plugins {
    alias(libs.plugins.android.application)
}

// Version from the tag in CI: ./gradlew assembleRelease -PversionName=1.2.3 -PversionCode=10203
val appVersionName = providers.gradleProperty("versionName").getOrElse("0.0.0-dev")
val appVersionCode = providers.gradleProperty("versionCode").map { it.toInt() }.getOrElse(1)
// Spike builds (spike-v* tags) install side by side with the real app: -PappIdSuffix=.spike
val appIdSuffix = providers.gradleProperty("appIdSuffix").getOrElse("")

// Release signing comes only from the environment (CI secrets); never from the repo.
// If any is missing, AGP's validateSigningRelease fails the build ("Keystore file not set"),
// so no unsigned or debug-signed release APK is produced (DL-0002.3).
val signingEnv = listOf("WN_KEYSTORE_FILE", "WN_KEYSTORE_PASSWORD", "WN_KEY_ALIAS", "WN_KEY_PASSWORD")
    .associateWith { providers.environmentVariable(it).orNull?.takeIf { v -> v.isNotBlank() } } // blank = missing (Actions gives "" for absent secrets)

android {
    namespace = "io.github.markotranda.whitenoise"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "io.github.markotranda.whitenoise"
        minSdk = 33
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName
        applicationIdSuffix = appIdSuffix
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "1g"
            // Long-run tests (8 h of brown noise) only when asked: -Pslow=true
            it.systemProperty("slow", providers.gradleProperty("slow").getOrElse("false"))
            it.testLogging { events("passed", "failed", "skipped"); showStandardStreams = true }
        }
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.18.1") // probe only
}
