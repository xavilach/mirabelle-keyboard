plugins {
    id("com.android.application")
}

android {
    namespace = "com.t9bilingual.ime"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.t9bilingual.ime"
        minSdk = 26
        targetSdk = 36
        versionCode = 49
        versionName = "0.25.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Personal signing key, so every new APK installs as an update over the previous one.
    // CI decodes the SIGNING_KEYSTORE_B64 repo secret to the path in T9_KEYSTORE and passes the
    // SIGNING_KEYSTORE_PASSWORD secret as T9_KEYSTORE_PASSWORD. The password is never in the repo.
    // Without both, Android's throwaway debug key is used (then each install needs an uninstall first).
    val personalKeystorePassword = System.getenv("T9_KEYSTORE_PASSWORD")?.takeIf { it.isNotEmpty() }
    val personalKeystore =
        System.getenv("T9_KEYSTORE")
            ?.let { file(it) }
            ?.takeIf { it.exists() && personalKeystorePassword != null }
    signingConfigs {
        if (personalKeystore != null) {
            create("personal") {
                storeFile = personalKeystore
                storeType = "pkcs12"
                storePassword = personalKeystorePassword
                keyAlias = "t9bilingual"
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
            it.testLogging {
                events("passed", "skipped", "failed")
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
