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
    // Native libhev-socks5-tunnel.so (API 26, 16 KB aligned) is built in CI by build-tunbridge
    // and placed under src/main/jniLibs/<abi>/. Java wrapper lives in src/main/java/hev/htproxy/.
    testImplementation(libs.junit4)
}
