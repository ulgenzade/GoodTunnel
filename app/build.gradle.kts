import java.io.File
import java.util.Properties
import org.gradle.api.GradleException

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val enableNativeBuild: Boolean = providers.gradleProperty("goodtunnel.nativeBuild")
    .map { it.toBoolean() }
    .getOrElse(false) || run {
    val sdkPath = System.getenv("ANDROID_HOME")
        ?: System.getenv("ANDROID_SDK_ROOT")
        ?: "${System.getProperty("user.home")}/AppData/Local/Android/Sdk"
    val ndkDir = File(sdkPath, "ndk")
    val cmakeDir = File(sdkPath, "cmake")
    ndkDir.isDirectory && (ndkDir.listFiles()?.isNotEmpty() == true) &&
        cmakeDir.isDirectory && (cmakeDir.listFiles()?.isNotEmpty() == true)
}

android {
    namespace = "com.goodtunnel.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.goodtunnel.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 12
        versionName = "2.2.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        if (enableNativeBuild) {
            externalNativeBuild {
                cmake {
                    cFlags("-O2")
                    arguments("-DANDROID_STL=none")
                }
            }
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }

    signingConfigs {
        val keystorePropsFile = rootProject.file("keystore.properties")
        val props = Properties()
        if (keystorePropsFile.exists()) {
            keystorePropsFile.inputStream().use { props.load(it) }
        }

        val storePath = props.getProperty("storeFile")?.trim()?.takeIf { it.isNotEmpty() }
            ?: System.getenv("GOODTUNNEL_KEYSTORE_PATH")?.trim()?.takeIf { it.isNotEmpty() }
        val storePass = props.getProperty("storePassword")?.takeIf { it.isNotEmpty() }
            ?: System.getenv("GOODTUNNEL_STORE_PASSWORD")?.takeIf { it.isNotEmpty() }
        val aliasName = props.getProperty("keyAlias")?.trim()?.takeIf { it.isNotEmpty() }
            ?: System.getenv("GOODTUNNEL_KEY_ALIAS")?.trim()?.takeIf { it.isNotEmpty() }
        val keyPass = props.getProperty("keyPassword")?.takeIf { it.isNotEmpty() }
            ?: System.getenv("GOODTUNNEL_KEY_PASSWORD")?.takeIf { it.isNotEmpty() }

        if (storePath != null && storePass != null && aliasName != null && keyPass != null) {
            val keystoreFile = rootProject.file(storePath).takeIf { it.exists() } ?: file(storePath)
            if (keystoreFile.exists() && keystoreFile.isFile) {
                create("release") {
                    storeFile = keystoreFile
                    storePassword = storePass
                    keyAlias = aliasName
                    keyPassword = keyPass
                }
            }
        }
    }

    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfigs.findByName("release")?.let { signingConfig = it }
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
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

    if (enableNativeBuild) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}

gradle.taskGraph.whenReady {
    val hasReleasePackagingTask = allTasks.any {
        it.name.contains("Release") &&
            (it.name.startsWith("assemble") || it.name.startsWith("package") || it.name.startsWith("bundle"))
    }
    if (hasReleasePackagingTask && android.signingConfigs.findByName("release") == null) {
        throw GradleException(
            "Release imzalama yapılandırması (keystore.properties) eksik! Test/debug imzası ile release paketlenemez."
        )
    }
}
