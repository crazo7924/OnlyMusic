/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.repository

import dev.crazo7924.onlymusic.core.repository.MediaRepository
import dev.crazo7924.onlymusic.core.repository.SearchRepository

interface MusicRepository :
    MediaRepository,
    SearchRepository,
    SearchHistoryRepository,
    RecentsRepository,
    QueueRepository
