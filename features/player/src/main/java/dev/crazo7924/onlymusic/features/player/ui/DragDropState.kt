/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.features.player.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private const val SCROLL_THRESHOLD_PX = 150f
private const val MAX_SCROLL_SPEED_PX = 25f
private const val AUTO_SCROLL_DELAY_MS = 16L

class DragDropState(
    val lazyListState: LazyListState,
    private val coroutineScope: CoroutineScope,
    private val onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    private val canMove: (fromIndex: Int, toIndex: Int) -> Boolean,
) {
    var draggingItemIndex by mutableStateOf<Int?>(null)
        private set

    var draggingItemOffset by mutableFloatStateOf(0f)
        private set

    private var overscrollJob: Job? = null

    fun onDragStart(index: Int) {
        draggingItemIndex = index
        draggingItemOffset = 0f
    }

    fun onDrag(dragAmount: Float) {
        val currentIndex = draggingItemIndex ?: return
        draggingItemOffset += dragAmount

        checkAndSwap(currentIndex)
        checkAutoScroll()
    }

    private fun findTargetItem(
        currentIndex: Int,
        currentItemMiddle: Float,
    ): LazyListItemInfo? {
        val visibleItems = lazyListState.layoutInfo.visibleItemsInfo
        return if (draggingItemOffset > 0) {
            visibleItems
                .filter {
                    (it.index > currentIndex) &&
                        (currentItemMiddle > (it.offset + (it.size / 2f))) &&
                        canMove(currentIndex, it.index)
                }
                .maxByOrNull { it.index }
        } else {
            visibleItems
                .filter {
                    (it.index < currentIndex) &&
                        (currentItemMiddle < (it.offset + (it.size / 2f))) &&
                        canMove(currentIndex, it.index)
                }
                .minByOrNull { it.index }
        }
    }

    private fun checkAndSwap(currentIndex: Int) {
        val currentItemInfo = lazyListState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == currentIndex } ?: return

        val currentItemMiddle = currentItemInfo.offset + (currentItemInfo.size / 2f) + draggingItemOffset
        val targetItem = findTargetItem(currentIndex, currentItemMiddle) ?: return

        onMove(currentIndex, targetItem.index)
        draggingItemOffset += (currentItemInfo.offset - targetItem.offset)
        draggingItemIndex = targetItem.index
    }

    private fun calculateOverscroll(): Float {
        val currentIndex = draggingItemIndex ?: return 0f
        val layoutInfo = lazyListState.layoutInfo
        val currentItemInfo = layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == currentIndex }

        val topOverscroll = currentItemInfo?.let {
            (layoutInfo.viewportStartOffset + SCROLL_THRESHOLD_PX) - (it.offset + draggingItemOffset)
        } ?: 0f
        val bottomOverscroll = currentItemInfo?.let {
            (it.offset + draggingItemOffset + it.size) - (layoutInfo.viewportEndOffset - SCROLL_THRESHOLD_PX)
        } ?: 0f

        return when {
            topOverscroll > 0f -> -(topOverscroll.coerceAtMost(MAX_SCROLL_SPEED_PX))
            bottomOverscroll > 0f -> bottomOverscroll.coerceAtMost(MAX_SCROLL_SPEED_PX)
            else -> 0f
        }
    }

    private fun checkAutoScroll() {
        val overscroll = calculateOverscroll()
        if (overscroll != 0f) {
            if (overscrollJob?.isActive != true) {
                overscrollJob = coroutineScope.launch {
                    var keepScrolling = true
                    while (isActive && draggingItemIndex != null && keepScrolling) {
                        val delta = calculateOverscroll()
                        if (delta != 0f) {
                            val consumed = lazyListState.scrollBy(delta)
                            if (consumed != 0f) {
                                draggingItemOffset += consumed
                                draggingItemIndex?.let { checkAndSwap(it) }
                            } else {
                                keepScrolling = false
                            }
                        } else {
                            keepScrolling = false
                        }
                        if (keepScrolling) {
                            delay(AUTO_SCROLL_DELAY_MS.milliseconds)
                        }
                    }
                }
            }
        } else {
            overscrollJob?.cancel()
            overscrollJob = null
        }
    }

    fun onDragEnd() {
        overscrollJob?.cancel()
        overscrollJob = null
        draggingItemIndex = null
        draggingItemOffset = 0f
    }

    fun onDragCancel() {
        overscrollJob?.cancel()
        overscrollJob = null
        draggingItemIndex = null
        draggingItemOffset = 0f
    }
}

@Composable
fun rememberDragDropState(
    lazyListState: LazyListState,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    canMove: (fromIndex: Int, toIndex: Int) -> Boolean = { _, _ -> true },
): DragDropState {
    val coroutineScope = rememberCoroutineScope()
    return remember(lazyListState, coroutineScope, onMove, canMove) {
        DragDropState(lazyListState, coroutineScope, onMove, canMove)
    }
}
