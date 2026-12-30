import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun localOrEnv(propKey: String, envKey: String): String =
    (localProperties.getProperty(propKey) ?: System.getenv(envKey) ?: "")
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")

android {
    namespace = "com.app.payables"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.app.payables"
        minSdk = 26
        targetSdk = 36
        versionCode = 14
        versionName = "2.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField(
            "String",
            "FREECURRENCY_API_KEY",
            "\"${localOrEnv("freecurrency.api.key", "FREECURRENCY_API_KEY")}\""
        )
        buildConfigField(
            "String",
            "BRANDFETCH_API_KEY",
            "\"${localOrEnv("brandfetch.api.key", "BRANDFETCH_API_KEY")}\""
        )
        buildConfigField(
            "String",
            "OUTLOOK_CLIENT_ID",
            "\"${localOrEnv("outlook.client.id", "OUTLOOK_CLIENT_ID")}\""
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            ndk {
                debugSymbolLevel = "FULL"
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        noCompress += listOf("pack", "zlib")
    }
    bundle {
        language {
            enableSplit = false
        }
    }
    packaging {
        resources {
            excludes += listOf(
                "META-INF/LICENSE.md",
                "META-INF/NOTICE.md",
                "META-INF/DEPENDENCIES",
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.window)
    implementation(libs.androidx.biometric)

    // Jetpack Compose (Compose 1.12.1 BOM + Material 3 1.5.0 Expressive for Android 17 / API 37.0)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)

    // Material Icons
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)

    // Room database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // WorkManager for background tasks
    implementation(libs.androidx.work.runtime.ktx)

    // Gson for JSON serialization
    implementation(libs.gson)

    // Ktor for networking
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)

    // Kotlinx Serialization
    implementation(libs.kotlinx.serialization.json)

    // Coil for image loading
    implementation(libs.coil.compose)
    implementation(libs.coil.svg)
    implementation(libs.androidsvg.aar)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    // Jetpack Security
    implementation(libs.androidx.security.crypto)

    // Angus Mail (includes jakarta.mail API + IMAPS provider) for on-device email scanning
    implementation(libs.angus.jakarta.mail)

    // ML Kit GenAI Prompt API for on-device Gemini Nano inference via Android AICore
    implementation(libs.mlkit.genai.prompt)

    // LiteRT-LM for on-device local .litertlm model inference
    implementation(libs.litertlm.android)

    // Jetpack AppFunctions for Android 16+/17 on-device AI agent tool calling
    implementation(libs.androidx.appfunctions)
    ksp(libs.androidx.appfunctions.compiler)

    // Google Sign-In and Drive API
    implementation(libs.play.services.auth)
    implementation(libs.google.api.client.android) {
        exclude(group = "org.apache.httpcomponents")
    }
    implementation(libs.google.api.services.drive) {
        exclude(group = "org.apache.httpcomponents")
    }
}
