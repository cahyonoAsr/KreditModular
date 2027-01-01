import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  // alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.bukukredit.bukukredit"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.bukukredit.bukukredit"
    minSdk = 24
    targetSdk = 36
    versionCode = 62
    versionName = "2.46.0-hybrid"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = System.getenv("KEY_ALIAS") ?: "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isDebuggable = false
      isJniDebuggable = false
      isPseudoLocalesEnabled = false
      isCrunchPngs = true
      isMinifyEnabled = true
      isShrinkResources = true
      vcsInfo {
        include = false
      }
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
    create("r8") {
      initWith(getByName("release"))
      vcsInfo {
        include = false
      }
      signingConfig = signingConfigs.getByName("debugConfig")
      matchingFallbacks += listOf("release", "debug")
      // Trim emulator x86/x86_64 native libs for phone-targeted R8 APK (release AAB retains all ABIs)
      val enableArm64Split = (project.findProperty("enableArm64ApkSplit")?.toString()?.toBooleanStrictOrNull()) == true
      if (!enableArm64Split) {
        ndk {
          abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
      }
    }
  }
  val enableArm64ApkSplit = (project.findProperty("enableArm64ApkSplit")?.toString()?.toBooleanStrictOrNull()) == true
  splits {
    abi {
      isEnable = enableArm64ApkSplit
      reset()
      include("arm64-v8a")
      isUniversalApk = false
    }
  }
  androidResources {
    localeFilters += listOf("id", "in", "en")
  }
  bundle {
    abi { enableSplit = true }
    density { enableSplit = true }
    language { enableSplit = true }
  }
  packaging {
    resources {
      excludes += setOf(
        "META-INF/AL2.0",
        "META-INF/LGPL2.1",
        "META-INF/LICENSE*",
        "META-INF/**/LICENSE*",
        "META-INF/NOTICE*",
        "META-INF/**/NOTICE*",
        "META-INF/DEPENDENCIES",
        "META-INF/CHANGES",
        "META-INF/README*",
        "META-INF/proguard/**",
        "META-INF/maven/**",
        "META-INF/*.version",
        "META-INF/version-control-info.textproto",
        "**/*.proto",
        "DebugProbesKt.bin",
        "kotlin-tooling-metadata.json"
      )
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all { testTask ->
        // Isolate Robolectric + Compose UI test classes in fresh forks so shared Choreographer/Looper state
        // never leaks between test classes and triggers AppNotIdleException in GitHub CI.
        // On CI runners (2-4 vCPU / 7-16 GB RAM), keep maxParallelForks=1 so forked Robolectric JVMs
        // never trigger Linux OOM killer (exit 137) or CPU starvation timeouts.
        val isCi = System.getenv("CI").equals("true", ignoreCase = true)
        testTask.forkEvery = 1L
        testTask.maxHeapSize = "1536m"
        testTask.maxParallelForks = if (isCi) 1 else (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 2)
        testTask.testLogging {
          events(
            org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED,
            org.gradle.api.tasks.testing.logging.TestLogEvent.SKIPPED
          )
          exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
          showExceptions = true
          showCauses = true
          showStackTraces = true
        }
      }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  lint {
    checkReleaseBuilds = false
    abortOnError = false
    warningsAsErrors = false
    htmlReport = true
    xmlReport = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences) // Diganti ke MMKV + StateFlow (kecepatan mikrodetik)
  implementation(libs.tencent.mmkv)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.firebase.config)
  implementation(libs.firebase.messaging)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.fragment.ktx)
  implementation(libs.androidx.profileinstaller)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.play.services.auth)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
