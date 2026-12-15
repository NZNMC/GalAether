// ============================================================
// winlator module: Winlator (brunodev85/winlator-app) as an embedded library
// ============================================================
//
// Why this module exists (1.7.4):
//   - PC (Windows) galgames must be one-tap playable inside GalAether,
//     with no external app. Winlator (Wine + Box64 + X server) is merged
//     in as a library instead of being installed separately.
//
// Source: github.com/brunodev85/winlator-app
//   commit ecd5ab2980de79eb955621cef26a3b4672013875
//   java/ res/ cpp/ jniLibs/ copied verbatim from app/src/main.
//   Large assets (rootfs, box64, dxvk, zink ... .tzst) are NOT bundled:
//   they ship as a separately downloaded runtime pack to keep the APK small.
//
// Licence: upstream Winlator is LGPL-2.1; GalAether distributes this module under GPL-2.0 (LGPL-2.1 §3). See NOTICE.md / THIRD_PARTY_LICENSES.md.
//   Compatible with the app's GPL-2.0. Source MUST stay committed, and
//   every change we make to Winlator files must be listed in the notice.
//
// Conventions copied from archive7z/build.gradle.kts:
//   - Only com.android.library. Do NOT add kotlin.android (AGP 9 errors).
//   - compileSdk 37 to match app; NDK 28 (upstream used 24); arm64-v8a only.
//   - Upstream targetSdk 28 matches app (W^X: Box64 must exec from app dirs).

plugins {
    id("com.android.library")
}

android {
    namespace = "com.winlator"
    compileSdk = 37
    ndkVersion = "28.0.13004108"

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")

        externalNativeBuild {
            cmake {
                arguments += listOf(
                    // Upstream ships a prebuilt libc++_shared.so in jniLibs and
                    // the app has none, so there is no duplicate-file clash.
                    "-DANDROID_STL=c++_shared",
                    // Android 15+ 16 KB page devices.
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
            isReturnDefaultValues = true
        }
    }

    packaging {
        jniLibs {
            // libpulseaudio.so is exec()'d as a program, so it needs a real
            // file in nativeLibraryDir. Final behaviour is decided by the app
            // module's packaging block (see step 5 of the PC-support plan).
            useLegacyPackaging = true
        }
    }
}

dependencies {
    // Same set as upstream app/build.gradle (versions aligned where the app
    // already uses a newer one; Gradle picks the highest anyway).
    implementation(libs.appcompat)
    implementation("androidx.preference:preference:1.2.1")
    implementation("com.google.android.material:material:1.4.0")
    implementation("androidx.lifecycle:lifecycle-process:2.5.1")
    implementation("com.github.luben:zstd-jni:1.5.2-3@aar")
    implementation(libs.xz)
    implementation("org.apache.commons:commons-compress:1.28.0")
    testImplementation(libs.junit)
}
