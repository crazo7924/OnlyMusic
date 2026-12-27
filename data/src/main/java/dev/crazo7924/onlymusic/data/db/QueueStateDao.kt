/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface QueueStateDao {
    @Query("SELECT * FROM queue_state WHERE id = 0 LIMIT 1")
    suspend fun getQueueState(): QueueStateEntity?

    @Upsert
    suspend fun upsertQueueState(state: QueueStateEntity)

    @Query("DELETE FROM queue_state")
    suspend fun clearQueueState()
}
