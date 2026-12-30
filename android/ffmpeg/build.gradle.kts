plugins {
    alias(libs.plugins.android.library)
}

// Media3's FFmpeg audio renderer, which Google doesn't publish as a library, with an FFmpeg
// that decodes only DTS and TrueHD. See README.md here; scripts/build-ffmpeg.sh builds jniLibs.
android {
    namespace = "androidx.media3.decoder.ffmpeg"
    compileSdk = 36

    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        // Media3's own code uses Media3's unstable API throughout.
        disable += "UnsafeOptInUsageError"
    }
}

dependencies {
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.decoder)
    implementation(libs.androidx.annotation)
    compileOnly(libs.checker.qual)
    compileOnly(libs.kotlin.annotations.jvm)
}
