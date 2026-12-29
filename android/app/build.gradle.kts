import java.io.FileInputStream
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
  if (keystorePropertiesFile.exists()) {
    FileInputStream(keystorePropertiesFile).use { load(it) }
  }
}

android {
  namespace = "eu.openblue.transit"
  compileSdk = 36
  defaultConfig {
    applicationId = "eu.openblue.transit"
    minSdk = 24
    targetSdk = 35
    versionCode = 113
    versionName = "3.1.1"
  }

  dependenciesInfo {
    includeInApk = false
    includeInBundle = false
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

  flavorDimensions += "brand"
  productFlavors {
    create("openTransit") {
      dimension = "brand"
      applicationId = "eu.openblue.transit"
      buildConfigField("boolean", "IS_OPEN_WC", "false")
    }
    create("openWc") {
      dimension = "brand"
      applicationId = "eu.openblue.openwc"
      buildConfigField("boolean", "IS_OPEN_WC", "true")
    }
  }

  buildTypes {
    release {
      signingConfig = signingConfigs.getByName("release")
      isMinifyEnabled = false
      vcsInfo.include = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = true
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.osmdroid.android)
  implementation("com.google.zxing:core:3.5.3")
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
}
