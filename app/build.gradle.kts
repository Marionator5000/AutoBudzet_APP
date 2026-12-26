import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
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
        // Zarejestrowana w Google; do 0.024 była to pl.autobudzet.app, której darmowe konto nie przyjmuje
        applicationId = "pl.autobudzet5000.app"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        // Tylko procesory telefonów; model do odczytu tekstu zajmuje kilka MB na każdy rodzaj
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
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
            // Bez nieużywanego kodu i zasobów, bo telefon pobiera cały plik przy każdej aktualizacji
            optimization { enable = true }
            proguardFiles("proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions.unitTests {
        isIncludeAndroidResources = true
        // Zrzuty ekranów z testów trafiają do app/build/zrzuty
        all {
            it.systemProperty("roborazzi.test.record", "true")
            // Na GitHubie nie ma innego śladu po błędzie niż to, co wypisze test
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
        }
    }

    // Skompresowane w pliku, bo aktualizacja pobiera się z GitHuba w całości; telefon rozpakuje je przy instalacji
    packaging { jniLibs { useLegacyPackaging = true } }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Schemat bazy w repozytorium: na nim opierają się testy przejścia na nowsze wersje
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.play.services)
    implementation(libs.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.play.auth)
    implementation(libs.work.runtime)
    implementation(libs.camera.camera2)
    implementation(libs.camera.view)
    implementation(libs.camera.mlkit)
    implementation(libs.mlkit.text)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    testImplementation(libs.work.testing)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.compose.ui.test.manifest)
}
