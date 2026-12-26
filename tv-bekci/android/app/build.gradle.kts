plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.yuzay.tvbekci"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.yuzay.tvbekci"
        minSdk = 28
        targetSdk = 34
        versionCode = 6
        versionName = "1.1.3"
        ndk { abiFilters += "armeabi-v7a" }   // TV stick 32 bit ARM
    }
    val imzaDosyasi = rootProject.file("imza/tvbekci.jks")
    signingConfigs {
        create("imza") {
            storeFile = rootProject.file("imza/tvbekci.jks")
            storePassword = "tvbekci"
            keyAlias = "tvbekci"
            keyPassword = "tvbekci"
        }
    }
    buildTypes {
        // Menü denemesi için ayrı uygulama: kurulu olanın ayarlarına dokunmaz
        debug { applicationIdSuffix = ".deneme" }
        release {
            isMinifyEnabled = false
            // imza/tvbekci.jks yoksa debug anahtarıyla imzalanır (TV'deki sürümün üstüne kurulamaz)
            signingConfig = if (imzaDosyasi.exists()) signingConfigs.getByName("imza") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // sing-box ve cloudflared program olarak çalıştırılır: diske açılmalı ve olduğu gibi kalmalı
    packaging { jniLibs { useLegacyPackaging = true; keepDebugSymbols += "**/*.so" } }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20160810")
}

// Deneme derlemesi küçük kalsın: VPN programları yalnızca asıl sürümde
androidComponents { onVariants(selector().withBuildType("debug")) { it.packaging.jniLibs.excludes.add("**/*.so") } }
