// Wrapper around the ShadowHook submodule at libs/shadowhook/ShadowHook, plus the
// JNI bridge in luckyfuse.c that hooks libc's syscall to block guard-initiated exits.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.ra1nify.luckyfuse.ndk"
    compileSdk = 37
    ndkVersion = providers.gradleProperty("luckyfuse.ndkVersion").get()

    defaultConfig {
        minSdk = 26

        ndk {
            // Only arm64-v8a: every target device is arm64.
            abiFilters += "arm64-v8a"
        }

        externalNativeBuild {
            cmake {
                arguments("-DANDROID_STL=none")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    externalNativeBuild {
        cmake {
            path = file("CMakeLists.txt")
            version = "4.1.2"
        }
    }

    sourceSets {
        getByName("main") {
            manifest.srcFile("ShadowHook/shadowhook/src/main/AndroidManifest.xml")
            java.directories.add("ShadowHook/shadowhook/src/main/java")
        }
    }
}
