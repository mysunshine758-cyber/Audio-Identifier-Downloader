import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.android.library)
}

@CacheableTask
abstract class SyncUpstreamKotlinTask @Inject constructor(
    private val fileSystemOperations: FileSystemOperations,
) : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val destination = outputDir.get().asFile
        fileSystemOperations.sync {
            from(sourceDir) {
                exclude(
                    "com/spotiflac/app/SpotiFLACApplication.kt",
                    "com/spotiflac/app/MainActivity.kt",
                    "com/spotiflac/app/ForegroundWorkLock.kt",
                    "com/spotiflac/app/VerificationNotificationIntent.kt",
                    "com/spotiflac/app/PlayerWidgetProvider.kt",
                    "com/spotiflac/app/DownloadQueueWidgetProvider.kt",
                )
            }
            into(destination)
        }
    }
}

val arm64Only = providers.gradleProperty("aid.arm64Only").map(String::toBoolean).getOrElse(true)
val flutterMode = providers.gradleProperty("aid.flutterMode").getOrElse("release")

android {
    namespace = "com.spotiflac.app"
    ndkVersion = "30.0.16248370"

    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")

        buildConfigField("String", "APPLICATION_ID", "\"com.aid.audioidentifier.v3\"")
        buildConfigField("String", "VERSION_NAME", "\"5.2.7\"")
        buildConfigField("int", "VERSION_CODE", "166")

        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=c++_static",
                    "-DCMAKE_POLICY_VERSION_MINIMUM=3.5",
                    "-DFETCHCONTENT_FULLY_DISCONNECTED=ON",
                    "-DFETCHCONTENT_SOURCE_DIR_FLAC=C:/Users/Admin/Downloads/Projects/AID-V3/third_party/cxx-deps/flac-src",
                    "-DFETCHCONTENT_SOURCE_DIR_OBOE=C:/Users/Admin/Downloads/Projects/AID-V3/third_party/cxx-deps/oboe-src",
                    "-DFETCHCONTENT_SOURCE_DIR_WAVPACK=C:/Users/Admin/Downloads/Projects/AID-V3/third_party/cxx-deps/wavpack-src",
                )
            }
        }

        ndk {
            abiFilters += if (arm64Only) {
                listOf("arm64-v8a")
            } else {
                listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    externalNativeBuild {
        cmake {
            path = file("../../third_party/SpotiFLAC/android/app/src/main/cpp/CMakeLists.txt")
            version = "4.1.2"
        }
    }

    sourceSets.getByName("main") {
        kotlin {
            directories.add("src/main/kotlin")
            directories.add("../../third_party/SpotiFLAC/android/app/src/rust/kotlin")
            directories.add("../../third_party/SpotiFLAC/rust_backend/target/bindings/kotlin")
        }
        jniLibs.directories.add("../../third_party/SpotiFLAC/rust_backend/target/android/jniLibs")
    }
}

val upstreamKotlinDir = layout.projectDirectory.dir("../../third_party/SpotiFLAC/android/app/src/main/kotlin")

androidComponents {
    onVariants { variant ->
        val taskName = "sync${variant.name.replaceFirstChar(Char::uppercaseChar)}SpotiflacUpstream"
        val syncTask = tasks.register<SyncUpstreamKotlinTask>(taskName) {
            sourceDir.set(upstreamKotlinDir)
        }
        variant.sources.kotlin?.addGeneratedSourceDirectory(syncTask, SyncUpstreamKotlinTask::outputDir)
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    if (flutterMode == "debug") {
        debugApi("com.spotiflac.embed:flutter_debug:1.0")
    } else {
        debugApi("com.spotiflac.embed:flutter_release:1.0")
    }
    releaseApi("com.spotiflac.embed:flutter_release:1.0")

    implementation("net.java.dev.jna:jna:5.19.1@aar")
    implementation(libs.kotlinx.coroutinesAndroid)
    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.runtimeKtx)
    implementation("androidx.fragment:fragment-ktx:1.8.6")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("androidx.activity:activity-ktx:1.13.0")
    compileOnly("com.antonkarpenko:ffmpeg-kit-audio:2.2.3")
}
