plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// A phone accepts an update only if its number is higher than the installed one.
val buildNumber = providers.environmentVariable("OGAR_BUILD_NUMBER").map(String::toInt).orElse(1)

val devKeystore: String? = providers.environmentVariable("OGAR_DEV_KEYSTORE").orNull?.ifBlank { null }
val devKeystorePassword: String? = providers.environmentVariable("OGAR_DEV_KEYSTORE_PASSWORD").orNull?.ifBlank { null }

android {
    namespace = "com.kgwlabs.ogar"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.kgwlabs.ogar"
        minSdk = 31
        targetSdk = 36
        versionCode = buildNumber.get()
        versionName = "0.1.${buildNumber.get()}"
    }

    signingConfigs {
        // The shared test key lives outside the repository. Without it Gradle uses the local debug key.
        if (devKeystore != null && devKeystorePassword != null) {
            create("dev") {
                storeFile = file(devKeystore)
                storePassword = devKeystorePassword
                keyAlias = "ogar-dev"
                keyPassword = devKeystorePassword
            }
        }
    }

    buildTypes {
        debug {
            // A separate ID lets the test version run next to the Play Store version.
            applicationIdSuffix = ".dev"
            signingConfigs.findByName("dev")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // The version handed over for testing on phones: small and as smooth as a release,
        // but with the ID and key of the test version, so it installs as its update.
        create("preview") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            applicationIdSuffix = ".dev"
            signingConfig = signingConfigs.findByName("dev") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Lists the available languages in the system's per-app language settings.
        generateLocaleConfig = true
        // Without this, library texts would show up in languages the app itself does not have.
        localeFilters += listOf("en", "pl")
    }

    packaging {
        // Meant for native desktop programs, over 100 kB in the app.
        resources.excludes += "META-INF/native-image/**"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric downloads Android itself during tests, from the same mirror as Gradle.
            it.systemProperty(
                "robolectric.dependency.repo.url",
                "https://maven-central.storage-download.googleapis.com/maven2",
            )
        }
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.anthropic.java)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
