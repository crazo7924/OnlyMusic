/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.features.player.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.ui.components.MediaListItemRow
import dev.crazo7924.onlymusic.features.player.R
import org.schabi.newpipe.extractor.InfoItem

private const val LOAD_MORE_THRESHOLD = 5

@Suppress("FunctionNaming")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueUI(
    items: List<MediaListItem>,
    currentIndex: Int,
    onItemClicked: (Int) -> Unit,
    onItemMoved: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    onItemRemoved: (Int) -> Unit = {},
    onClearQueue: () -> Unit = {},
    onLoadMore: () -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(28.dp),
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
            QueueList(
                modifier = Modifier.padding(padding),
                mediaItems = items,
                currentIndex = currentIndex,
                onItemClicked = onItemClicked,
                onItemMoved = onItemMoved,
                onItemRemoved = onItemRemoved,
                onLoadMore = onLoadMore
            )
        }
    }
}

@Suppress("LongMethod", "FunctionNaming")
@Composable
fun QueueList(
    modifier: Modifier = Modifier,
    mediaItems: List<MediaListItem>,
    currentIndex: Int,
    onItemClicked: (Int) -> Unit,
    onItemMoved: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    onItemRemoved: (Int) -> Unit = {},
    onLoadMore: () -> Unit = {}
) {
    val listState = rememberLazyListState()

    val shouldLoadMore = remember {
        derivedStateOf {
            val lastVisibleItemIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            val totalItemsCount = listState.layoutInfo.totalItemsCount
            lastVisibleItemIndex != null && lastVisibleItemIndex >= totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }

    LaunchedEffect(shouldLoadMore.value) {
        if (shouldLoadMore.value) {
            onLoadMore()
        }
    }

    LazyColumn(modifier = modifier.testTag("queue_list"), state = listState) {
        items(
            count = mediaItems.size,
            key = { index ->
                val item = mediaItems[index]
                "${item.id}_${item.mediaUri}_$index"
            }
        ) { index ->
            val isPlaying = index == currentIndex
            val isPlayed = index < currentIndex

            MediaListItemRow(
                mediaListItem = mediaItems[index],
                imageSize = if (isPlaying) 80.dp else 64.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .animateContentSize()
                    .clickable(onClick = { onItemClicked(index) })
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (index > 0 && index != currentIndex && (index - 1) != currentIndex) {
                            IconButton(
                                onClick = { onItemMoved(index, index - 1) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = stringResource(R.string.move_up),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (index < (mediaItems.size - 1) && index != currentIndex && (index + 1) != currentIndex) {
                            IconButton(
                                onClick = { onItemMoved(index, index + 1) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.move_down),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { onItemRemoved(index) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.remove_from_queue),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            )
        }
    }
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
