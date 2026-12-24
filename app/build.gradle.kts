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
        versionCode = 62
        versionName = "1.36.11"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        buildConfig = true
    }

    // Personal signing key for release builds, so every new release APK installs as an update
    // over the previous one. CI decodes the SIGNING_KEYSTORE_B64 repo secret to the path in
    // MIRABELLE_KEYSTORE, passes the SIGNING_KEYSTORE_PASSWORD secret as
    // MIRABELLE_KEYSTORE_PASSWORD and the key's alias as MIRABELLE_KEY_ALIAS. Without them,
    // release builds remain unsigned; debug builds always use Android's debug key.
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
            // JaCoCo report of the JVM tests: createDebugUnitTestCoverageReport
            // (checked by scripts/check_coverage.py in CI).
            enableUnitTestCoverage = true
        }
        release {
            // Published on releases: shrunk, not debuggable, signed with the personal key
            // when configured (unsigned otherwise).
            if (personalKeystore != null) signingConfig = signingConfigs.getByName("personal")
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

// --- Mutation testing: Pitest on the word engine (scripts/check_mutation.py checks the score) ---
// It mutates the compiled engine classes and runs the engine's JVM tests against each mutant.
// Run it on the seed dictionaries in res/raw: the typo corpus needs the full ones and is left out.
val pitest by configurations.creating

dependencies {
    pitest("org.pitest:pitest-command-line:1.20.4")
}

tasks.register<JavaExec>("mutationTest") {
    group = "verification"
    description = "Mutation testing of the word engine with Pitest (report in build/reports/pitest)."
    val unitTests = tasks.named<Test>("testDebugUnitTest")
    dependsOn(unitTests.map { it.classpath })
    classpath = pitest
    mainClass.set("org.pitest.mutationtest.commandline.MutationCoverageReport")
    // The arguments are only known in doFirst: declare what they point to, so that a change to the
    // engine, its tests or the dictionaries they read runs Pitest again.
    inputs.files(unitTests.map { it.classpath }).withPropertyName("testClasspath")
    inputs.dir("src/main/java").withPropertyName("sources")
    inputs.dir("src/main/res/raw").withPropertyName("dictionaries")
    val reportDir = layout.buildDirectory.dir("reports/pitest")
    outputs.dir(reportDir)
    doFirst {
        val testClasspath = unitTests.get().classpath.files.filter { it.exists() }
        // Only the app's own compiled classes (a folder or a jar in build/) are mutated, never the tests'.
        val buildDir = layout.buildDirectory.get().asFile
        val mutable = testClasspath.filter {
            it.startsWith(buildDir) && !it.path.contains("UnitTest") && it.name != "R.jar"
        }
        println("Pitest mutates: " + mutable.joinToString { it.relativeTo(buildDir).path })
        args(
            "--classPath", testClasspath.joinToString(","),
            "--mutableCodePaths", mutable.joinToString(","),
            "--targetClasses", "com.mirabelle.keyboard.engine.*",
            "--targetTests", "com.mirabelle.keyboard.engine.*",
            "--excludedTestClasses",
            "com.mirabelle.keyboard.engine.AutocorrectCorpusTest,com.mirabelle.keyboard.engine.AutoLanguageCorpusTest," +
                "com.mirabelle.keyboard.engine.ContextModelTest",
            // Kotlin's generated null checks: removing them changes nothing a test can see.
            "--avoidCallsTo", "kotlin.jvm.internal",
            "--sourceDirs", file("src/main/java").path,
            "--reportDir", reportDir.get().asFile.path,
            "--outputFormats", "HTML,XML",
            "--timestampedReports", "false",
            "--threads", Runtime.getRuntime().availableProcessors().toString()
        )
    }
}
