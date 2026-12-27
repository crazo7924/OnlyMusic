/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.ui.main

import android.os.Bundle
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.crazo7924.onlymusic.MediaControllerManager
import dev.crazo7924.onlymusic.R
import dev.crazo7924.onlymusic.core.toMediaListItem
import dev.crazo7924.onlymusic.core.ui.components.MediaListItemRow
import dev.crazo7924.onlymusic.features.player.PlaybackState
import dev.crazo7924.onlymusic.features.player.PlayerUiState
import dev.crazo7924.onlymusic.features.player.PlayerViewModel
import dev.crazo7924.onlymusic.features.player.ui.PlayerUI
import dev.crazo7924.onlymusic.features.player.ui.QueueUI
import dev.crazo7924.onlymusic.features.search.SearchUiState
import dev.crazo7924.onlymusic.features.search.SearchViewModel
import dev.crazo7924.onlymusic.features.search.ui.SearchUI
import dev.crazo7924.onlymusic.core.MediaInfoType
import dev.crazo7924.onlymusic.service.PlayerService
import kotlinx.coroutines.launch
import dev.crazo7924.onlymusic.core.R as commonR

private val SHEET_PEEK_HEIGHT = 80.dp
private const val MINI_FADE_END = 0.45f
private const val EXPANDED_FADE_START = 0.15f
private const val EXPANDED_FADE_RANGE = 0.7f

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("FunctionNaming")
@Composable
fun MainScreen(
    playerViewModel: PlayerViewModel,
    searchViewModel: SearchViewModel,
    mediaControllerManager: MediaControllerManager,
) {
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val searchUiState by searchViewModel.uiState.collectAsStateWithLifecycle()

    val scaffoldState = rememberBottomSheetScaffoldState(
        bottomSheetState = rememberBottomSheetState(
            initialValue = SheetValue.PartiallyExpanded,
            enabledValues = setOf(SheetValue.PartiallyExpanded, SheetValue.Expanded),
        )
    )

    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { 2 })

    BackHandler(enabled = scaffoldState.bottomSheetState.currentValue == SheetValue.Expanded) {
        scope.launch {
            if (pagerState.currentPage > 0) {
                pagerState.animateScrollToPage(page = 0)
            } else {
                scaffoldState.bottomSheetState.partialExpand()
            }
        }
    }

    BottomSheetScaffold(
        sheetPeekHeight = SHEET_PEEK_HEIGHT,
        scaffoldState = scaffoldState,
        sheetShape = RectangleShape,
        sheetDragHandle = null,
        sheetContent = {
            SheetContent(
                sheetState = scaffoldState.bottomSheetState,
                peekHeight = SHEET_PEEK_HEIGHT,
                playerUiState = playerUiState,
                playbackPositionMsFlow = playerViewModel.playbackPositionMs,
                mediaControllerManager = mediaControllerManager,
                pagerState = pagerState,
                onExpand = { scope.launch { scaffoldState.bottomSheetState.expand() } },
                onCollapse = { scope.launch { scaffoldState.bottomSheetState.partialExpand() } },
                onQueueClick = {
                    scope.launch {
                        scaffoldState.bottomSheetState.expand()
                        pagerState.animateScrollToPage(page = 1)
                    }
                }
            )
        }
    ) { innerPadding ->
        MainSearchContent(
            searchUiState = searchUiState,
            searchViewModel = searchViewModel,
            mediaControllerManager = mediaControllerManager,
            bottomContentPadding = innerPadding,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("FunctionNaming", "LongMethod")
@Composable
private fun SheetContent(
    sheetState: SheetState,
    peekHeight: Dp,
    playerUiState: PlayerUiState,
    playbackPositionMsFlow: kotlinx.coroutines.flow.StateFlow<Long>,
    mediaControllerManager: MediaControllerManager,
    pagerState: PagerState,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onQueueClick: () -> Unit,
) {
    val peekHeightPx = with(LocalDensity.current) { peekHeight.toPx() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val collapsedOffset = (constraints.maxHeight - peekHeightPx).coerceAtLeast(1f)

        val expansionProgress: () -> Float = {
            val rawOffset = try {
                sheetState.requireOffset()
            } catch (_: IllegalStateException) {
                if (sheetState.currentValue == SheetValue.Expanded) 0f else collapsedOffset
            }
            if (rawOffset.isNaN()) {
                if (sheetState.currentValue == SheetValue.Expanded) 1f else 0f
            } else {
                ((collapsedOffset - rawOffset) / collapsedOffset).coerceIn(0f, 1f)
            }
        }

        val showMini by remember(sheetState, collapsedOffset) {
            derivedStateOf {
                expansionProgress() < MINI_FADE_END ||
                    sheetState.targetValue == SheetValue.PartiallyExpanded
            }
        }
        val showExpanded by remember(sheetState, collapsedOffset) {
            derivedStateOf {
                expansionProgress() > EXPANDED_FADE_START ||
                    sheetState.targetValue == SheetValue.Expanded
            }
        }

        if (showMini) {
            Box(
                modifier = Modifier.graphicsLayer {
                    alpha = (1f - expansionProgress() / MINI_FADE_END).coerceIn(0f, 1f)
                }
            ) {
                MiniPlayerBar(
                    playerUiState = playerUiState,
                    onExpand = onExpand,
                    onQueueClick = onQueueClick,
                    onPlayPauseClick = { togglePlayback(mediaControllerManager, playerUiState) }
                )
            }
        }

        if (showExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = ((expansionProgress() - EXPANDED_FADE_START) / EXPANDED_FADE_RANGE)
                            .coerceIn(0f, 1f)
                    }
            ) {
                ExpandedPlayerSheet(
                    playerUiState = playerUiState,
                    playbackPositionMsFlow = playbackPositionMsFlow,
                    mediaControllerManager = mediaControllerManager,
                    pagerState = pagerState,
                    onCollapse = onCollapse
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun MiniPlayerBar(
    playerUiState: PlayerUiState,
    onExpand: () -> Unit,
    onQueueClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
) {
    val media = playerUiState.media
    val isPlaying = playerUiState.playbackState == PlaybackState.PLAYING

    val title = if (media == null) {
        stringResource(R.string.nothing_is_playing)
    } else {
        media.mediaMetadata.title?.toString()
    }
    val artist = media?.mediaMetadata?.artist?.toString() ?: ""

    MediaListItemRow(
        title = title,
        artist = artist,
        thumbnailUri = media?.mediaMetadata?.artworkUri,
        infoType = MediaInfoType.STREAM,
        imageSize = 48.dp,
        modifier = Modifier
            .clickable(onClick = onExpand)
            .animateContentSize(),
        trailingContent = {
            if (media != null) {
                MiniPlayerTrailingActions(
                    isPlaying = isPlaying,
                    onQueueClick = onQueueClick,
                    onPlayPauseClick = onPlayPauseClick
                )
            }
        }
    )
}

@Suppress("FunctionNaming")
@Composable
private fun MiniPlayerTrailingActions(
    isPlaying: Boolean,
    onQueueClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
) {
    Row {
        IconButton(onClick = onQueueClick) {
            Icon(
                Icons.AutoMirrored.Filled.QueueMusic,
                contentDescription = stringResource(
                    commonR.string.queue_icon_description
                )
            )
        }

        IconButton(onClick = onPlayPauseClick) {
            if (isPlaying) {
                Icon(
                    imageVector = Icons.Filled.Pause,
                    contentDescription = stringResource(
                        commonR.string.pause_icon_description
                    )
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = stringResource(
                        commonR.string.play_icon_description
                    )
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ExpandedPlayerSheet(
    playerUiState: PlayerUiState,
    playbackPositionMsFlow: kotlinx.coroutines.flow.StateFlow<Long>,
    mediaControllerManager: MediaControllerManager,
    pagerState: PagerState,
    onCollapse: () -> Unit,
) {
    VerticalPager(
        modifier = Modifier.animateContentSize(),
        state = pagerState,
    ) { page ->
        when (page) {
            0 -> PlayerPage(
                playerUiState = playerUiState,
                playbackPositionMsFlow = playbackPositionMsFlow,
                mediaControllerManager = mediaControllerManager,
                pagerState = pagerState,
                onCollapse = onCollapse
            )

            1 -> QueueUI(
                items = playerUiState.queue.map { it.toMediaListItem() },
                currentIndex = playerUiState.currentMediaItemIndex,
                onItemClicked = { index ->
                    Log.d(MainActivity.TAG, "Queue item clicked: index $index")
                    val controller = mediaControllerManager.getController()
                    controller?.seekToDefaultPosition(index)
                    controller?.play()
                },
                onItemMoved = { fromIndex, toIndex ->
                    val currentIndex = playerUiState.currentMediaItemIndex
                    // Prevent moving the currently playing track or moving an item onto the current track's index
                    if (fromIndex == currentIndex || toIndex == currentIndex) {
                        Log.d(MainActivity.TAG, "Ignoring move involving current playing index $currentIndex")
                    } else {
                        Log.d(MainActivity.TAG, "Queue item moved: from $fromIndex to $toIndex")
                        val controller = mediaControllerManager.getController()
                        controller?.moveMediaItem(fromIndex, toIndex)
                    }
                },
                onItemRemoved = { index ->
                    Log.d(MainActivity.TAG, "Queue item removed: index $index")
                    val controller = mediaControllerManager.getController()
                    controller?.removeMediaItem(index)
                },
                onQueueReordered = { newQueue ->
                    Log.d(MainActivity.TAG, "Queue reordered: committed ${newQueue.size} items")
                    val controller = mediaControllerManager.getController()
                    if (controller != null) {
                        val currentQueue = playerUiState.queue.map { it.toMediaListItem() }.toMutableList()
                        for (i in currentQueue.indices.reversed()) {
                            val item = currentQueue[i]
                            if (newQueue.none { it.id == item.id && it.mediaUri == item.mediaUri }) {
                                controller.removeMediaItem(i)
                                currentQueue.removeAt(i)
                            }
                        }
                        for (targetIndex in newQueue.indices) {
                            val targetItem = newQueue[targetIndex]
                            val sourceIndex = currentQueue.indexOfFirst {
                                it.id == targetItem.id && it.mediaUri == targetItem.mediaUri
                            }
                            if (sourceIndex != -1 && sourceIndex != targetIndex) {
                                controller.moveMediaItem(sourceIndex, targetIndex)
                                val item = currentQueue.removeAt(sourceIndex)
                                currentQueue.add(targetIndex, item)
                            }
                        }
                    }
                },
                onClearQueue = {
                    Log.d(MainActivity.TAG, "Clear queue clicked")
                    val controller = mediaControllerManager.getController()
                    controller?.clearMediaItems()
                },
                onLoadMore = {
                    val controller = mediaControllerManager.getController()
                    controller?.sendCustomCommand(
                        PlayerService.COMMAND_LOAD_MORE_QUEUE,
                        Bundle.EMPTY
                    )
                }
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun PlayerPage(
    playerUiState: PlayerUiState,
    playbackPositionMsFlow: kotlinx.coroutines.flow.StateFlow<Long>,
    mediaControllerManager: MediaControllerManager,
    pagerState: PagerState,
    onCollapse: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    PlayerUI(
        playerUiState = playerUiState,
        playbackPositionMsFlow = playbackPositionMsFlow,
        onSeekTo = { position ->
            val positionMs = position.toLong().coerceAtLeast(0L)
            Log.d(MainActivity.TAG, "Perform seek to: $positionMs ms")
            mediaControllerManager.getController()?.seekTo(positionMs)
        },
        onPlayPause = { togglePlayback(mediaControllerManager, playerUiState) },
        onPlayNext = {
            mediaControllerManager.getController()?.seekToNextMediaItem()
            Log.d(MainActivity.TAG, "SeekToNext triggered")
        },
        onPlayPrevious = {
            mediaControllerManager.getController()?.seekToPreviousMediaItem()
            Log.d(MainActivity.TAG, "SeekToPrevious triggered")
        },
        onQueueIconClicked = {
            scope.launch { pagerState.animateScrollToPage(page = 1) }
        },
        onRadioIconClicked = {
            scope.launch {
                playerUiState.media?.mediaId?.let { mediaId ->
                    val bundle = Bundle().apply {
                        putString(
                            PlayerService.KEY_URI,
                            "https://music.youtube.com/watch?v=$mediaId"
                        )
                    }
                    mediaControllerManager.getController()?.sendCustomCommand(
                        PlayerService.COMMAND_ENQUEUE_RADIO,
                        bundle
                    )
                    Log.d(MainActivity.TAG, "Enqueue radio triggered")
                }
            }
        },
        onCollapse = onCollapse
    )
}

@Suppress("FunctionNaming")
@Composable
private fun MainSearchContent(
    searchUiState: SearchUiState,
    searchViewModel: SearchViewModel,
    mediaControllerManager: MediaControllerManager,
    bottomContentPadding: PaddingValues,
) {
    SearchUI(
        searchUiState = searchUiState,
        bottomContentPadding = bottomContentPadding,
        onItemClicked = { item ->
            Log.d(MainActivity.TAG, "Item clicked from search results: ${item.mediaUri}")
            when (item.infoType) {
                MediaInfoType.STREAM -> {
                    val bundle = PlayerService.buildStreamCommandBundle(item, playWhenReady = true)
                    mediaControllerManager.getController()?.sendCustomCommand(
                        PlayerService.COMMAND_LOAD_STREAM_URI,
                        bundle,
                    )
                    Log.d(
                        MainActivity.TAG,
                        "Sent command ${PlayerService.COMMAND_LOAD_STREAM_URI.customAction} with URI ${item.mediaUri}",
                    )
                }

                MediaInfoType.PLAYLIST -> {
                    val bundle = Bundle().apply {
                        putString(PlayerService.KEY_PLAYLIST_URI, item.mediaUri)
                        putBoolean(PlayerService.KEY_PLAY_WHEN_READY, true)
                    }
                    mediaControllerManager.getController()?.sendCustomCommand(
                        PlayerService.COMMAND_LOAD_PLAYLIST_URI,
                        bundle,
                    )
                    Log.d(
                        MainActivity.TAG,
                        "Sent command ${PlayerService.COMMAND_LOAD_PLAYLIST_URI.customAction} " +
                            "with URI ${item.mediaUri}",
                    )
                }

                MediaInfoType.CHANNEL -> Unit
            }
        },
        onEnqueue = { item ->
            Log.d(MainActivity.TAG, "Enqueuing from search results: ${item.mediaUri}")
            if (item.infoType == MediaInfoType.STREAM) {
                val bundle = PlayerService.buildStreamCommandBundle(item)
                mediaControllerManager.getController()?.sendCustomCommand(
                    PlayerService.COMMAND_ENQUEUE_URI,
                    bundle,
                )
            }
        },
        onEnqueueNext = { item ->
            Log.d(MainActivity.TAG, "EnqueueNext: ${item.mediaUri}")
            if (item.infoType == MediaInfoType.STREAM) {
                val bundle = PlayerService.buildStreamCommandBundle(item)
                mediaControllerManager.getController()?.sendCustomCommand(
                    PlayerService.COMMAND_ENQUEUE_NEXT_URI,
                    bundle,
                )
            }
        },
        onSearch = { searchViewModel.search() },
        onSearchQueryUpdated = { searchViewModel.updateQueryFrom(it) },
        onQuerySelected = { searchViewModel.onQuerySelected(it) },
        onEnqueueRadio = { item ->
            Log.d(MainActivity.TAG, "Enqueuing Radio for item: ${item.mediaUri}")
            val bundle = Bundle().apply {
                putString(PlayerService.KEY_URI, item.mediaUri)
            }
            mediaControllerManager.getController()?.sendCustomCommand(
                PlayerService.COMMAND_ENQUEUE_RADIO,
                bundle
            )
        },
        onDeleteRecentQuery = { searchViewModel.deleteRecentQuery(it) }
    )
}

private fun togglePlayback(
    mediaControllerManager: MediaControllerManager,
    playerUiState: PlayerUiState,
) {
    val controller = mediaControllerManager.getController()
    controller?.prepare()
    if (playerUiState.playbackState == PlaybackState.PLAYING) {
        controller?.pause()
    } else {
        controller?.play()
    }
    Log.d(
        MainActivity.TAG,
        "Playback toggled. Current state: ${playerUiState.playbackState}"
    )
}
