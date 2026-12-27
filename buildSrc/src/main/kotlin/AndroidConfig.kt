/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

internal val Project.libsCatalog: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun Project.versionInt(alias: String): Int =
    libsCatalog.findVersion(alias).get().requiredVersion.toInt()

internal object AndroidDefaults {
    val javaVersion: JavaVersion = JavaVersion.VERSION_11
    const val LIBRARY_TEST_RUNNER: String = "androidx.test.runner.AndroidJUnitRunner"
    const val DEFAULT_PROGUARD_FILE: String = "proguard-android-optimize.txt"
    const val MODULE_PROGUARD_FILE: String = "proguard-rules.pro"
}
