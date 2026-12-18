plugins {
    id("com.android.application")
}

// Mirabelle updater: a separate app that keeps the keyboard up to date from this repository's
// GitHub releases, so the keyboard itself needs no INTERNET permission (docs/SPEC.md, D-1).
android {
    namespace = "com.mirabelle.updater"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mirabelle.updater"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "1.2.0"
    }

    // The same personal key as the keyboard (see app/build.gradle.kts), so each build installs
    // over the last. Without it, Android's throwaway debug key is used.
    val personalKeystorePassword = System.getenv("MIRABELLE_KEYSTORE_PASSWORD")?.takeIf { it.isNotEmpty() }
    val personalKeyAlias = System.getenv("MIRABELLE_KEY_ALIAS")?.takeIf { it.isNotEmpty() }
    val personalKeystore =
        System.getenv("MIRABELLE_KEYSTORE")
            ?.let { file(it) }
            ?.takeIf { it.exists() && personalKeystorePassword != null && personalKeyAlias != null }
    signingConfigs {
        if (personalKeystore != null) {
            create("personal") {
                storeFile = personalKeystore
                storeType = "pkcs12"
                storePassword = personalKeystorePassword
                keyAlias = personalKeyAlias
                keyPassword = personalKeystorePassword
            }
        }
    }

    buildTypes {
        debug {
            if (personalKeystore != null) signingConfig = signingConfigs.getByName("personal")
        }
        // The APK that is released and installed: shrunk, not debuggable, same key as debug builds.
        release {
            signingConfig = signingConfigs.findByName("personal") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = false
        htmlReport = true
        xmlReport = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.testLogging {
                events("passed", "skipped", "failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }
}

dependencies {
    // Android's org.json is a stub in JVM tests: use the real one there.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
