/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.features.search.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.ui.components.MediaListItemRow
import dev.crazo7924.onlymusic.features.search.R
import dev.crazo7924.onlymusic.features.search.SearchState
import dev.crazo7924.onlymusic.features.search.SearchUiState
import dev.crazo7924.onlymusic.core.R as commonR

@Suppress("LongMethod", "LongParameterList", "FunctionNaming")
@Composable
fun SearchUI(
    searchUiState: SearchUiState,
    onItemClicked: (MediaListItem) -> Unit,
    onEnqueue: (MediaListItem) -> Unit,
    onEnqueueRadio: (MediaListItem) -> Unit,
    onEnqueueNext: (MediaListItem) -> Unit,
    onSearch: () -> Unit,
    onSearchQueryUpdated: (String) -> Unit,
    onQuerySelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    bottomContentPadding: PaddingValues = PaddingValues(0.dp),
    onDeleteRecentQuery: (String) -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopSearchBar(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 16.dp),
                query = searchUiState.query,
                onQueryChange = onSearchQueryUpdated,
                onSearch = onSearch,
                placeholder = stringResource(commonR.string.app_name),
                recentQueries = searchUiState.recentQueries,
                querySuggestions = searchUiState.querySuggestions,
                onRecentQuerySelected = onQuerySelected,
                onSuggestionSelected = onQuerySelected,
                onDeleteRecentQuery = onDeleteRecentQuery
            )
        }
    ) { innerPadding ->
        val listContentPadding = PaddingValues(
            bottom = bottomContentPadding.calculateBottomPadding()
        )

        when (searchUiState.searchState) {
            SearchState.INITIAL -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Text(
                    text = stringResource(R.string.recently_played),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleLarge
                )
                SearchList(
                    modifier = Modifier.fillMaxSize(),
                    mediaItems = searchUiState.recentSongs,
                    contentPadding = listContentPadding,
                    onItemClicked = onItemClicked,
                    onEnqueue = onEnqueue,
                    onEnqueueNext = onEnqueueNext,
                    onEnqueueRadio = onEnqueueRadio
                )
            }

            SearchState.SEARCHING -> {
                val sharedShimmerOffset = rememberShimmerOffset()
                Column(modifier = Modifier.padding(innerPadding)) {
                    repeat(times = 8) {
                        ListItem {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(72.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .shimmerLoading(offsetState = sharedShimmerOffset)
                            )
                        }
                    }
                }
            }

            SearchState.SUCCESS,
            SearchState.LOADING,
            -> SearchList(
                modifier = Modifier.padding(innerPadding),
                mediaItems = searchUiState.suggestions,
                contentPadding = listContentPadding,
                onItemClicked = onItemClicked,
                onEnqueue = onEnqueue,
                onEnqueueNext = onEnqueueNext,
                onEnqueueRadio = onEnqueueRadio
            )

            SearchState.EMPTY -> Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(bottom = bottomContentPadding.calculateBottomPadding())
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = stringResource(R.string.no_results_found),
                    textAlign = TextAlign.Center
                )
            }

            SearchState.ERROR -> Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(bottom = bottomContentPadding.calculateBottomPadding())
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = stringResource(R.string.something_went_wrong),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Suppress("FunctionNaming", "LongParameterList")
@Composable
fun SearchList(
    modifier: Modifier = Modifier,
    mediaItems: List<MediaListItem>,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onItemClicked: (MediaListItem) -> Unit,
    onEnqueue: (MediaListItem) -> Unit = {},
    onEnqueueNext: (MediaListItem) -> Unit = {},
    onEnqueueRadio: (MediaListItem) -> Unit = {},
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
    ) {
        items(
            count = mediaItems.size,
            key = { index -> mediaItems[index].id }
        ) { index ->
            val item = mediaItems[index]
            var menuVisible by remember { mutableStateOf(false) }

            Box {
                MediaListItemRow(
                    mediaListItem = item,
                    imageSize = 64.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .combinedClickable(
                            onClick = { onItemClicked(item) },
                            onLongClick = { menuVisible = true }
                        )
                )

                DropdownMenu(
                    expanded = menuVisible,
                    onDismissRequest = { menuVisible = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(commonR.string.enqueue)) },
                        onClick = {
                            onEnqueue(item)
                            menuVisible = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(commonR.string.enqueue_next)) },
                        onClick = {
                            onEnqueueNext(item)
                            menuVisible = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(commonR.string.enqueue_radio)) },
                        onClick = {
                            onEnqueueRadio(item)
                            menuVisible = false
                        }
                    )
                }
            }

            HorizontalDivider()
        }
    }
}

@Suppress("FunctionNaming")
@Preview(showBackground = true)
@Composable
private fun SearchPreview() {
    SearchUI(
        searchUiState = SearchUiState(),
        onItemClicked = {},
        onEnqueue = {},
        onEnqueueNext = {},
        onSearch = {},
        onSearchQueryUpdated = {},
        onQuerySelected = {},
        onEnqueueRadio = {},
    )
}
