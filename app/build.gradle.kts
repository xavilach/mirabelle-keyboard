plugins {
    id("com.android.application")
}

android {
    namespace = "com.mirabelle.keyboard"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mirabelle.keyboard"
        minSdk = 26
        targetSdk = 36
        versionCode = 26
        versionName = "1.17.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Personal signing key, so every new APK installs as an update over the previous one.
    // CI decodes the SIGNING_KEYSTORE_B64 repo secret to the path in MIRABELLE_KEYSTORE, passes the
    // SIGNING_KEYSTORE_PASSWORD secret as MIRABELLE_KEYSTORE_PASSWORD and the key's alias as
    // MIRABELLE_KEY_ALIAS. Without them, Android's throwaway debug key is used.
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
            // JaCoCo report of the JVM tests: createDebugUnitTestCoverageReport
            // (checked by scripts/check_coverage.py in CI).
            enableUnitTestCoverage = true
        }
        release {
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

    // Android lint: errors fail the build; warnings are reported (build/reports/lint-results-debug.html).
    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = false
        htmlReport = true
        xmlReport = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Show the autocorrect corpus score (and any skipped test) in the CI log.
        unitTests.all {
            // Robolectric with native graphics draws full-size screenshots (ScreenSizesTest).
            it.maxHeapSize = "2g"
            it.testLogging {
                events("passed", "skipped", "failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                showStandardStreams = true
            }
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.autofill:autofill:1.1.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}

// --- Kotlin style: ktlint (rules in /.editorconfig) ---
val ktlint by configurations.creating

dependencies {
    ktlint("com.pinterest.ktlint:ktlint-cli:1.5.0") {
        attributes { attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL)) }
    }
}

val ktlintSources = listOf("src/**/*.kt", "*.kts", "../*.kts")

tasks.register<JavaExec>("ktlintCheck") {
    group = "verification"
    description = "Checks Kotlin code style with ktlint."
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    args(ktlintSources)
}

tasks.register<JavaExec>("ktlintFormat") {
    group = "formatting"
    description = "Fixes Kotlin code style with ktlint."
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    args(listOf("-F") + ktlintSources)
}
