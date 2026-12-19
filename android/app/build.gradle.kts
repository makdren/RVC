import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.baselineprofile)
}

fun env(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

val signingProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "app.rvc"
    ndkVersion = "27.2.12479018"
    buildToolsVersion = "37.0.0"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.makdren.rvc"
        minSdk = 26
        targetSdk = 35
        val tagVersion = (findProperty("rvcVersion") as String?)?.removePrefix("v")
        versionName = tagVersion ?: "1.0.0"
        versionCode = tagVersion?.split('.', '-')?.let { p -> p[0].toInt() * 10000 + p[1].toInt() * 100 + p[2].toInt() } ?: 10000
        buildConfigField("String", "UPDATE_REPO", "\"${findProperty("rvcUpdateRepo") ?: "makdren/RVC"}\"")
    }

    signingConfigs {
        create("release") {
            val keystore = env("RVC_KEYSTORE") ?: signingProps.getProperty("storeFile")
            if (keystore != null) {
                storeFile = file(keystore)
                val password = env("RVC_KEYSTORE_PASSWORD") ?: signingProps.getProperty("storePassword")
                storePassword = password
                keyAlias = env("RVC_KEY_ALIAS") ?: signingProps.getProperty("keyAlias") ?: "rvc"
                keyPassword = env("RVC_KEY_PASSWORD") ?: signingProps.getProperty("keyPassword") ?: password
            }
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".dev" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.getByName("release").takeIf { it.storeFile != null }?.let { signingConfig = it }
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        // Полные базы из libv2ray.aar заменены урезанными из app/src/main/assets.
        ignoreAssetsPattern = "!geoip-only-cn-private.dat:!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~"
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources.excludes += listOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "DebugProbesKt.bin", "kotlin-tooling-metadata.json")
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.google.zxing:core:3.5.4")
    implementation("io.github.aimalygin:xray-rust-mobile:0.12.0")
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))
    implementation(project(":shared"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.extended)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime)
    // Ставит Baseline Profile при установке из APK (не только из Google Play).
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
}
