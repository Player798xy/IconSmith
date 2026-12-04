import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
  if (keystorePropertiesFile.isFile) {
    keystorePropertiesFile.inputStream().use(::load)
  }
}

android {
  namespace = "com.iconsmith.studio"
  compileSdk = 36
  defaultConfig {
    applicationId = "com.iconsmith.studio"
    minSdk = 26
    targetSdk = 36
    versionCode = 19
    versionName = "1.4.0"
  }

  signingConfigs {
    create("release") {
      val storeFilePath = keystoreProperties.getProperty("storeFile")?.trim().orEmpty()
      if (storeFilePath.isNotEmpty()) {
        val resolvedFromRoot = rootProject.file(storeFilePath)
        storeFile = if (resolvedFromRoot.isFile) resolvedFromRoot else file(storeFilePath)
        storePassword = keystoreProperties.getProperty("storePassword")
        keyAlias = keystoreProperties.getProperty("keyAlias")
        keyPassword = keystoreProperties.getProperty("keyPassword")
        enableV1Signing = true
        enableV2Signing = true
        enableV3Signing = true
      }
    }
  }

  flavorDimensions += "distribution"
  productFlavors {
    create("play") {
      dimension = "distribution"
    }
    create("sideload") {
      dimension = "distribution"
      applicationIdSuffix = ".sideload"
      versionNameSuffix = "-sideload"
    }
  }

  buildTypes {
    release {
      val releaseSigning = signingConfigs.getByName("release")
      if (releaseSigning.storeFile?.isFile == true) {
        signingConfig = releaseSigning
      }
      // Keep R8 minification disabled unless on-device verification confirms
      // apksig ASN.1 reflection, Compose, and Navigation3 serialization stay intact.
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  testOptions {
    unitTests.isIncludeAndroidResources = true
    unitTests.all {
      val generateAssets = providers.systemProperty("generateSiteAssets").orNull
      if (generateAssets != null) {
        it.systemProperty("generateSiteAssets", generateAssets)
      }
    }
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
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
  "sideloadImplementation"(libs.android.apksig)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)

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
