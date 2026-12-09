/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

@file:Suppress("AvoidDuplicateDependencies")

import java.io.FileInputStream
import java.util.Properties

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

val keystorePropertiesFile = rootProject.file("keystore.properties").takeIf { it.exists() }
    ?: project.file("keystore.properties").takeIf { it.exists() }

val keystoreProperties = Properties().apply {
    keystorePropertiesFile?.let { file ->
        FileInputStream(file).use { load(it) }
    }
}

fun getSigningProperty(propKey: String, vararg envKeys: String): String? {
    val propValue = keystoreProperties.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: (project.findProperty(propKey) as? String)?.takeIf { it.isNotBlank() }

    return propValue ?: envKeys.firstNotNullOfOrNull { envKey ->
        System.getenv(envKey)?.takeIf { it.isNotBlank() }
    }
}

val storeFilePath = getSigningProperty(
    "storeFile",
    "KEYSTORE_FILE",
    "RELEASE_KEYSTORE_FILE",
    "STORE_FILE"
)
val storePassword = getSigningProperty(
    "storePassword",
    "KEYSTORE_PASSWORD",
    "RELEASE_KEYSTORE_PASSWORD",
    "STORE_PASSWORD"
)
val keyAlias = getSigningProperty(
    "keyAlias",
    "KEY_ALIAS",
    "RELEASE_KEY_ALIAS",
    "KEYSTORE_ALIAS"
)
val keyPassword = getSigningProperty(
    "keyPassword",
    "KEY_PASSWORD",
    "RELEASE_KEY_PASSWORD"
) ?: storePassword

val resolvedStoreFile = storeFilePath?.let { path ->
    val f = file(path)
    when {
        f.isAbsolute -> f
        f.exists() -> f
        else -> rootProject.file(path)
    }
}

val isReleaseSigningConfigured = resolvedStoreFile != null &&
    resolvedStoreFile.exists() &&
    !storePassword.isNullOrBlank() &&
    !keyAlias.isNullOrBlank() &&
    !keyPassword.isNullOrBlank()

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
        versionCode = 17
        versionName = "0.8.5"

        testInstrumentationRunner = "dev.crazo7924.onlymusic.HiltTestRunner"
    }

    if (!storeFilePath.isNullOrBlank() && resolvedStoreFile?.exists() != true) {
        logger.warn("Keystore file not found at: ${resolvedStoreFile?.absolutePath ?: storeFilePath}")
    }

    signingConfigs {
        create("release") {
            if (isReleaseSigningConfigured) {
                storeFile = resolvedStoreFile
                this.storePassword = storePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
            }
        }
    }

    buildTypes {
        debug {
            versionNameSuffix = "-debug-${gitShortCommitId.get()}"
        }
        release {
            versionNameSuffix = "-release-${gitShortCommitId.get()}"
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (isReleaseSigningConfigured) {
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
    implementation(project(":core"))
    implementation(project(":data"))
    implementation(project(":features:player"))
    implementation(project(":features:search"))
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.exoplayer)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.room.ktx)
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
    androidTestImplementation(libs.androidx.junit.ktx)
    androidTestImplementation(libs.mockk.android)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    androidTestImplementation(libs.core.ktx)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    kspAndroidTest(libs.hilt.compiler)

    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
}
