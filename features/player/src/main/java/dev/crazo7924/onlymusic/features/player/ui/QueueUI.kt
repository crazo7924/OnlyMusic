/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.features.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.ui.components.MediaListItemRow
import dev.crazo7924.onlymusic.features.player.R
import org.schabi.newpipe.extractor.InfoItem

private const val LOAD_MORE_THRESHOLD = 5
private const val ITEM_IMAGE_SIZE_PLAYING = 80
private const val ITEM_IMAGE_SIZE_DEFAULT = 64
private const val ITEM_MIN_HEIGHT = 64
private const val EDIT_MODE_BOTTOM_PADDING = 96
private const val NORMAL_MODE_BOTTOM_PADDING = 16
private const val BOTTOM_BAR_BOTTOM_PADDING = 24
private const val BOTTOM_BAR_HEIGHT = 56
private const val BOTTOM_BAR_HORIZONTAL_PADDING = 16
private const val BOTTOM_BAR_BUTTON_SPACING = 16
private const val BOTTOM_BAR_BUTTON_SIZE = 48
private const val BOTTOM_BAR_DIVIDER_HEIGHT = 24
private const val ACTION_BUTTON_SIZE = 48
private const val DRAG_HANDLE_PADDING = 12
private const val DRAGGED_Z_INDEX = 99f
private const val DEFAULT_Z_INDEX = 0f
private const val DRAGGED_SHADOW_ELEVATION_DP = 8
private const val DRAGGED_CORNER_RADIUS_DP = 12
private const val PILL_TONAL_ELEVATION = 6
private const val PILL_SHADOW_ELEVATION = 8
private const val TOP_APP_BAR_ICON_SIZE = 28
private const val TOP_APP_BAR_ICON_PADDING = 8

data class StagedQueueItem(
    val stableId: String,
    val mediaListItem: MediaListItem,
)

private fun canMoveItem(from: Int, to: Int, currentIndex: Int): Boolean {
    if (currentIndex < 0) return true
    val notCurrent = from != currentIndex && to != currentIndex
    val samePartition = (from < currentIndex && to < currentIndex) || (from > currentIndex && to > currentIndex)
    return notCurrent && samePartition
}

private fun List<MediaListItem>.toStagedQueueItems(): List<StagedQueueItem> {
    val counts = HashMap<String, Int>()
    return map { item ->
        val baseKey = "${item.id}_${item.mediaUri}"
        val occurrence = counts.getOrDefault(baseKey, 0)
        counts[baseKey] = occurrence + 1
        val stableId = if (occurrence == 0) baseKey else "${baseKey}_dup$occurrence"
        StagedQueueItem(stableId = stableId, mediaListItem = item)
    }
}

@Suppress("FunctionNaming", "LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueUI(
    items: List<MediaListItem>,
    currentIndex: Int,
    onItemClicked: (Int) -> Unit,
    onItemMoved: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    onItemRemoved: (Int) -> Unit = {},
    onClearQueue: () -> Unit = {},
    onQueueReordered: (List<MediaListItem>) -> Unit = { newQueue ->
        val current = items.toMutableList()
        for (targetIndex in newQueue.indices) {
            val targetItem = newQueue[targetIndex]
            val sourceIndex = current.indexOfFirst {
                it.id == targetItem.id && it.mediaUri == targetItem.mediaUri
            }
            if (sourceIndex != -1 && sourceIndex != targetIndex) {
                onItemMoved(sourceIndex, targetIndex)
                val item = current.removeAt(sourceIndex)
                current.add(targetIndex, item)
            }
        }
    },
    onLoadMore: () -> Unit = {},
) {
    val stableItems = remember(items) { items.toStagedQueueItems() }
    var isEditMode by remember { mutableStateOf(false) }
    var stagedQueue by remember { mutableStateOf(stableItems) }
    val displayItems = if (isEditMode) stagedQueue else stableItems

    LaunchedEffect(stableItems, isEditMode) {
        if (!isEditMode) {
            stagedQueue = stableItems
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(end = TOP_APP_BAR_ICON_PADDING.dp)
                                .size(TOP_APP_BAR_ICON_SIZE.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.queue_title),
                            style = MaterialTheme.typography.displaySmall
                        )
                    }
                },
                actions = {
                    if (items.isNotEmpty()) {
                        IconButton(onClick = onClearQueue) {
                            Icon(
                                imageVector = Icons.Rounded.ClearAll,
                                contentDescription = stringResource(R.string.clear_queue),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            )
        },
    ) { padding ->
        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.empty_queue),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .pointerInput(isEditMode) {
                        if (!isEditMode) {
                            detectTapGestures(onLongPress = { isEditMode = true })
                        }
                    }
            ) {
                QueueList(
                    modifier = Modifier.fillMaxSize(),
                    stagedItems = displayItems,
                    currentIndex = currentIndex,
                    isEditMode = isEditMode,
                    onEnterEditMode = {
                        stagedQueue = items.toStagedQueueItems()
                        isEditMode = true
                    },
                    onItemClicked = { index ->
                        if (!isEditMode) onItemClicked(index)
                    },
                    onItemMoved = { fromIndex, toIndex ->
                        val mutable = stagedQueue.toMutableList()
                        val moved = mutable.removeAt(fromIndex)
                        mutable.add(toIndex, moved)
                        stagedQueue = mutable
                    },
                    onItemRemoved = { index ->
                        if (isEditMode) {
                            val mutable = stagedQueue.toMutableList()
                            mutable.removeAt(index)
                            stagedQueue = mutable
                        } else {
                            onItemRemoved(index)
                        }
                    },
                    onLoadMore = onLoadMore
                )

                EditModeActionBar(
                    visible = isEditMode,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    onCancel = {
                        stagedQueue = items.toStagedQueueItems()
                        isEditMode = false
                    },
                    onConfirm = {
                        onQueueReordered(stagedQueue.map { it.mediaListItem })
                        isEditMode = false
                    }
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun EditModeActionBar(
    visible: Boolean,
    modifier: Modifier = Modifier,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = modifier.padding(bottom = BOTTOM_BAR_BOTTOM_PADDING.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = PILL_TONAL_ELEVATION.dp,
            shadowElevation = PILL_SHADOW_ELEVATION.dp,
            modifier = Modifier.height(BOTTOM_BAR_HEIGHT.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BOTTOM_BAR_BUTTON_SPACING.dp),
                modifier = Modifier.padding(horizontal = BOTTOM_BAR_HORIZONTAL_PADDING.dp)
            ) {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.size(BOTTOM_BAR_BUTTON_SIZE.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cancel_reorder),
                        tint = MaterialTheme.colorScheme.error
                    )
                }

                VerticalDivider(
                    modifier = Modifier
                        .height(BOTTOM_BAR_DIVIDER_HEIGHT.dp)
                        .width(1.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                IconButton(
                    onClick = onConfirm,
                    modifier = Modifier.size(BOTTOM_BAR_BUTTON_SIZE.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.confirm_reorder),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Suppress("LongMethod", "FunctionNaming")
@Composable
fun QueueList(
    modifier: Modifier = Modifier,
    stagedItems: List<StagedQueueItem>,
    currentIndex: Int,
    isEditMode: Boolean,
    onEnterEditMode: () -> Unit,
    onItemClicked: (Int) -> Unit,
    onItemMoved: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    onItemRemoved: (Int) -> Unit = {},
    onLoadMore: () -> Unit = {},
) {
    val listState = rememberLazyListState()

    val dragDropState = rememberDragDropState(
        lazyListState = listState,
        onMove = onItemMoved,
        canMove = { from, to -> canMoveItem(from, to, currentIndex) }
    )

    val shouldLoadMore = remember {
        derivedStateOf {
            val lastVisibleItemIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            val totalItemsCount = listState.layoutInfo.totalItemsCount
            totalItemsCount > 0 &&
                lastVisibleItemIndex != null &&
                lastVisibleItemIndex >= totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }

    LaunchedEffect(shouldLoadMore.value) {
        if (shouldLoadMore.value) {
            onLoadMore()
        }
    }

    val bottomPadding = if (isEditMode) EDIT_MODE_BOTTOM_PADDING.dp else NORMAL_MODE_BOTTOM_PADDING.dp

    LazyColumn(
        modifier = modifier.testTag("queue_list"),
        state = listState,
        userScrollEnabled = !isEditMode,
        contentPadding = PaddingValues(bottom = bottomPadding)
    ) {
        items(
            count = stagedItems.size,
            key = { index -> stagedItems[index].stableId }
        ) { index ->
            val isPlaying = index == currentIndex
            val isPlayed = index < currentIndex
            val isDragging = isEditMode && dragDropState.draggingItemIndex == index

            QueueItemRow(
                item = stagedItems[index],
                index = index,
                isPlaying = isPlaying,
                isPlayed = isPlayed,
                isEditMode = isEditMode,
                isDragging = isDragging,
                draggingItemOffsetProvider = { dragDropState.draggingItemOffset },
                onEnterEditMode = onEnterEditMode,
                onItemClicked = onItemClicked,
                onItemRemoved = onItemRemoved,
                onDragStart = { startIndex -> dragDropState.onDragStart(startIndex) },
                onDragEnd = { dragDropState.onDragEnd() },
                onDragCancel = { dragDropState.onDragCancel() },
                onDrag = { amount -> dragDropState.onDrag(amount) }
            )
        }
    }
}

@Suppress("LongParameterList", "FunctionNaming")
@Composable
private fun LazyItemScope.QueueItemRow(
    item: StagedQueueItem,
    index: Int,
    isPlaying: Boolean,
    isPlayed: Boolean,
    isEditMode: Boolean,
    isDragging: Boolean,
    draggingItemOffsetProvider: () -> Float,
    onEnterEditMode: () -> Unit,
    onItemClicked: (Int) -> Unit,
    onItemRemoved: (Int) -> Unit,
    onDragStart: (Int) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onDrag: (Float) -> Unit,
) {
    val currentIndex by rememberUpdatedState(index)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)
    val currentOnDrag by rememberUpdatedState(onDrag)

    MediaListItemRow(
        mediaListItem = item.mediaListItem,
        imageSize = if (isPlaying) ITEM_IMAGE_SIZE_PLAYING.dp else ITEM_IMAGE_SIZE_DEFAULT.dp,
        modifier = Modifier
            .zIndex(if (isDragging) DRAGGED_Z_INDEX else DEFAULT_Z_INDEX)
            .graphicsLayer {
                translationY = if (isDragging) draggingItemOffsetProvider() else 0f
            }
            .then(
                if (isDragging) {
                    Modifier
                        .shadow(
                            elevation = DRAGGED_SHADOW_ELEVATION_DP.dp,
                            shape = RoundedCornerShape(DRAGGED_CORNER_RADIUS_DP.dp),
                        )
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(DRAGGED_CORNER_RADIUS_DP.dp),
                        )
                } else {
                    Modifier
                }
            )
            .fillMaxWidth()
            .heightIn(min = ITEM_MIN_HEIGHT.dp)
            .animateContentSize()
            .animateItem()
            .combinedClickable(
                onClick = {
                    if (!isEditMode) onItemClicked(index)
                },
                onLongClick = {
                    if (!isEditMode) onEnterEditMode()
                }
            )
            .then(
                if (isPlayed) {
                    Modifier.drawWithContent {
                        drawContent()
                        drawRect(Color.Gray.copy(alpha = 0.4f))
                    }
                } else {
                    Modifier
                }
            ),
        trailingContent = {
            if (isEditMode && !isPlaying) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onItemRemoved(index) },
                        modifier = Modifier.size(ACTION_BUTTON_SIZE.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.remove_from_queue),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }

                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = stringResource(R.string.drag_handle_description),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(ACTION_BUTTON_SIZE.dp)
                            .padding(DRAG_HANDLE_PADDING.dp)
                            .pointerInput(item.stableId) {
                                detectVerticalDragGestures(
                                    onDragStart = { currentOnDragStart(currentIndex) },
                                    onDragEnd = { currentOnDragEnd() },
                                    onDragCancel = { currentOnDragCancel() },
                                    onVerticalDrag = { change, dragAmount ->
                                        change.consume()
                                        currentOnDrag(dragAmount)
                                    }
                                )
                            }
                    )
                }
            }
        }
    )
}

// no translation of strings required for preview with dummy data
@Suppress("FunctionNaming", "UnusedPrivateMember")
@Preview(showBackground = true)
@Composable
private fun QueuePreview() {
    QueueUI(
        currentIndex = 1,
        items = listOf(
            MediaListItem(
                title = "Song 1",
                artist = "Artist 1",
                infoType = InfoItem.InfoType.STREAM,
                thumbnailUri = null,
                mediaUri = null,
                id = "1"
            ),
            MediaListItem(
                title = "Playlist 1",
                artist = "Artist 2",
                infoType = InfoItem.InfoType.PLAYLIST,
                thumbnailUri = null,
                mediaUri = null,
                id = "2"
            ),
            MediaListItem(
                title = "Channel 1",
                artist = "Artist 3",
                infoType = InfoItem.InfoType.CHANNEL,
                thumbnailUri = null,
                mediaUri = null,
                id = "3"
            )
        ),
        onItemClicked = {},
    )
}
