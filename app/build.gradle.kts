@file:Suppress(names = ["UnstableApiUsage", "SpellCheckingInspection"])

import java.util.Properties

plugins {
    alias(libs.plugins.musicrecognizer.android.application)
    alias(libs.plugins.musicrecognizer.android.application.compose)
    alias(libs.plugins.musicrecognizer.hilt)
    alias(libs.plugins.aboutLibraries)
}

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localPropertiesFile.inputStream().use { stream ->
        localProperties.load(stream)
    }
}

android {
    namespace = "com.mrsep.musicrecognizer"
    ndkVersion = libs.versions.ndk.get()

    defaultConfig {
        applicationId = "com.aid.audioidentifier"
        versionCode = 52
        versionName = "1.21.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val devOptionsEnabled = localProperties.getProperty("dev.options", "false")
        buildConfigField("boolean", "DEV_OPTIONS", devOptionsEnabled)
    }

    val arm64Only = providers.gradleProperty("aid.arm64Only").map(String::toBoolean).getOrElse(true)
    val optimizeDebug = providers.gradleProperty("aid.optimizeDebug").map(String::toBoolean).getOrElse(true)

    defaultConfig {
        ndk {
            abiFilters += if (arm64Only) {
                listOf("arm64-v8a")
            } else {
                listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".v3.debug"
            versionNameSuffix = "-v3-debug"
            resValue("string", "app_name", "AID V3")
            if (optimizeDebug) {
                isMinifyEnabled = true
                isShrinkResources = true
                proguardFiles(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    "proguard-rules.pro"
                )
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    buildFeatures {
        buildConfig = true
        resValues = true
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = false
            pickFirsts += "**/libc++_shared.so"
            excludes += if (arm64Only) {
                listOf(
                    "**/armeabi/**",
                    "**/armeabi-v7a/**",
                    "**/x86/**",
                    "**/x86_64/**",
                    "**/mips/**",
                    "**/mips64/**",
                )
            } else {
                listOf(
                    "**/mips/**",
                    "**/mips64/**",
                )
            }
        }
        resources {
            excludes += listOf(
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/**/LICENSE.txt",
                "META-INF/*.version",
                "META-INF/INDEX.LIST",
                "META-INF/DEPENDENCIES",
                "google/protobuf/*.proto",
                "src/google/protobuf/*.proto",
            )
            if (optimizeDebug) {
                excludes += "DebugProbesKt.bin"
            }
        }
    }
    androidResources {
        generateLocaleConfig = true
        // Excluded unfinished translations: "az", "br", "ca", "el", "fa", "gu", "ml", "ro", "sq", "sv", "vi"
        localeFilters += listOf("en", "ar", "cs", "de", "es", "et", "fr", "gl", "hu", "in", "it", "iw", "ja", "nl", "pl", "pt", "pt-rBR", "ru", "sk", "tr", "uk", "zh-rCN")
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// ./gradlew app:exportLibraryDefinitions
aboutLibraries {
    license.additionalLicenses = setOf("GPL-3.0-or-later")
    collect.gitHubApiToken = localProperties.getProperty("github.token")
    export.apply {
        prettyPrint = true
        excludeFields = setOf("funding", "scm")
        outputPath = layout.projectDirectory.file("src/main/res/raw/aboutlibraries.json")
    }
}

hilt {
    enableAggregatingTask = true
}

// Prevent AGP's incremental ZFile updater from leaving multi-megabyte zeroed
// gaps inside rebuilt APKs whenever DEX/native libs shrink or reorder.
tasks.configureEach {
    if (name.startsWith("package") && (name.endsWith("Debug") || name.endsWith("Release"))) {
        doFirst {
            outputs.files.files.forEach { outputDirOrFile ->
                if (outputDirOrFile.isDirectory) {
                    outputDirOrFile.walkTopDown()
                        .filter { it.isFile && it.extension == "apk" }
                        .forEach { it.delete() }
                } else if (outputDirOrFile.isFile && outputDirOrFile.extension == "apk") {
                    outputDirOrFile.delete()
                }
            }
        }
    }
}

dependencies {
    implementation(project(":integration:spotiflac-host"))
    implementation("androidx.fragment:fragment-ktx:1.8.6")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    implementation(projects.core.domain)
    implementation(projects.core.recognition)
    implementation(projects.core.metadata)
    implementation(projects.core.audio)
    implementation(projects.core.ui)
    implementation(projects.core.strings)
    implementation(projects.core.common)
    implementation(projects.feature.library)
    implementation(projects.feature.track)
    implementation(projects.feature.recognition)
    implementation(projects.feature.preferences)
    implementation(projects.feature.backup)
    implementation(projects.feature.developerMode)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.kotlinx.serializationCore)

    implementation(libs.androidx.core)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtimeKtx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.androidx.windowManager)
    implementation(libs.androidx.compose.material3.windowSizeClass)

    implementation(libs.kotlinx.coroutinesAndroid)
    implementation(libs.kotlinx.collectionImmutable)

    implementation(libs.coil.compose)

    implementation(libs.androidx.workKtx)
    implementation(libs.hilt.ext.work)
    ksp(libs.hilt.ext.compiler)

    implementation(libs.acra.core)
    implementation(libs.acra.mail)
    implementation(libs.acra.dialog)
    compileOnly(libs.auto.service.annotations)
    ksp(libs.auto.service.ksp)

    testImplementation(libs.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}
