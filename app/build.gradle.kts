plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val appVersionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
// Build d'une release (tag « v1.2.3 ») : la version affichée est celle du tag.
val releaseVersion: String? = System.getenv("GITHUB_REF_NAME")
    ?.takeIf { System.getenv("GITHUB_REF_TYPE") == "tag" && it.startsWith("v") }
    ?.removePrefix("v")

android {
    namespace = "com.tvsausage.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tvsausage.app"
        minSdk = 24
        targetSdk = 35
        versionCode = appVersionCode
        versionName = releaseVersion ?: "0.1.$appVersionCode"
    }

    signingConfigs {
        // Clé de signature dédiée au sideload : elle garde la même signature d'un build
        // à l'autre, donc les mises à jour s'installent par-dessus sans désinstaller.
        create("sideload") {
            storeFile = rootProject.file("keystore/tvsausage-sideload.jks")
            storePassword = "tvsausage"
            keyAlias = "tvsausage"
            keyPassword = "tvsausage"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("sideload")
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("sideload")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        generateLocaleConfig = true
    }
    lint {
        // Toutes les erreurs dans le log de la CI, pas seulement la première.
        textReport = true
        textOutput = file("stdout")
    }
}

android.testOptions.unitTests.isIncludeAndroidResources = true
// Schémas Room exportés : lus par le test de migration (Robolectric lit les assets de l'app de debug).
android.sourceSets.getByName("debug").assets.srcDir("$projectDir/schemas")

tasks.withType<Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showCauses = true
        showStackTraces = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material.icons)
    // Composants tactiles de la version mobile (téléphone).
    implementation(libs.compose.material3)
    implementation(libs.tv.material)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)

    testImplementation(libs.junit)
    testImplementation(libs.kxml2)
    testImplementation(libs.robolectric)
    testImplementation(libs.room.testing)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
