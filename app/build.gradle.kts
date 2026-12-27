import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.aboutlibraries)
    alias(libs.plugins.roborazzi)
}

val keystorePropsFile = rootProject.file("signing.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}
val envKeystorePath = System.getenv("VEGA_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val envKeystorePassword = System.getenv("VEGA_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
val envKeyAlias = System.getenv("VEGA_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val envKeyPassword = System.getenv("VEGA_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val ciRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()

android {
    namespace = "com.vegavpn.android"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.vegavpn.android"
        minSdk = 26
        targetSdk = 36
        versionCode = (ciRunNumber ?: 0) + 10
        versionName = "2.5.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    androidResources {
        localeFilters += listOf("en", "fa")
    }

    signingConfigs {
        val envKeystoreFile = envKeystorePath?.let { file(it) }?.takeIf { it.exists() }
        if (envKeystoreFile != null && envKeystorePassword != null && envKeyAlias != null && envKeyPassword != null) {
            create("release") {
                storeFile = envKeystoreFile
                storePassword = envKeystorePassword
                keyAlias = envKeyAlias
                keyPassword = envKeyPassword
            }
        } else if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    val enableAbiSplits = providers.gradleProperty("enableAbiSplits")
        .map { it.toBoolean() }
        .getOrElse(false)

    splits {
        abi {
            if (enableAbiSplits) {
                isEnable = true
                reset()
                include("arm64-v8a", "armeabi-v7a")
                isUniversalApk = false
            } else {
                isEnable = false
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
            if (!enableAbiSplits) {
                ndk {
                    abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
                }
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (!enableAbiSplits) {
                ndk {
                    abiFilters += listOf("arm64-v8a", "armeabi-v7a")
                }
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("roborazzi.test.record", System.getProperty("roborazzi.test.record") ?: "false")
            }
        }
    }

    packaging {
        jniLibs {
            // Required so ProcessBuilder can execute libxray_bin.so and libarman_bin.so
            // directly from applicationInfo.nativeLibraryDir across all Android versions.
            useLegacyPackaging = true
        }
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/INDEX.LIST",
                "META-INF/*.kotlin_module",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
            )
        }
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = true
        disable += setOf(
            "GradleDependency",
            "NewerVersionAvailable",
            "ObsoleteSdkInt",
            "UnusedResources",
            "AndroidGradlePluginVersion",
        )
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

aboutLibraries {
    offlineMode.set(true)
    export {
        outputFile.set(rootProject.file("reports/aboutlibraries.json"))
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:crypto"))
    implementation(project(":core:database"))
    implementation(project(":core:diagnostics"))
    implementation(project(":core:network"))
    implementation(project(":core:parser"))
    implementation(project(":core:smartconnect"))
    implementation(project(":core:vpn"))

    implementation(project(":engine:api"))
    implementation(project(":engine:tunbridge"))
    implementation(project(":engine:singbox"))
    // Package prebuilt sing-box libbox.aar directly in :app (AGP 8.13+ forbids direct local .aar in library AARs).
    // hev-socks5-tunnel is compiled in CI for android-26 directly into :engine:tunbridge/src/main/jniLibs/.
    implementation(fileTree(mapOf("dir" to "../engine/singbox/libs", "include" to listOf("*.aar"))))
    implementation(project(":engine:xray"))
    implementation(project(":engine:openvpn"))
    implementation(project(":engine:amneziawg"))
    implementation(project(":engine:arman"))

    implementation(project(":feature:dashboard"))
    implementation(project(":feature:servers"))
    implementation(project(":feature:engines"))
    implementation(project(":feature:importer"))
    implementation(project(":feature:subscriptions"))
    implementation(project(":feature:vault"))
    implementation(project(":feature:smartconnect"))
    implementation(project(":feature:stats"))
    implementation(project(":feature:diagnostics"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.metrics.performance)
    implementation(libs.aboutlibraries.core)
    implementation(libs.aboutlibraries.compose.m3)
    implementation(libs.zxing.core)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    ksp(libs.kotlin.metadata.jvm)
    annotationProcessor(libs.kotlin.metadata.jvm)
    implementation(libs.androidx.hilt.navigation.compose)

    debugImplementation(libs.leakcanary.android)

    testImplementation(libs.junit4)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.sqlcipher.android)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
