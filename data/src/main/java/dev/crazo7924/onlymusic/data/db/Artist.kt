/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    indices = [
        Index(value = ["name"], unique = true),
        Index(value = ["browseId"], unique = true),
    ]
)
data class Artist(
    @PrimaryKey val artistId: UUID = UUID.randomUUID(),
    val name: String,
    val browseId: String? = null,
)
