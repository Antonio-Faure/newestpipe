/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

plugins {
    id("com.android.library")
    alias(libs.plugins.jetbrains.kotlinx.serialization)
}

kotlin {
    jvmToolchain(21)
}

android {
    namespace = "org.schabi.newpipe.ytdlp"

    compileSdk {
        version = release(NEWPIPE_VERSION_SDK_COMPILE_MAJOR) {
            minorApiLevel = NEWPIPE_VERSION_SDK_COMPILE_MINOR
        }
    }

    defaultConfig {
        minSdk {
            version = release(NEWPIPE_VERSION_SDK_MIN)
        }
    }

    compileOptions {
        encoding = "utf-8"
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.preference)
    implementation(libs.youtubedl.android.ffmpeg)
    implementation(libs.youtubedl.android.library)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.squareup.okhttp)

    testImplementation(libs.junit)
}
