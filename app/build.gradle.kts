plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "app.komnibus"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.komnibus"
        minSdk = 33
        targetSdk = 36
        versionCode = 24
        versionName = "1.3.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KOMNIBUS_KEYSTORE_PATH")
                ?: System.getenv("KOMIBUS_KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank() && file(keystorePath).exists()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KOMNIBUS_KEYSTORE_PASSWORD")
                    ?: System.getenv("KOMIBUS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KOMNIBUS_KEY_ALIAS")
                    ?: System.getenv("KOMIBUS_KEY_ALIAS")
                keyPassword = System.getenv("KOMNIBUS_KEY_PASSWORD")
                    ?: System.getenv("KOMIBUS_KEY_PASSWORD")
            }
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val resolvedKeystorePath = System.getenv("KOMNIBUS_KEYSTORE_PATH")
                ?: System.getenv("KOMIBUS_KEYSTORE_PATH")
            val hasReleaseKeystore = !resolvedKeystorePath.isNullOrBlank() &&
                file(resolvedKeystorePath).exists()
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                // Allows sideloading R8-optimized alpha APKs directly on Android devices
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlinOptions {
        jvmTarget = "21"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(project(":core:network"))
    implementation(project(":core:ui"))
    implementation(project(":source:api"))
    implementation(project(":source:local"))
    implementation(project(":source:selfhosted"))
    implementation(project(":source:mihon-compat"))
    implementation(project(":source:quickjs"))
    implementation(project(":engine:reader"))
    implementation(project(":engine:downloader"))
    implementation(project(":engine:resolver"))
    implementation(project(":engine:metadata"))
    implementation(project(":engine:smartpanel"))
    implementation(project(":engine:sync"))
    implementation(project(":engine:notes"))

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(project(":feature:home"))
    implementation(project(":feature:library"))
    implementation(project(":feature:pulllist"))
    implementation(project(":feature:guides"))
    implementation(project(":feature:extensions"))
    implementation(project(":feature:workdetail"))
    implementation(project(":feature:reader"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.window)
    implementation(libs.androidx.profileinstaller)

    implementation(libs.coil.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
