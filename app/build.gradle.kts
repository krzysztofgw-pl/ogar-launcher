plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Telefon przyjmuje aktualizację tylko z wyższym numerem niż zainstalowany.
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
        versionName = "0.0.${buildNumber.get()}"
    }

    signingConfigs {
        // Wspólny klucz wersji testowych leży poza repozytorium. Bez niego Gradle użyje lokalnego klucza debug.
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
            // Osobny identyfikator: wersja testowa działa obok wersji ze Sklepu Play.
            applicationIdSuffix = ".dev"
            signingConfigs.findByName("dev")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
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
}
