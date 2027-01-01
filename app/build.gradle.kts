import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.example.walkrun"
    compileSdk = 36

    defaultConfig {
        // The Google Play id. Play rejects com.example.*, and the id can never change after publishing.
        // Debug builds (the APK on GitHub) have their own id, see androidComponents below.
        applicationId = "com.gadinassi.walkrun"
        minSdk = 26
        targetSdk = 36
        // Raise both for every version (and the watch, in wear/build.gradle.kts).
        // GitHub publishes a release for a new versionName, and the installed app offers it.
        versionCode = 13
        versionName = "1.11"

        // OAuth 2.0 *Web application* client ID from Google Cloud Console.
        // An Android client with this package name and the signing SHA-1 must exist in the same project.
        // AdMob: the WalkRun app and its "app open" ad unit. Debug builds use Google's test ids (below),
        // because real ads seen or tapped on the developer's own phone can get the AdMob account suspended.
        manifestPlaceholders["admobAppId"] = "ca-app-pub-8028256336722063~2670130329"
        buildConfigField("String", "AD_UNIT_APP_OPEN", "\"ca-app-pub-8028256336722063/1768112192\"")

        // Where "הצעות לשיפור והערות" sends to. Empty = the button explains that it is not set yet.
        buildConfigField("String", "FEEDBACK_EMAIL", "\"gnassi@gmail.com\"")

        buildConfigField("String", "WEB_CLIENT_ID", "\"246895549277-cupplv185nkdj0iaids9139b6f9rek5c.apps.googleusercontent.com\"")
    }

    // The permanent WalkRun key (signing/keystore.properties, not in git).
    // Its SHA-1 is registered in Google Cloud, so sign-in, Gmail, Drive and updates depend on it.
    // Without the file (for example on a new computer), the build falls back to the local debug key.
    val signingProps = rootProject.file("signing/keystore.properties")
    val walkrunKey = if (signingProps.exists()) {
        val p = Properties().apply { signingProps.inputStream().use { load(it) } }
        signingConfigs.create("walkrun") {
            storeFile = rootProject.file("signing/" + p.getProperty("storeFile"))
            storePassword = p.getProperty("storePassword")
            keyAlias = p.getProperty("keyAlias")
            keyPassword = p.getProperty("keyPassword")
        }
    } else null

    // The Google Play UPLOAD key (signing/upload.properties, not in git). Play rejects debug-signed bundles.
    // Without the file, the release bundle is left unsigned instead of being signed with a debug key.
    val uploadProps = rootProject.file("signing/upload.properties")
    val uploadKey = if (uploadProps.exists()) {
        val p = Properties().apply { uploadProps.inputStream().use { load(it) } }
        signingConfigs.create("upload") {
            storeFile = rootProject.file("signing/" + p.getProperty("storeFile"))
            storePassword = p.getProperty("storePassword")
            keyAlias = p.getProperty("keyAlias")
            keyPassword = p.getProperty("keyPassword")
        }
    } else null

    buildTypes {
        debug {
            walkrunKey?.let { signingConfig = it }
            // Google's TEST ids: always a "Test Ad", no earnings, safe to see and tap.
            manifestPlaceholders["admobAppId"] = "ca-app-pub-3940256099942544~3347511713"
            buildConfigField("String", "AD_UNIT_APP_OPEN", "\"ca-app-pub-3940256099942544/9257395921\"")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = uploadKey
        }
    }
    testOptions {
        // JVM unit tests: Android calls (like Log) return default values instead of throwing.
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // play-services-ads 25 is built with a newer Kotlin; its API is plain Java-style, so reading it is safe.
        freeCompilerArgs += listOf("-Xskip-metadata-version-check")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// The APK published on GitHub. Its id is not the Play id, so both can be installed on one phone.
// Until version 1.0 the id was com.example.walkrun. The key that signed it was lost, and Android updates an app only
// with the same key. With a new id, the new app is installed next to the old one, and the workouts move with the
// Google Drive backup (the hidden Drive folder belongs to the Google Cloud project, not to the id or the key).
androidComponents {
    onVariants(selector().withBuildType("debug")) { it.applicationId.set("com.gadinassi.walkrun.direct") }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    // Authorization for the Gmail send scope (automatic report emails).
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    // Health Connect: workouts, distance, steps and calories also appear in Google Fit and other apps.
    implementation("androidx.health.connect:connect-client:1.1.0-alpha12")
    // Wear OS watch app: live data to the watch, pause/resume/stop from the watch.
    implementation("com.google.android.gms:play-services-wearable:18.2.0")

    // Google ad when the app opens (app open ad), with the Google consent form (UMP) where the law asks for one.
    implementation("com.google.android.gms:play-services-ads:25.5.0")
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")

    // Asks Google Play if a newer version is available (only the Play build; see AppUpdate).
    implementation("com.google.android.play:app-update:2.1.0")

    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.40.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.40.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    // The real org.json for JVM tests (Android's copy is only a stub there).
    testImplementation("org.json:json:20240303")
}

// Unit tests check the Hebrew texts: run them with a Hebrew default locale (the app follows the phone).
tasks.withType<Test>().configureEach {
    systemProperty("user.language", "iw")
    systemProperty("user.country", "IL")
    systemProperty("roborazzi.test.record", "true")
    // The public Google mirror of Maven Central.
    systemProperty("robolectric.dependency.repo.id", "google-maven-central")
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
    testLogging { showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    maxHeapSize = "3g"
}
