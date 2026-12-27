/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

@file:Suppress("AvoidDuplicateDependencies")

import com.android.build.api.dsl.ApkSigningConfig

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.dagger.hilt.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.devtools.ksp)
    alias(libs.plugins.detekt)
}

val gitShortCommitId = providers.exec {
    commandLine("git", "-C", rootProject.projectDir.absolutePath, "rev-parse", "--short", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { output ->
    output.trim().ifBlank { "unknown" }
}

val debugSigning = resolveSigningConfig("debug")
val releaseSigning = resolveSigningConfig("release")

fun ApkSigningConfig.applySigning(values: SigningConfig) {
    storeFile = values.storeFile
    storePassword = values.storePassword
    keyAlias = values.keyAlias
    keyPassword = values.keyPassword
}

android {
    namespace = "dev.crazo7924.onlymusic"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "dev.crazo7924.onlymusic"
        minSdk = 26
        versionCode = 20
        versionName = "0.9.0"

        testInstrumentationRunner = "dev.crazo7924.onlymusic.HiltTestRunner"
    }

    signingConfigs {
        if (debugSigning.isConfigured) {
            getByName("debug") {
                applySigning(debugSigning)
            }
        }
        create("release") {
            applySigning(releaseSigning)
        }
    }

    buildTypes {
        debug {
            versionNameSuffix = "-debug-${gitShortCommitId.get()}"
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "OnlyMusic (Debug)")
            if (debugSigning.isConfigured) {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
        release {
            versionNameSuffix = "-release-${gitShortCommitId.get()}"
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (releaseSigning.isConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        resValues = true
    }

    packaging {
        resources {
            // workaround for error "6 files found with path 'META-INF/LICENSE*.md'"
            pickFirsts.add("META-INF/LICENSE.md")
            pickFirsts.add("META-INF/LICENSE-notice.md")
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    sourceSets {
        ksp {
            arg("room.schemaLocation", "$projectDir/schemas")
        }
    }
}

dependencies {
    constraints {
        // Workaround for Hilt potentially lagging behind latest Kotlin:
        // https://github.com/google/dagger/issues/5415
        ksp(libs.kotlin.metadataJvm)
    }

    implementation(project(":core"))
    implementation(project(":data"))
    implementation(project(":features:player"))
    implementation(project(":features:search"))
    implementation(libs.androidx.activity)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.exoplayer)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)

    debugImplementation(libs.androidx.compose.ui.test.manifest)

    androidTestImplementation(libs.androidx.core.testing)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.mockk.android)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    androidTestImplementation(libs.core)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    kspAndroidTest(libs.hilt.compiler)

    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
}
