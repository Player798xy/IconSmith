import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
  if (keystorePropertiesFile.isFile) {
    keystorePropertiesFile.inputStream().use(::load)
  }
}

val appVersionName = "1.8.0"

android {
  namespace = "com.iconsmith.studio"
  compileSdk = 36
  defaultConfig {
    applicationId = "com.iconsmith.studio"
    minSdk = 26
    targetSdk = 36
    versionCode = 26
    versionName = appVersionName
  }

  base.archivesName.set("IconSmith-v$appVersionName")

  signingConfigs {
    create("release") {
      val storeFilePath = (System.getenv("ICONSMITH_STORE_FILE")
        ?: keystoreProperties.getProperty("storeFile"))?.trim().orEmpty()
      val storePass = System.getenv("ICONSMITH_STORE_PASSWORD")
        ?: keystoreProperties.getProperty("storePassword")
      val aliasName = System.getenv("ICONSMITH_KEY_ALIAS")
        ?: keystoreProperties.getProperty("keyAlias")
      val keyPass = System.getenv("ICONSMITH_KEY_PASSWORD")
        ?: keystoreProperties.getProperty("keyPassword")
      if (storeFilePath.isNotEmpty() && !storePass.isNullOrEmpty() && !aliasName.isNullOrEmpty() && !keyPass.isNullOrEmpty()) {
        val resolvedFromRoot = rootProject.file(storeFilePath)
        storeFile = if (resolvedFromRoot.isFile) resolvedFromRoot else file(storeFilePath)
        storePassword = storePass
        keyAlias = aliasName
        keyPassword = keyPass
        enableV1Signing = false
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
      val hasSigning = releaseSigning.storeFile?.isFile == true
      val requireSigning = providers.gradleProperty("requireReleaseSigning")
        .map { it.equals("true", ignoreCase = true) }
        .getOrElse(false)
      if (hasSigning) {
        signingConfig = releaseSigning
      } else if (requireSigning) {
        throw GradleException("Release signing keystore is required (-PrequireReleaseSigning=true) but missing.")
      } else {
        logger.warn("IconSmith: release signing keystore not found; release APK will be unsigned.")
      }
      isMinifyEnabled = true
      isShrinkResources = true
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
}
