plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinAndroid)
    alias(libs.plugins.composeCompiler)
}

android {
    namespace = "com.alertetcl.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.alertetcl.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 8
        versionName = "2.2"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }

    // Les véhicules en 3D et les images de la page « À propos », les mêmes fichiers que l'application iOS.
    sourceSets["main"].assets.srcDirs(rootProject.file("modeles3d"), rootProject.file("apropos"))

    packaging {
        resources.excludes += setOf(
            "META-INF/AL2.0", "META-INF/LGPL2.1",
            "META-INF/DEPENDENCIES", "META-INF/INDEX.LIST"
        )
    }

    // Config de signature déclarée seulement si les propriétés locales existent :
    // sans elles, la configuration Gradle doit rester utilisable (debug, CI, clone frais).
    signingConfigs {
        val storeFilePath = providers.gradleProperty("ALERTETCL_STORE_FILE").orNull
        if (storeFilePath != null) {
            create("release") {
                storeFile     = file(storeFilePath)
                storePassword = providers.gradleProperty("ALERTETCL_STORE_PASSWORD").orNull
                keyAlias      = providers.gradleProperty("ALERTETCL_KEY_ALIAS").orNull
                keyPassword   = providers.gradleProperty("ALERTETCL_KEY_PASSWORD").orNull
            }
        }
    }

    buildTypes {
        release {
            // R8 retire de l'application publiée ce dont elle ne se sert pas et raccourcit les noms, ce que la Play Console demande
            // d'ici février 2027. Les bibliothèques (sérialisation, Ktor, MapLibre, Play Billing, WorkManager) apportent leurs propres
            // règles de conservation ; les nôtres sont dans proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}

dependencies {
    implementation(project(":shared"))

    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.maplibre.android)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)

    implementation(libs.billing.client)

    debugImplementation(libs.compose.ui.tooling)
}
