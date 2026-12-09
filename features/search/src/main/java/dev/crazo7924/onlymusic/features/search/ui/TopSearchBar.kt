/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.features.search.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExpandedDockedSearchBar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.crazo7924.onlymusic.features.search.R.string
import kotlinx.coroutines.launch

@Suppress("FunctionNaming", "LongMethod")
@Composable
fun TopSearchBar(
    modifier: Modifier = Modifier,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    query: String,
    recentQueries: List<String> = emptyList(),
    querySuggestions: List<String> = emptyList(),
    onRecentQuerySelected: (String) -> Unit = {},
    onSuggestionSelected: (String) -> Unit = {},
    onDeleteRecentQuery: (String) -> Unit = {},
) {
    val searchBarState = rememberSearchBarState(
        initialValue = SearchBarValue.Collapsed
    )
    val coroutineScope = rememberCoroutineScope()
    val textFieldState = rememberTextFieldState(initialText = query)
    val pendingQueries = remember { ArrayDeque<String>() }
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)

    LaunchedEffect(query) {
        val pendingIndex = pendingQueries.indexOf(query)
        if (pendingIndex >= 0) {
            repeat(pendingIndex + 1) {
                pendingQueries.removeFirst()
            }
        } else if (textFieldState.text.toString() != query) {
            textFieldState.setTextAndPlaceCursorAtEnd(query)
        }
    }

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .collect { currentText ->
                if (currentText != query) {
                    pendingQueries.addLast(currentText)
                    currentOnQueryChange(currentText)
                }
            }
    }

    val inputField: @Composable () -> Unit = {
        SearchBarDefaults.InputField(
            textFieldState = textFieldState,
            searchBarState = searchBarState,
            onSearch = {
                coroutineScope.launch { searchBarState.animateToCollapsed() }
                onSearch()
            },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(text = placeholder)
            },
            suffix = {
                if (textFieldState.text.isEmpty()) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = stringResource(string.search_bar_indicator_icon_description)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Clear,
                        contentDescription = stringResource(string.clear_search_query),
                        modifier = Modifier.clickable {
                            textFieldState.clearText()
                        }
                    )
                }
            },
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = true,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Search,
            ),
        )
    }

    SearchBar(
        modifier = modifier,
        state = searchBarState,
        inputField = inputField,
    )

    ExpandedDockedSearchBar(
        state = searchBarState,
        inputField = inputField,
        content = {
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                if (query.isBlank()) {
                    if (recentQueries.isNotEmpty()) {
                        item {
                            Text(
                                text = stringResource(string.recent_searches),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        items(recentQueries) { recentQuery ->
                            ListItem(
                                leadingContent = {
                                    Icon(
                                        imageVector = Icons.Outlined.History,
                                        contentDescription = null
                                    )
                                },
                                trailingContent = {
                                    IconButton(onClick = { onDeleteRecentQuery(recentQuery) }) {
                                        Icon(
                                            imageVector = Icons.Outlined.Clear,
                                            contentDescription = stringResource(string.remove_search_query)
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        coroutineScope.launch { searchBarState.animateToCollapsed() }
                                        onRecentQuerySelected(recentQuery)
                                    }
                            ) {
                                Text(text = recentQuery)
                            }
                        }
                    }
                } else if (querySuggestions.isNotEmpty()) {
                    items(querySuggestions) { suggestion ->
                        ListItem(
                            leadingContent = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.TrendingUp,
                                    contentDescription = null
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    coroutineScope.launch { searchBarState.animateToCollapsed() }
                                    onSuggestionSelected(suggestion)
                                }
                        ) {
                            Text(text = suggestion)
                        }
                    }
                }
            }
        },
    )
}

@Suppress("FunctionNaming")
@Preview(showSystemUi = true)
@Composable
fun TopSearchBarPreview() {
    var q: String by remember { mutableStateOf("") }
    TopSearchBar(
        onQueryChange = { q = it },
        onSearch = { /* no-op */ },
        placeholder = "Search",
        query = q,
        recentQueries = listOf("rock music", "jazz"),
        querySuggestions = listOf("rock music 2026", "rock music playlist")
    )
}
