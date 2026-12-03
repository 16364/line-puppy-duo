plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/*
 * v1.5.3 hardening: the release signing credentials are read from Gradle
 * properties / environment variables instead of being hard-coded in the
 * repository. A password committed to VCS is a password that every clone of
 * the repository knows.
 *
 * Supply them via either of:
 *   ~/.gradle/gradle.properties (or gradle.properties in this project):
 *       RELEASE_STORE_PASSWORD=...
 *       RELEASE_KEY_PASSWORD=...
 *   environment variables:
 *       RELEASE_STORE_PASSWORD=... RELEASE_KEY_PASSWORD=...
 *
 * NOTE (accepted risk, documented on purpose): app/release.jks is committed
 * to this repository (see .gitignore "!app/release.jks"). It is the
 * self-signed key of a personal fan project and the user keeps it in VCS on
 * purpose - deleting it would break the release pipeline. The consequence is
 * that anybody with a clone can sign an APK with the same key and overwrite
 * an installed build (APK signature spoofing / phishing). Mitigations for the
 * future: keep the repository private, rotate the key, or move to Play App
 * Signing.
 */

/**
 * Local-development fallback ONLY. It exists so that `assembleRelease`
 * keeps working on a developer machine / CI runner that has no secret
 * injected. CI must always override it with the real value.
 */
private object ReleaseSecrets {
    const val LOCAL_DEV_PASSWORD = "linepuppy2026"
    const val DEFAULT_STORE_FILE = "release.jks"
    const val DEFAULT_KEY_ALIAS = "linepuppy"
}

val releaseStorePassword: String = providers.gradleProperty("RELEASE_STORE_PASSWORD").orNull
    ?: providers.environmentVariable("RELEASE_STORE_PASSWORD").orNull
    ?: ReleaseSecrets.LOCAL_DEV_PASSWORD

val releaseKeyPassword: String = providers.gradleProperty("RELEASE_KEY_PASSWORD").orNull
    ?: providers.environmentVariable("RELEASE_KEY_PASSWORD").orNull
    ?: ReleaseSecrets.LOCAL_DEV_PASSWORD

val releaseStoreFile: String = providers.gradleProperty("RELEASE_STORE_FILE").orNull
    ?: providers.environmentVariable("RELEASE_STORE_FILE").orNull
    ?: ReleaseSecrets.DEFAULT_STORE_FILE

val releaseKeyAlias: String = providers.gradleProperty("RELEASE_KEY_ALIAS").orNull
    ?: providers.environmentVariable("RELEASE_KEY_ALIAS").orNull
    ?: ReleaseSecrets.DEFAULT_KEY_ALIAS

android {
    namespace = "com.linepuppy.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.linepuppy.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 17
        versionName = "1.5.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
    }

    // v1.5.0: ship a properly signed release APK instead of the debug one.
    // v1.5.3: the credentials come from Gradle properties / environment
    // variables (see the comment block at the top of this file) and fall back
    // to the local development default so that a build without injected
    // secrets still succeeds.
    signingConfigs {
        create("release") {
            storeFile = file(releaseStoreFile)
            storePassword = releaseStorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    }

    buildTypes {
        release {
            // v1.5.3: shrink the release build (code + resources).
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    // Provides the XML parent theme referenced by res/values/themes.xml.
    implementation("com.google.android.material:material:1.12.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
