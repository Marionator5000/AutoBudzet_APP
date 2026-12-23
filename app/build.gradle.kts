import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val appVersionCode = Properties()
    .apply { rootProject.file("version.properties").inputStream().use(::load) }
    .getProperty("versionCode").trim().toInt()

android {
    namespace = "pl.autobudzet.app"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "pl.autobudzet.app"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        // Ten sam zapis co VersionNumber.format w :core
        versionName = "%d.%03d".format(appVersionCode / 1000, appVersionCode % 1000)
    }

    // Klucz podpisu żyje tylko w sekretach GitHuba i u właściciela
    val keystorePath = providers.environmentVariable("AUTOBUDZET_KEYSTORE").orNull
    val keystorePassword = providers.environmentVariable("AUTOBUDZET_KEYSTORE_PASSWORD").orNull
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = "autobudzet"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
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
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
}
