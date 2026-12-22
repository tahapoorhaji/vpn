plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.vegavpn.engine.tunbridge"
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
    api(project(":core:model"))
    // Local AAR is compileOnly here to avoid AGP "Direct local .aar file dependencies" error in library AAR builds.
    // Packaged directly into :app via implementation(files(...)).
    compileOnly(files("libs/hev-socks5-tunnel-2.21.0.aar"))
    testImplementation(files("libs/hev-socks5-tunnel-2.21.0.aar"))
    testImplementation(libs.junit4)
}
