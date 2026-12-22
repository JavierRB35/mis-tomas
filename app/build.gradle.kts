plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val appVersionName = property("appVersionName") as String
val (vx, vy, vz) = appVersionName.split(".").map { it.toInt() }
require(vy < 100 && vz < 100) { "appVersionName: Y y Z deben ser menores que 100" }

// La clave de firma llega por variables de entorno (GitHub Actions) y nunca se guarda en el repositorio.
val keystore: String? = System.getenv("MISTOMAS_KEYSTORE")

android {
    namespace = "es.jrb.mistomas"
    compileSdk = 36

    defaultConfig {
        applicationId = "es.jrb.mistomas"
        minSdk = 26
        targetSdk = 36
        versionCode = vx * 10000 + vy * 100 + vz
        versionName = appVersionName
        val updateUrl = findProperty("updateUrl") as String?
            ?: "https://github.com/JavierRB35/mis-tomas-updates/releases/latest/download/latest.json"
        buildConfigField("String", "UPDATE_URL", "\"$updateUrl\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("MISTOMAS_STORE_PASSWORD")
            keyAlias = System.getenv("MISTOMAS_KEY_ALIAS")
            keyPassword = System.getenv("MISTOMAS_KEY_PASSWORD")
        }
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions.unitTests.isIncludeAndroidResources = true
    lint {
        abortOnError = true
        checkDependencies = true
        // Las versiones se suben a propósito, no por novedad; y la app es solo en español.
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable", "OldTargetApi")
    }
}

dependencies {
    implementation(project(":core-ui"))
    implementation(project(":data"))
    implementation(project(":updater"))
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.navigation)
    implementation(libs.androidx.work)
    implementation(libs.androidx.exif)
    debugImplementation(libs.compose.tooling)
    debugImplementation(libs.compose.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.test.core)
    testImplementation(libs.test.ext)
    testImplementation(libs.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test.junit)
}
