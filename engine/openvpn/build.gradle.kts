plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

val enableNativeOpenVpn = file("src/main/cpp/third_party/openvpn3/CMakeLists.txt").exists() ||
    file("src/main/cpp/third_party/openvpn3/client/ovpncli.cpp").exists()

android {
    namespace = "com.vegavpn.engine.openvpn"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
        if (enableNativeOpenVpn) {
            externalNativeBuild {
                cmake {
                    cppFlags("-std=c++17", "-fexceptions", "-frtti", "-O2")
                    arguments(
                        "-DANDROID_STL=c++_shared",
                        "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    )
                }
            }
        }
    }

    if (enableNativeOpenVpn) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.31.6"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":engine:api"))
    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
}
