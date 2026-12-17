import groovy.json.JsonSlurper

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

val gsFile = rootProject.file("app/google-services.json")
val cfgFile = rootProject.file("app/src/main/res/values/firebase_applet_config.xml")

android {
  namespace = "com.ansheats.delivery"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.ansheats.delivery"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    if (gsFile.exists()) {
      @Suppress("UNCHECKED_CAST")
      val gs = JsonSlurper().parse(gsFile) as Map<String, Any>
      val info = gs["project_info"] as Map<String, Any>
      val clients = gs["client"] as List<Map<String, Any>>
      val client0 = clients.first()
      val clientInfo = client0["client_info"] as Map<String, Any>
      val apiKeys = client0["api_key"] as List<Map<String, Any>>
      val oauths = client0["oauth_client"] as List<Map<String, Any>>
      val webClient = oauths.firstOrNull { (it["client_type"] as Number).toInt() == 3 }?.get("client_id")?.toString() ?: ""

      resValue("string", "project_id", info["project_id"].toString())
      resValue("string", "gcm_defaultSenderId", info["project_number"].toString())
      resValue("string", "google_storage_bucket", info["storage_bucket"].toString())
      resValue("string", "google_app_id", clientInfo["mobilesdk_app_id"].toString())
      resValue("string", "google_api_key", apiKeys.first()["current_key"].toString())
      resValue("string", "default_web_client_id", webClient)
    } else {
      resValue("string", "project_id", "")
      resValue("string", "gcm_defaultSenderId", "")
      resValue("string", "google_storage_bucket", "")
      resValue("string", "google_app_id", "")
      resValue("string", "google_api_key", "")
      resValue("string", "default_web_client_id", "")
    }
    if (cfgFile.exists()) {
      val match = Regex("""<string name="firestore_database_id"[^>]*>([^<]+)</string>""").find(cfgFile.readText())
      if (match != null) {
        resValue("string", "firestore_database_id", match.groupValues[1])
      } else {
        resValue("string", "firestore_database_id", "(default)")
      }
    } else {
      resValue("string", "firestore_database_id", "(default)")
    }
  }

  signingConfigs {
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    debug {
      signingConfig = signingConfigs.getByName("debugConfig")
    }
    release {
      isMinifyEnabled = false
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    resValues = true
  }
  packaging {
    jniLibs {
      useLegacyPackaging = true
    }
  }
}

dependencies {
  implementation(project(":core"))
}
