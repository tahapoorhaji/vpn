plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.vegavpn.engine.singbox"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":engine:api"))
    // Local libbox.aar compiled from SagerNet/sing-box v1.14.10 via gomobile.
    // compileOnly here (packaged into :app) to avoid AGP direct local .aar library errors.
    compileOnly(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar"))))
    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
}
