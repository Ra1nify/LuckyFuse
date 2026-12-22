// Thin Android library wrapper around the DexKit submodule at libs/dexkit/DexKit.
// Reuses the upstream source directories and native build script.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "org.luckypray.dexkit"
    compileSdk = 37
    ndkVersion = providers.gradleProperty("luckyfuse.ndkVersion").get()

    defaultConfig {
        minSdk = 29

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            // Build arm64-v8a only; all target devices are arm64.
            abiFilters += "arm64-v8a"
        }

        externalNativeBuild {
            cmake {
                version = "4.1.2"
                // Use the NDK default STL.
                arguments("-DDEXKIT_ENABLE_INTERNAL_METRICS=OFF")
                arguments("-DDEXKIT_ENABLE_INTERNAL_METRICS_API=OFF")
                arguments("-DCMAKE_BUILD_TYPE=Release")
                cppFlags += listOf("-std=c++20", "-Os", "-ffunction-sections", "-fdata-sections", "-fvisibility=hidden", "-fvisibility-inlines-hidden", "-Wno-unused-value", "-Wno-unused-variable")
                cFlags += listOf("-std=c18", "-Os", "-ffunction-sections", "-fdata-sections", "-fvisibility=hidden")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        getByName("main") {
            manifest.srcFile("DexKit/dexkit-android/src/main/AndroidManifest.xml")
            java.directories.add("DexKit/dexkit/src/main/java")
            // AGP 9 requires the Kotlin source directory to be declared explicitly.
            kotlin.directories.add("DexKit/dexkit/src/main/java")
        }
    }

    externalNativeBuild {
        cmake {
            // Wrapper CMakeLists that bypasses prefab.
            path = file("CMakeLists.txt")
        }
    }
}

dependencies {
    implementation(libs.flatbuffers.java)
}
