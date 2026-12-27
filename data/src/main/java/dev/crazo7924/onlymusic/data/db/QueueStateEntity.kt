/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "queue_state")
data class QueueStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val activeIndex: Int,
    val positionMs: Long,
) {
    companion object {
        const val SINGLETON_ID = 0
    }
}
