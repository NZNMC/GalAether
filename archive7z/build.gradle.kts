// ============================================================
// archive7z module: 7-Zip 26.06 (built from source with the NDK) + JNI wrapper
// ============================================================
//
// Why this module exists (1.7.2):
//   - The user needs a dedicated "Extract" button that handles zip / 7z /
//     RAR4 / RAR5 / split archives (.7z.001, .part1.rar, .zip.001) and
//     password-protected archives.
//   - commons-compress + junrar cannot do RAR5, and libarchive cannot
//     decrypt encrypted RAR / 7z. 7-Zip handles all of them.
//
// Source: GitHub release ip7z/7zip 26.06 (official mirror linked from 7-zip.org).
//   gh.tar.xz SHA-256 A4E374C8F864F51DF48C2CFD0E1413EC3B2EA030DEAE852D6A655402EBB61AC4
//   The source tree under src/main/cpp/7zip mirrors upstream layout so a
//   future upgrade is a straight directory swap.
//
// Licences: LGPL-2.1+ (most files), LGPL + unRAR restriction (Rar* codecs:
//   may not be used to create a RAR compressor), BSD-3 (Lzfse, ZstdDec),
//   BSD-2 (Xxh64), public domain (some). All compatible with the app's GPL-2.0.
//   The source MUST stay committed so the LGPL source-availability duty is met.
//   See src/main/cpp/7zip/DOC/License.txt.
//
// Conventions copied from engine/build.gradle:
//   - Only com.android.library. Do NOT add kotlin.android: AGP 9 compiles
//     Kotlin itself and errors out if the plugin is declared again.
//   - compileSdk 37 to match app (mixed values break checkAarMetadata).
//   - Same NDK, minSdk, CMake version, arm64-v8a only, Java 17.

plugins {
    id("com.android.library")
}

android {
    namespace = "com.galstruo.archive7z"
    compileSdk = 37
    ndkVersion = "28.0.13004108"

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")

        externalNativeBuild {
            cmake {
                // 7-Zip's C++ code relies on exceptions and RTTI.
                // NDK clang enables both by default, but we state them
                // explicitly so a toolchain default change can't break us.
                cppFlags += listOf("-std=c++17", "-fexceptions", "-frtti")
                arguments += listOf(
                    // Static libc++: the .so is self-contained and cannot
                    // collide with any libc++_shared.so shipped by :engine.
                    "-DANDROID_STL=c++_static",
                    // Android 15+ 16 KB page devices. NDK r28 already
                    // defaults to this; stated explicitly for safety.
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                )
                abiFilters += "arm64-v8a"
            }
        }
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            // Same as engine: android.util.Log must not throw in JVM tests.
            isReturnDefaultValues = true
        }
    }

    packaging {
        jniLibs {
            // Same as engine: keep .so uncompressed in the APK so it can be
            // mmapped directly. Must match app/engine or packaging warns.
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation(libs.kotlin.stdlib)
    testImplementation(libs.junit)
}