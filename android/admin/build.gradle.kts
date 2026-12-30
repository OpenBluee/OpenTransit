import java.io.FileInputStream
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
  if (keystorePropertiesFile.exists()) {
    FileInputStream(keystorePropertiesFile).use { load(it) }
  }
}

android {
  namespace = "eu.openblue.transit.admin"
  compileSdk = 36
  defaultConfig {
    applicationId = "eu.openblue.transit.admin"
    minSdk = 24
    targetSdk = 35
    versionCode = 1
    versionName = "1.0.0"
  }

  signingConfigs {
    create("release") {
      val storePath = keystoreProperties.getProperty("storeFile")
        ?: System.getenv("OPENTRANSIT_KEYSTORE_PATH")
      if (!storePath.isNullOrBlank()) {
        storeFile = rootProject.file(storePath)
      }
      storePassword = keystoreProperties.getProperty("storePassword")
        ?: System.getenv("OPENTRANSIT_STORE_PASSWORD")
      keyAlias = keystoreProperties.getProperty("keyAlias")
        ?: System.getenv("OPENTRANSIT_KEY_ALIAS")
      keyPassword = keystoreProperties.getProperty("keyPassword")
        ?: System.getenv("OPENTRANSIT_KEY_PASSWORD")
      enableV1Signing = false
      enableV2Signing = true
      enableV3Signing = false
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      signingConfig = signingConfigs.getByName("release")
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
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation("androidx.credentials:credentials:1.5.0")
  implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
  implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
}

