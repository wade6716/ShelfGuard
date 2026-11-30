import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

val localProperties = Properties().apply {
    val propFile = rootProject.file("local.properties")
    if (propFile.exists()) {
        propFile.inputStream().use { load(it) }
    }
}

fun resolveConfig(key: String, defaultValue: String = ""): String {
    val envVal = System.getenv(key)?.trim()
    if (!envVal.isNullOrEmpty()) return envVal
    val propVal = localProperties.getProperty(key)?.trim()
    if (!propVal.isNullOrEmpty()) return propVal
    return defaultValue
}

fun escapeBuildConfigString(value: String): String {
    return value.replace("\\", "\\\\").replace("\"", "\\\"")
}

val supabaseUrlConfig = resolveConfig("SUPABASE_URL")
val supabaseKeyConfig = resolveConfig("SUPABASE_PUBLISHABLE_KEY")

android {
    namespace = "com.shelfguard.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.shelfguard.app"
        minSdk = 26
        targetSdk = 34

        val customVersionCode = project.findProperty("versionCode")?.toString()?.toIntOrNull() ?: 1
        val customVersionName = project.findProperty("versionName")?.toString() ?: "1.0.0"

        versionCode = customVersionCode
        versionName = customVersionName

        buildConfigField("String", "SUPABASE_URL", "\"${escapeBuildConfigString(supabaseUrlConfig)}\"")
        buildConfigField("String", "SUPABASE_KEY", "\"${escapeBuildConfigString(supabaseKeyConfig)}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    signingConfigs {
        create("release") {
            val keystorePath = resolveConfig("KEYSTORE_FILE")
            val keystorePassword = resolveConfig("KEYSTORE_PASSWORD")
            val keyAliasVal = resolveConfig("KEY_ALIAS")
            val keyPasswordVal = resolveConfig("KEY_PASSWORD")

            val keystoreFileObj = if (keystorePath.isNotEmpty()) file(keystorePath) else null
            if (keystoreFileObj != null && keystoreFileObj.exists() &&
                keystorePassword.isNotEmpty() && keyAliasVal.isNotEmpty() && keyPasswordVal.isNotEmpty()
            ) {
                storeFile = keystoreFileObj
                storePassword = keystorePassword
                keyAlias = keyAliasVal
                keyPassword = keyPasswordVal
            } else {
                // Open-source local builds without release secrets fall back to debug signing cleanly
                initWith(signingConfigs.getByName("debug"))
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.hilt.navigation.compose)

    // CameraX
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.coil.compose)

    // ML Kit
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.mlkit.text.recognition)

    // Background & Network
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))

    debugImplementation(libs.androidx.ui.tooling)
}
