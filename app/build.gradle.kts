import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.warikoda.vouchercheck"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "io.github.warikoda.vouchercheck"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
        localeFilters += listOf("en", "de")
        noCompress += "traineddata"
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    val keyProperties = rootProject.file("key.properties")
    val releaseSigning = if (!project.hasProperty("unsignedRelease") && keyProperties.exists()) {
        val properties = Properties().apply { keyProperties.inputStream().use(::load) }
        fun requiredProperty(name: String): String =
            requireNotNull(properties.getProperty(name)?.takeIf(String::isNotBlank)) {
                "Missing signing property: $name"
            }

        signingConfigs.create("release") {
            storeFile = rootProject.file(requiredProperty("storeFile"))
            storePassword = requiredProperty("storePassword")
            keyAlias = requiredProperty("keyAlias")
            keyPassword = requiredProperty("keyPassword")
        }
    } else {
        null
    }

    buildTypes.named("release") {
        signingConfig = releaseSigning
        isMinifyEnabled = true
        isShrinkResources = true
        isCrunchPngs = false
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }

    packaging.jniLibs.useLegacyPackaging = false
    testOptions.unitTests.all { it.systemProperty("repoRoot", rootDir.absolutePath) }
}

kotlin {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

tasks.configureEach {
    if (name.contains("ArtProfile")) enabled = false
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.zxing.cpp)
    implementation(libs.tesseract4android)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
}
