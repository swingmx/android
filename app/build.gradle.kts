import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

// Local, gitignored signing credentials for release builds. Env vars (used by CI)
// take priority; this file is the fallback for local signed builds.
val keystoreProperties = Properties().apply {
    val propsFile = rootProject.file("keystore.properties")
    if (propsFile.exists()) propsFile.inputStream().use { load(it) }
}

// Local builds take their version from the latest release tag (v2.2.1-beta.1 -> 2.2.1-beta.1).
// CI passes -PversionName explicitly; both derive versionCode the same way.
// A beta tag may be written v2.2.1-beta-1; the version name is 2.2.1-beta.1 either way.
val appVersionName: String = (
    project.findProperty("versionName")?.toString()
        ?: providers.exec {
            commandLine("git", "describe", "--tags", "--abbrev=0", "--match", "v*")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim().removePrefix("v").ifEmpty { "0.0.0" }
    ).replace(Regex("""-beta-(\d+)$"""), "-beta.$1")

// 2.2.1-beta.3 -> 2020103 and 2.2.1 -> 2020199, so a beta always sorts below the stable release
// it leads to. Releases up to 2.2.0 shipped with major * 10000 + minor * 100 + patch and keep it.
val appVersionCode: Int = project.findProperty("versionCode")?.toString()?.toInt()
    ?: run {
        val parts = Regex("""(\d+)\.(\d+)\.(\d+)(?:-beta\.(\d+))?""").matchEntire(appVersionName)?.groupValues
        val (major, minor, patch) = parts?.subList(1, 4)?.map(String::toInt) ?: listOf(0, 0, 0)
        val beta = parts?.get(4)?.toIntOrNull()
        require(beta == null || beta in 1..98) { "Beta number must be between 1 and 98: $appVersionName" }
        val legacy = major * 10000 + minor * 100 + patch
        if (beta == null && legacy <= 20200) legacy
        else major * 1_000_000 + minor * 10_000 + patch * 100 + (beta ?: 99)
    }

android {
    namespace = "com.android.swingmusic"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.android.swingmusic"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            storeFile = file(
                System.getenv("KEYSTORE_FILE")
                    ?: keystoreProperties.getProperty("storeFile")
                    ?: "release-key.keystore"
            )
            storePassword = System.getenv("KEYSTORE_PASSWORD")
                ?: keystoreProperties.getProperty("storePassword")
            keyAlias = System.getenv("KEY_ALIAS")
                ?: keystoreProperties.getProperty("keyAlias")
            keyPassword = System.getenv("KEY_PASSWORD")
                ?: keystoreProperties.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "[Debug]")
        }
        release {
            isMinifyEnabled = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

dependencies {
    // Local Modules
    implementation(project(":auth"))
    implementation(project(":core"))
    implementation(project(":network"))
    implementation(project(":uicomponent"))
    implementation(project(":downloads"))
    // Feature Modules
    implementation(project(":feature:home"))
    implementation(project(":feature:profile"))
    implementation(project(":feature:folder"))
    implementation(project(":feature:player"))
    implementation(project(":feature:artist"))
    implementation(project(":feature:album"))
    implementation(project(":feature:search"))
    // Common Feature
    implementation(project(":feature:common"))
    implementation(project(":feature:playlist"))
    implementation(project(":feature:library"))

    // Core
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.gson)

    // Hilt DI
    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)

    // Hilt Navigation-Compose
    implementation(libs.androidx.hilt.navigation.compose)

    // Room
    implementation(libs.androidx.room.runtime)
    annotationProcessor(libs.androidx.room.compiler)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Retrofit
    implementation(libs.retrofit)

    // Timber
    implementation(libs.timber)

    // WorkManger
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)

    // Navigation
    implementation(libs.compose.destinations.animations.core)
    ksp(libs.compose.destinations.ksp)

    // Media3-Player
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)

    // Coil Image Loader
    implementation(libs.coil.compose)

    // Coroutines
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
}

kotlin {
    sourceSets {
        debug {
            kotlin.srcDir("build/generated/ksp/debug/kotlin")
        }
        release {
            kotlin.srcDir("build/generated/ksp/release/kotlin")
        }
    }
}

ksp {
    arg("compose-destinations.mode", "destinations")
    arg("compose-destinations.moduleName", "app")
}

tasks.register("printVersionName") {
    doLast {
        println(android.defaultConfig.versionName)
    }
}

tasks.register("printVersionCode") {
    doLast {
        println(android.defaultConfig.versionCode)
    }
}
