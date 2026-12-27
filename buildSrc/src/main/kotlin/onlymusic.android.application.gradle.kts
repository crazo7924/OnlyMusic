/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

plugins {
    id("com.android.application")
}

android {
    compileSdk {
        version = release(versionInt("compileSdk")) {
            minorApiLevel = versionInt("compileSdkMinor")
        }
    }

    defaultConfig {
        minSdk = versionInt("minSdk")
    }

    compileOptions {
        sourceCompatibility = AndroidDefaults.javaVersion
        targetCompatibility = AndroidDefaults.javaVersion
    }
}
