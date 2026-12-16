plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Tor and lyrebird (obfs4, meek, snowflake) binaries are published as archives with one folder per
// CPU type. They are unpacked into a build folder before every build and packaged as native libraries
// (the same method Briar uses).
val torBinaries by configurations.creating
val torJniLibsDir = layout.buildDirectory.dir("generated/tor-jniLibs")

val unpackTorBinaries by tasks.registering(Sync::class) {
    from({ torBinaries.files.map { zipTree(it) } })
    into(torJniLibsDir)
}

tasks.named("preBuild") { dependsOn(unpackTorBinaries) }

android {
    // Neutral identifier: it must not reveal the purpose of the app.
    namespace = "org.pocketpad.app"
    // SQLCipher 4.18.0 needs compileSdk 37. AGP 8.13.2 recommends at most 36, so the warning is
    // silenced in gradle.properties. Only compileSdk changes: minSdk and targetSdk stay the same.
    compileSdk = 37

    defaultConfig {
        applicationId = "org.pocketpad.app"
        minSdk = 26
        targetSdk = 35

        // Only real phones. Tor and lyrebird add several MB per CPU type; x86 emulators are left out.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            // Shrinking and obfuscation; signing is configured in Step 8.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // Tor runs as a separate process, so its binaries must exist as real files on disk.
            useLegacyPackaging = true
            // Do not strip the Go-built lyrebird binary (stripping can break it).
            keepDebugSymbols += "**/*.so"
        }
    }

    sourceSets {
        getByName("main") {
            jniLibs.srcDir(torJniLibsDir)
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)

    // Encrypted local database (Room on top of SQLCipher) and Ed25519 signatures (Tink).
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.sqlcipher.android)
    implementation(libs.tink.android)

    // QR codes: ZXing makes and reads them; CameraX only supplies camera frames (no ML Kit, no Play Services).
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    // Tor client wrapper (Briar), its wake lock helper, and the Tor and lyrebird binaries.
    implementation(libs.onionwrapper.android)
    implementation(libs.dont.kill.me.lib)
    add("torBinaries", "org.briarproject:tor-android:${libs.versions.tor.get()}")
    add("torBinaries", "org.briarproject:lyrebird-android:${libs.versions.lyrebird.get()}")

    testImplementation(libs.junit)
}
