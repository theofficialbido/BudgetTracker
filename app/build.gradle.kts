plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Android only installs an APK over the installed app (keeping its data) if it has the same package, the same signing
// key and a higher versionCode. The versionCode is minutes since 2026-01-01, so every build is newer than the last one
// without anyone remembering to bump it.
val appVersionCode = ((System.currentTimeMillis() - 1_767_225_600_000L) / 60_000L).toInt()
val appVersionName = "1.28"

// Where the in-app updater looks for new releases: GitHub "owner/repo". Forks can pass -PupdateRepo=owner/repo.
val updateRepo = (findProperty("updateRepo") as String?)?.takeIf { it.isNotBlank() } ?: "theofficialbido/BudgetTracker"

// Release signing comes from RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS and RELEASE_KEY_PASSWORD,
// as environment variables or Gradle properties of the same name. Without all four, the release build is signed with
// the debug key, so anyone can still build and install it.
val releaseSigning: Map<String, String?> =
    listOf("RELEASE_STORE_FILE", "RELEASE_STORE_PASSWORD", "RELEASE_KEY_ALIAS", "RELEASE_KEY_PASSWORD").associateWith { key ->
        (findProperty(key) as String?)?.takeIf { it.isNotBlank() } ?: System.getenv(key)?.takeIf { it.isNotBlank() }
    }
val hasReleaseKey = releaseSigning.values.all { it != null }

android {
    namespace = "app.budgetsync"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.budgetsync"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(releaseSigning.getValue("RELEASE_STORE_FILE")!!)
                storePassword = releaseSigning.getValue("RELEASE_STORE_PASSWORD")
                keyAlias = releaseSigning.getValue("RELEASE_KEY_ALIAS")
                keyPassword = releaseSigning.getValue("RELEASE_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
        }
    }
    lint { checkReleaseBuilds = false }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true   // Robolectric reads the manifest and resources
    }
}

kotlin { jvmToolchain(17) }

// Room writes each database version's schema here; the files are committed, so a change without a migration shows up in review.
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

/**
 * Optional, for BaseCamp users on Windows: builds the release APK and copies it with a version.json to
 * %LOCALAPPDATA%\BudgetSync\update, where BaseCamp serves it to the app's "Check for update" button.
 */
tasks.register("publishUpdate") {
    group = "distribution"
    dependsOn("assembleRelease")
    doLast {
        val dir = File(System.getenv("LOCALAPPDATA") ?: error("LOCALAPPDATA is not set"), "BudgetSync/update")
        dir.mkdirs()
        val apk = layout.buildDirectory.file("outputs/apk/release/app-release.apk").get().asFile
        apk.copyTo(File(dir, "app.apk"), overwrite = true)
        File(dir, "version.json").writeText("""{"versionCode":$appVersionCode,"versionName":"$appVersionName"}""")
        println("Published BudgetSync $appVersionName (build $appVersionCode) to $dir")
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.vm)
    implementation(libs.lifecycle.runtime)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.work.runtime)
    implementation(libs.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.json.test)
    testImplementation(libs.robolectric)
}
