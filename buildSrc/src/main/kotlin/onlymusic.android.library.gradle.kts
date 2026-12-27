/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

plugins {
    id("com.android.library")
}

android {
    compileSdk {
        version = release(versionInt("compileSdk")) {
            minorApiLevel = versionInt("compileSdkMinor")
        }
    }

    defaultConfig {
        minSdk = versionInt("minSdk")
        testInstrumentationRunner = AndroidDefaults.LIBRARY_TEST_RUNNER
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile(AndroidDefaults.DEFAULT_PROGUARD_FILE),
                AndroidDefaults.MODULE_PROGUARD_FILE
            )
        }
    }

    compileOptions {
        sourceCompatibility = AndroidDefaults.javaVersion
        targetCompatibility = AndroidDefaults.javaVersion
    }
}
