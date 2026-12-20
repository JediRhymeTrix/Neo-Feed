/*
 * This file is part of Neo Feed
 * Copyright (c) 2025   Saul Henriquez <henriquez.saul@gmail.com>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.saulhdev.feeder.ui.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.saulhdev.feeder.ui.theme.LocalFrostedFeed
import com.saulhdev.feeder.ui.theme.feedStartStyle
import com.saulhdev.feeder.ui.theme.displayFeedTitle
import androidx.compose.ui.unit.dp
import com.saulhdev.feeder.NeoApp
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.ui.widgets.FeedRefresh
import com.saulhdev.feeder.ui.components.ArticleItem
import com.saulhdev.feeder.ui.components.BookmarkItem
import com.saulhdev.feeder.ui.components.BottomSheet
import com.saulhdev.feeder.ui.components.OverflowMenu
import com.saulhdev.feeder.ui.components.PullToRefreshLazyColumn
import com.saulhdev.feeder.ui.icons.Phosphor
import com.saulhdev.feeder.ui.icons.phosphor.ArrowCounterClockwise
import com.saulhdev.feeder.ui.icons.phosphor.Bookmarks
import com.saulhdev.feeder.ui.icons.phosphor.Filter
import com.saulhdev.feeder.ui.icons.phosphor.Filtered
import com.saulhdev.feeder.ui.icons.phosphor.Power
import com.saulhdev.feeder.ui.widgets.FeedWidgetDeck
import com.saulhdev.feeder.ui.widgets.DailyDoodle
import com.saulhdev.feeder.ui.navigation.feedPaneDirective
import com.saulhdev.feeder.utils.extensions.koinNeoViewModel
import com.saulhdev.feeder.utils.extensions.launchView
import com.saulhdev.feeder.utils.openLinkInCustomTab
import com.saulhdev.feeder.viewmodels.ArticleListViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalCoroutinesApi::class,
    ExperimentalMaterial3AdaptiveApi::class,
)
@Composable
fun ArticleListPage(
    prefs: FeedPreferences = koinInject(),
    viewModel: ArticleListViewModel = koinNeoViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val refresh = koinInject<FeedRefresh>()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, refresh) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { refresh.whileVisible() }
    }
    val filtersPageState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val availablePanes = feedPaneDirective()
    var hasOpenArticle by rememberSaveable { mutableStateOf(false) }
    // Flat inner screens can devote the whole lane to the feed until reading starts.
    // Keep the normal partitioned scaffold for a reported separating vertical hinge.
    val feedPanes = if (hasOpenArticle || availablePanes.excludedBounds.isNotEmpty()) {
        availablePanes
    } else availablePanes.copy(maxHorizontalPartitions = 1)
    val paneNavigator = rememberListDetailPaneScaffoldNavigator<String>(feedPanes)
    val articleId = paneNavigator.currentDestination
        ?.takeIf { it.pane == ListDetailPaneScaffoldRole.Detail }?.contentKey
    SideEffect { hasOpenArticle = articleId != null }

    val state by viewModel.articleListState.collectAsState()
    val bookmarked by viewModel.bookmarksState.collectAsState()

    var showFilters by remember { mutableStateOf(false) }
    var showBookmarks by rememberSaveable { mutableStateOf(false) }
    val feedScroll = rememberLazyListState()
    val bookmarkScroll = rememberLazyListState()
    val emptyScroll = rememberLazyListState()
    val listState = when {
        showBookmarks && bookmarked.bookmarkedArticles.isNotEmpty() -> bookmarkScroll
        !showBookmarks && state.articles.isNotEmpty() -> feedScroll
        else -> emptyScroll // Don't clamp a restored position before Room emits.
    }
    val compactWidthPx = with(LocalDensity.current) { 400.dp.roundToPx() }
    var listWidthPx by remember { mutableStateOf(0) }
    val compactCards = listWidthPx < compactWidthPx
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())
    val displayTitle by prefs.feedTitle.getState()
    val frosted = LocalFrostedFeed.current
    val bar = scrollBehavior.state
    val showFAB by remember(listState, bar) {
        derivedStateOf { listState.canScrollBackward || bar.heightOffset < 0f }
    }

    NavigableListDetailPaneScaffold(
        navigator = paneNavigator,
        listPane = {
            AnimatedPane {
                Scaffold(
                    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                        .onSizeChanged { listWidthPx = it.width },
                    containerColor = Color.Transparent,
                    topBar = {
                        TopAppBar(
                            colors =
                                TopAppBarDefaults.topAppBarColors(
                                    containerColor = if (frosted) MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .94f)
                                        else MaterialTheme.colorScheme.surface,
                                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ),
                            title = {
                                Text(displayFeedTitle(displayTitle, stringResource(R.string.app_name)),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            scrollBehavior = scrollBehavior,
                            actions = {
                                IconButton(
                                    modifier = Modifier.size(size = 48.dp).clip(CircleShape),
                                    onClick = {
                                        showFilters = true
                                        scope.launch {
                                            filtersPageState.expand()
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector =
                                            if (state.isFilterModified) Phosphor.Filtered
                                            else Phosphor.Filter,
                                        contentDescription =
                                            stringResource(id = R.string.sorting_order),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }

                                IconToggleButton(
                                    checked = showBookmarks,
                                    onCheckedChange = { showBookmarks = it },
                                    modifier = Modifier.size(48.dp),
                                    colors = IconButtonDefaults.iconToggleButtonColors(
                                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        contentColor = MaterialTheme.colorScheme.primary,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Phosphor.Bookmarks,
                                        contentDescription =
                                            stringResource(id = R.string.title_bookmarks),
                                    )
                                }

                                OverflowMenu {
                                    FeedReloadItem(refresh) { hideMenu() }
                                    HorizontalDivider()

                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = stringResource(id = R.string.action_restart)
                                            )
                                        },
                                        onClick = {
                                            hideMenu()
                                            NeoApp.instance!!.restart(false)
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Phosphor.Power,
                                                contentDescription = null,
                                            )
                                        },
                                    )
                                }
                            },
                        )
                    },
                    floatingActionButton = {
                        AnimatedVisibility(
                            visible = showFAB,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            FeedStartButton(listState, bar)
                        }
                    },
                ) { paddingValues ->
                    Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
                        when {
                            showBookmarks ->
                                LazyColumn(
                                    state = listState,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(8.dp),
                                ) {
                                    items(bookmarked.bookmarkedArticles, key = { it.id }) { item ->
                                        BookmarkItem(
                                            article = item.article,
                                            feed = item.feed,
                                            compact = compactCards,
                                            onClickAction = { article ->
                                                if (prefs.openInBrowser.getValue()) {
                                                    context.launchView(article.link ?: "")
                                                } else {
                                                    scope.launch {
                                                        if (prefs.offlineReader.getValue()) {
                                                            scope.launch {
                                                                paneNavigator.navigateTo(
                                                                    ListDetailPaneScaffoldRole
                                                                        .Detail,
                                                                    article.uuid,
                                                                )
                                                            }
                                                        } else {
                                                            openLinkInCustomTab(
                                                                context,
                                                                article.link!!,
                                                            )
                                                        }
                                                    }
                                                }
                                                scope.launch {
                                                    viewModel.unpinArticle(article.uuid)
                                                    viewModel.registerOpenedArticle(
                                                        item.article.uuid
                                                    )
                                                }
                                            },
                                            onRemoveAction = {
                                                scope.launch {
                                                    viewModel.bookmarkArticle(it.uuid, false)
                                                }
                                            },
                                        )
                                    }
                                }

                            else ->
                                PullToRefreshLazyColumn(
                                    isRefreshing = state.isSyncing,
                                    onRefresh = { refresh.request() },
                                    listState = listState,
                                    content = {
                                        item(key = "header_local_doodle") { DailyDoodle() }
                                        item(key = "header_widget_deck") { FeedWidgetDeck(prefs = prefs) }
                                        items(state.articles, key = { it.id }) { item ->
                                            ArticleItem(
                                                article = item,
                                                compact = compactCards,
                                                selected = articleId == item.id,
                                                onBookmark = {
                                                    viewModel.bookmarkArticle(item.id, it)
                                                },
                                            ) {
                                                if (prefs.openInBrowser.getValue()) {
                                                    context.launchView(item.link)
                                                } else {
                                                    if (prefs.offlineReader.getValue()) {
                                                        scope.launch {
                                                            paneNavigator.navigateTo(
                                                                ListDetailPaneScaffoldRole.Detail,
                                                                item.id,
                                                            )
                                                        }
                                                    } else {
                                                        openLinkInCustomTab(
                                                            context,
                                                            item.link,
                                                        )
                                                    }
                                                }
                                                scope.launch {
                                                    viewModel.registerOpenedArticle(
                                                        item.article.uuid
                                                    )
                                                }
                                            }
                                        }
                                    },
                                )
                        }
                    }
                }

                if (showFilters) {
                    BottomSheet(
                        sheetState = filtersPageState,
                        onDismiss = {
                            scope.launch { filtersPageState.hide() }
                            showFilters = false
                        },
                    ) {
                        SortFilterSheet {
                            scope.launch { filtersPageState.hide() }
                            showFilters = false
                        }
                    }
                }
            }
        },
        detailPane = {
            AnimatedPane {
                if (articleId != null) {
                    ArticlePage(articleId) {
                        scope.launch { paneNavigator.navigateBack() }
                    }
                } else {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.foldable_select_article),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
internal fun returnToFeedStart(
    list: androidx.compose.foundation.lazy.LazyListState,
    bar: androidx.compose.material3.TopAppBarState,
) {
    // A request cancels an ongoing scroll and wins over key anchoring on the next measure.
    list.requestScrollToItem(0, 0)
    bar.heightOffset = 0f
    bar.contentOffset = 0f
}

@Composable
internal fun FeedReloadItem(refresh: FeedRefresh, dismiss: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.action_reload)) },
        onClick = { dismiss(); refresh.request() },
        leadingIcon = { Icon(Phosphor.ArrowCounterClockwise, contentDescription = null) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedStartButton(
    list: androidx.compose.foundation.lazy.LazyListState, bar: androidx.compose.material3.TopAppBarState,
) {
    val style = feedStartStyle(MaterialTheme.colorScheme, LocalFrostedFeed.current)
    Surface(
        modifier = Modifier.size(dimensionResource(R.dimen.feed_start_size)).semantics { role = Role.Button },
        shape = RoundedCornerShape(dimensionResource(R.dimen.feed_start_radius)),
        shadowElevation = dimensionResource(R.dimen.feed_start_elevation),
        border = style.outline?.let { BorderStroke(1.dp, it) },
        color = style.fill,
        contentColor = style.icon,
        onClick = { returnToFeedStart(list, bar) },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_caret_up),
                contentDescription = stringResource(R.string.back_to_top),
                modifier = Modifier.size(dimensionResource(R.dimen.feed_start_icon)),
            )
        }
    }
}
