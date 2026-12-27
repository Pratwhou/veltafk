import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
  if (keystorePropsFile.exists()) {
    keystorePropsFile.inputStream().use { load(it) }
  }
}

android {
  namespace = "com.pratwhou.pocketcraft"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.pratwhou.veltlauncher"
    minSdk = 26
    targetSdk = 36
    versionCode = 35
    versionName = "2.0.4"
  }

  signingConfigs {
    val storePath = keystoreProps.getProperty("storeFile")
    if (!storePath.isNullOrBlank()) {
      create("playRelease") {
        storeFile = rootProject.file(storePath)
        storePassword = keystoreProps.getProperty("storePassword")
        keyAlias = keystoreProps.getProperty("keyAlias")
        keyPassword = keystoreProps.getProperty("keyPassword")
      }
    }
  }

  flavorDimensions += "edition"
  productFlavors {
    create("public") {
      dimension = "edition"
      buildConfigField("boolean", "OWNER_EDITION", "false")
    }
    create("owner") {
      dimension = "edition"
      applicationIdSuffix = ".owner"
      versionNameSuffix = "-owner"
      buildConfigField("boolean", "OWNER_EDITION", "true")
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      signingConfig = signingConfigs.findByName("playRelease") ?: signingConfigs.getByName("debug")
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro"
      )
    }
    debug {
      isMinifyEnabled = false
    }
  }

  bundle {
    abi { enableSplit = true }
    density { enableSplit = true }
    language { enableSplit = true }
  }

  compileOptions {
    isCoreLibraryDesugaringEnabled = true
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
      excludes += "/META-INF/INDEX.LIST"
      excludes += "/META-INF/io.netty.versions.properties"
      excludes += "/META-INF/DEPENDENCIES"
      excludes += "/META-INF/LICENSE*"
      excludes += "/META-INF/license/**"
      excludes += "/META-INF/licenses/**"
      excludes += "/META-INF/NOTICE*"
      excludes += "/META-INF/native-image/**"
      excludes += "/META-INF/native/**"
    }
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  coreLibraryDesugaring(libs.desugar.jdk.libs)

  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)

  implementation(libs.androidx.core.ktx)
  implementation("androidx.fragment:fragment:1.8.5")
  implementation("androidx.work:work-runtime:2.10.0")
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons)
  debugImplementation(libs.androidx.compose.ui.tooling)

  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.okhttp)
  implementation(libs.mcprotocollib) {
    exclude(group = "org.cloudburstmc.math", module = "api")
    exclude(group = "com.nukkitx.fastutil")
  }
  implementation(libs.bedrock.connection) {
    exclude(group = "io.netty", module = "netty-transport-native-epoll")
    exclude(group = "io.netty", module = "netty-transport-native-kqueue")
  }
  implementation(libs.minecraft.auth)
  implementation(libs.play.services.ads)

  testImplementation(libs.junit)
}
