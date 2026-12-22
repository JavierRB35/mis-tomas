plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "es.jrb.mistomas.data"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    testOptions.unitTests.isIncludeAndroidResources = true
}

// MigracionesTest lee los esquemas exportados: si cambian, hay que volver a pasar los tests.
tasks.withType<Test>().configureEach { inputs.dir("$projectDir/schemas") }

room { schemaDirectory("$projectDir/schemas") }

dependencies {
    api(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.androidx.core)
    implementation(libs.androidx.datastore)
    api(libs.coroutines.android)
    implementation(libs.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.test.core)
    testImplementation(libs.test.ext)
    testImplementation(libs.room.testing)
    testImplementation(libs.coroutines.test)
}
