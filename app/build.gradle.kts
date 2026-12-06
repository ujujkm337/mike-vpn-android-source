import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val libv2rayFile = layout.projectDirectory.file("libs/libv2ray.aar")
val libv2raySha256 = "2efdf731b1ed624eb1cb0d5a4d0aa95c0672e89f9702226d1ba2dc90308630b6"
val useLocalLibv2ray = providers.gradleProperty("MIKEVPN_USE_LOCAL_LIBV2RAY").orNull == "true"
val configuredAbis = providers.gradleProperty("ABI_FILTERS").orNull
    ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
    ?: setOf("arm64-v8a")
val supportedAbis = setOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
require(configuredAbis.isNotEmpty() && configuredAbis.all { it in supportedAbis }) {
    "ABI_FILTERS must contain one or more of: ${supportedAbis.joinToString() }"
}

val downloadLibv2ray = tasks.register("downloadLibv2ray") {
    outputs.file(libv2rayFile)
    outputs.upToDateWhen { false }
    doLast {
        val target = libv2rayFile.asFile
        fun sha256(file: File): String = MessageDigest.getInstance("SHA-256")
            .digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }

        if (useLocalLibv2ray) {
            check(target.isFile) { "Place a compatible libv2ray.aar in app/libs before using MIKEVPN_USE_LOCAL_LIBV2RAY=true" }
            logger.lifecycle("Using caller-supplied AndroidLibXrayLite AAR")
            return@doLast
        }
        if (target.exists() && sha256(target) == libv2raySha256) {
            logger.lifecycle("Using verified AndroidLibXrayLite AAR")
            return@doLast
        }
        target.parentFile.mkdirs()
        val temporary = File(target.parentFile, "libv2ray.aar.download")
        val connection = (URI.create("https://github.com/2dust/AndroidLibXrayLite/releases/download/v26.10.31/libv2ray.aar").toURL()
            .openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 180_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "MikeVPN-Android-build")
        }
        try {
            connection.inputStream.use { input ->
                temporary.outputStream().buffered().use { output -> input.copyTo(output) }
            }
        } finally {
            connection.disconnect()
        }
        val actual = sha256(temporary)
        check(actual == libv2raySha256) {
            "AndroidLibXrayLite checksum mismatch: expected $libv2raySha256, got $actual"
        }
        check(!target.exists() || target.delete()) { "Could not replace stale libv2ray.aar" }
        check(temporary.renameTo(target)) { "Could not install verified libv2ray.aar" }
        logger.lifecycle("Downloaded and verified AndroidLibXrayLite AAR")
    }
}

tasks.configureEach {
    if (name == "preBuild") dependsOn(downloadLibv2ray)
}

android {
    namespace = "com.mikevpn.client"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.mikevpn.client"
        minSdk = 24
        targetSdk = 37
        versionCode = 3_000_000
        versionName = "3.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += configuredAbis
        }
    }

    flavorDimensions += "audience"
    productFlavors {
        create("admin") {
            dimension = "audience"
            applicationIdSuffix = ".debug"
        }
        create("consumer") {
            dimension = "audience"
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
        }
        release {
            isMinifyEnabled = true
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Prototype-only: these local test builds use the debug certificate. Replace it
            // with a protected CI keystore before distribution; variant package IDs differ.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    testOptions {
        unitTests.all {
            it.useJUnitPlatform()
        }
    }
}

// Only these two variants are supported: admin debug and consumer release.
// In particular, there is no adminRelease artifact to accidentally distribute.
androidComponents {
    beforeVariants(selector().all()) { variant ->
        val audience = variant.productFlavors
            .firstOrNull { it.first == "audience" }
            ?.second
        val supportedBuildType = if (audience == "admin") "debug" else "release"
        if (variant.buildType != supportedBuildType) {
            variant.enable = false
        }
    }
}

dependencies {
    implementation(files(libv2rayFile))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.gson)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
