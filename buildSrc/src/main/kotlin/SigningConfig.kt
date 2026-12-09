/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

import org.gradle.api.Project
import java.io.File
import java.io.FileInputStream
import java.util.Properties

data class SigningConfig(
    val storeFile: File?,
    val storePassword: String?,
    val keyAlias: String?,
    val keyPassword: String?,
    val isConfigured: Boolean,
)

private fun Project.loadKeystoreProperties(): Properties {
    val keystorePropertiesFile = rootProject.file("keystore.properties").takeIf { it.exists() }
        ?: project.file("keystore.properties").takeIf { it.exists() }

    return Properties().apply {
        keystorePropertiesFile?.let { file ->
            FileInputStream(file).use { load(it) }
        }
    }
}

fun Project.determineBuildVariant(): String {
    val requestedTasks = gradle.startParameter.taskNames
    return when {
        requestedTasks.any { it.contains("release", ignoreCase = true) } -> "release"
        requestedTasks.any { it.contains("debug", ignoreCase = true) } -> "debug"
        else -> "release"
    }
}

fun Project.getSigningProperty(
    propKey: String,
    vararg envKeys: String,
    variant: String = determineBuildVariant(),
    keystoreProperties: Properties = loadKeystoreProperties(),
): String? {
    val normalizedVariant = variant.trim().lowercase()
    val capitalizedPropKey = propKey.replaceFirstChar { it.uppercase() }
    val variantUpper = normalizedVariant.uppercase()

    val propCandidates = buildList {
        add("$normalizedVariant.$propKey")
        add("$normalizedVariant$capitalizedPropKey")
        if (normalizedVariant == "release") {
            add(propKey)
        }
    }

    val propValue = propCandidates.firstNotNullOfOrNull { key ->
        keystoreProperties.getProperty(key)?.takeIf { it.isNotBlank() }
            ?: (project.findProperty(key) as? String)?.takeIf { it.isNotBlank() }
    }

    val envCandidates = buildList {
        envKeys.forEach { envKey ->
            add("${variantUpper}_$envKey")
        }
        if (normalizedVariant == "release") {
            addAll(envKeys)
        }
    }.distinct()

    return propValue ?: envCandidates.firstNotNullOfOrNull { envKey ->
        System.getenv(envKey)?.takeIf { it.isNotBlank() }
    }
}

fun Project.resolveSigningConfig(variant: String): SigningConfig {
    val keystoreProperties = loadKeystoreProperties()
    val storeFilePath = getSigningProperty(
        "storeFile",
        "KEYSTORE_FILE",
        "STORE_FILE",
        variant = variant,
        keystoreProperties = keystoreProperties,
    )
    val resolvedStorePassword = getSigningProperty(
        "storePassword",
        "KEYSTORE_PASSWORD",
        "STORE_PASSWORD",
        variant = variant,
        keystoreProperties = keystoreProperties,
    )
    val resolvedKeyAlias = getSigningProperty(
        "keyAlias",
        "KEY_ALIAS",
        "KEYSTORE_ALIAS",
        variant = variant,
        keystoreProperties = keystoreProperties,
    )
    val resolvedKeyPassword = getSigningProperty(
        "keyPassword",
        "KEY_PASSWORD",
        variant = variant,
        keystoreProperties = keystoreProperties,
    ) ?: resolvedStorePassword

    val resolvedStoreFile = storeFilePath?.let { path ->
        val f = file(path)
        when {
            f.isAbsolute -> f
            f.exists() -> f
            else -> rootProject.file(path)
        }
    }

    if (!storeFilePath.isNullOrBlank() && (resolvedStoreFile?.exists() != true)) {
        logger.warn("[$variant] Keystore file not found at: ${resolvedStoreFile?.absolutePath ?: storeFilePath}")
    }

    val isConfigured = resolvedStoreFile != null &&
        resolvedStoreFile.exists() &&
        !resolvedStorePassword.isNullOrBlank() &&
        !resolvedKeyAlias.isNullOrBlank() &&
        !resolvedKeyPassword.isNullOrBlank()

    return SigningConfig(
        storeFile = resolvedStoreFile,
        storePassword = resolvedStorePassword,
        keyAlias = resolvedKeyAlias,
        keyPassword = resolvedKeyPassword,
        isConfigured = isConfigured,
    )
}
