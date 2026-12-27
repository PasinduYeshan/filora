@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.yeshandev.kinematv.ui

import com.yeshandev.kinematv.data.continuePoint

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.ui.Alignment
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.mutableStateMapOf
import androidx.tv.material3.FilterChip
import com.yeshandev.kinematv.KinemaApp
import java.text.NumberFormat
import androidx.compose.runtime.key
import com.yeshandev.kinematv.data.LibraryData
import com.yeshandev.kinematv.data.HistoryEntry
import com.yeshandev.kinematv.data.historyDay
import com.yeshandev.kinematv.data.historyStatus
import com.yeshandev.kinematv.data.historyTime
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import com.yeshandev.kinematv.data.episodeLabel
import com.yeshandev.kinematv.data.lastPlayed
import com.yeshandev.kinematv.data.releasedRecently
import com.yeshandev.kinematv.data.resumePoint
import com.yeshandev.kinematv.data.timeLeft
import com.yeshandev.kinematv.model.TitleDetail
import com.yeshandev.kinematv.model.Category
import com.yeshandev.kinematv.model.Genre
import com.yeshandev.kinematv.data.genreRows
import com.yeshandev.kinematv.data.historyTitles
import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.Sort
import com.yeshandev.kinematv.model.Filters
import com.yeshandev.kinematv.model.Listing
import com.yeshandev.kinematv.model.TitleRef
import com.yeshandev.kinematv.model.PlayTarget
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.res.painterResource
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import com.yeshandev.kinematv.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow

/** Home: pick something to watch. */
@Composable
fun HomeScreen(
    app: KinemaApp,
    open: (TitleRef) -> Unit,
    openResume: (TitleRef) -> Unit,
    prefetchResume: (TitleRef) -> Unit,
    openCategory: (Category, Kind?) -> Unit,
    listState: LazyListState,
    /** Straight to a film's or episode's sources, for the Spotlight's Play. */
    play: (PlayTarget) -> Unit,
    /** The Spotlight's backdrop, which Root draws behind the top bar; null for none. */
    onArt: (String?) -> Unit,
    /** Focus the first Continue watching card once it is there. */
    focusContinue: Boolean = false,
    onContinueFocused: () -> Unit = {},
) {
    val library by app.library.state.collectAsState()
    val continuing = remember(library) { app.library.continueWatching(library) }
    val saved = remember(library) { library.titles.map { it.title } }
    val prefs by app.settings.state.collectAsState()
    val tmdbRefused by app.catalog.tmdbRefused.collectAsState()
    // Trending and Top rated need a provider that has them (TMDB). Without one they are left
    // out of the list, not drawn empty: an empty row would stop Down from reaching the rows below.
    val trending = remember(prefs.providers, tmdbRefused) { app.catalog.listingSource(Listing.Trending) != null }
    val topRated = remember(prefs.providers, tmdbRefused) { app.catalog.listingSource(Listing.TopRated) != null }
    val extras = remember(prefs.providers, tmdbRefused) { app.catalog.extrasActive }
    val categories = remember(prefs.providers) { app.catalog.categories() }
    // Rows from what was watched: titles like the last one, and the genres watched most.
    val watched = remember(library.history) { library.historyTitles() }
    val lastWatched = watched.firstOrNull()
    val genreRows = remember(library.history, library.genres) { library.genreRows() }
    // Genre rows leave out what the Popular rows already show, as on the Shows and Movies tabs.
    var popularShows by remember { mutableStateOf(app.catalog.cachedRow(Kind.Series)?.map { it.id }?.toSet().orEmpty()) }
    var popularMovies by remember { mutableStateOf(app.catalog.cachedRow(Kind.Movie)?.map { it.id }?.toSet().orEmpty()) }
    val popularIds: (Kind) -> Set<String> = { if (it == Kind.Movie) popularMovies else popularShows }
    LaunchedEffect(watched.map { it.id }) {
        // Genres of titles played before they were kept: one light request each, once.
        watched.filter { it.id !in app.library.state.value.genres }.forEach { ref ->
            val genres = try { app.catalog.genresOf(ref) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { return@forEach }
            app.library.noteGenres(ref.id, genres)
        }
    }
    // Long press on Continue watching asks to take a title off the row. Focus then goes to
    // the poster that took its place, or to the next row when the row is gone.
    var removing by remember { mutableStateOf<TitleRef?>(null) }
    var refocus by remember { mutableStateOf<Int?>(null) }
    var focusNextRow by remember { mutableStateOf(false) }
    LaunchedEffect(focusContinue, continuing.isNotEmpty()) {
        if (focusContinue && continuing.isNotEmpty()) {
            refocus = 0
            onContinueFocused()
        }
    }
    // When Up next goes, focus goes up to the Spotlight.
    val nextRow = remember { FocusRequester() }
    LaunchedEffect(focusNextRow) {
        if (!focusNextRow) return@LaunchedEffect
        withFrameNanos { }
        runCatching { listState.scrollToItem(0) }
        runCatching { nextRow.requestFocus() }
        focusNextRow = false
    }
    val scope = rememberCoroutineScope()
    // Trending lists feed the Spotlight and the Top 10 rows: loaded once here.
    val trendingShows = rememberListing(app, Kind.Series, Listing.Trending, trending)
    val trendingMovies = rememberListing(app, Kind.Movie, Listing.Trending, trending)
    // Details give the backdrops, episode names and new episodes; most are cached already.
    val details = remember { mutableStateMapOf<String, TitleDetail>() }
    val now = remember { System.currentTimeMillis() }
    val savedShows = remember(saved) { saved.filter { it.kind == Kind.Series } }
    val continuingIds = remember(continuing) { continuing.map { it.id }.toSet() }
    val fresh = savedShows.filter { it.id !in continuingIds && watchlistInfo(library, it, details[it.id], now).highlight }
    // Saved from the Spotlight itself: they stay in it, so the page doesn't change under the focus.
    var savedHere by remember { mutableStateOf<Set<String>>(emptySet()) }
    // A trending title by the ID its details give, which is the one the library has.
    val knownIds = details.mapValues { it.value.ref.id }
    val picks = remember(continuing, fresh, trendingShows, trendingMovies, library.titles, savedHere, knownIds) {
        val inLibrary = library.titles.map { it.title.id }.toSet() - savedHere + continuingIds
        fun isNew(t: TitleRef) = t.id !in inLibrary && knownIds[t.id] !in inLibrary
        // Up to two to carry on, one new episode, then trending movies and shows in turn: ten in all.
        val movies = trendingMovies.orEmpty().filter(::isNew)
        val shows = trendingShows.orEmpty().filter(::isNew)
        buildList {
            continuing.firstOrNull()?.let { add(SpotlightPick(it, SpotlightReason.Continue)) }
            fresh.firstOrNull()?.let { add(SpotlightPick(it, SpotlightReason.NewEpisode)) }
            movies.firstOrNull()?.let { add(SpotlightPick(it, SpotlightReason.Trending)) }
            shows.firstOrNull()?.let { add(SpotlightPick(it, SpotlightReason.Trending)) }
            continuing.getOrNull(1)?.let { add(SpotlightPick(it, SpotlightReason.Continue)) }
            var i = 1
            while (size < SPOTLIGHT_MAX && (i < movies.size || i < shows.size)) {
                movies.getOrNull(i)?.let { add(SpotlightPick(it, SpotlightReason.Trending)) }
                if (size < SPOTLIGHT_MAX) shows.getOrNull(i)?.let { add(SpotlightPick(it, SpotlightReason.Trending)) }
                i++
            }
        }.distinctBy { it.title.id }.take(SPOTLIGHT_MAX)
    }
    LaunchedEffect(picks.isEmpty()) { if (picks.isEmpty()) onArt(null) }
    val wanted = remember(picks, continuing, savedShows) { (picks.map { it.title } + continuing + savedShows).distinctBy { it.id } }
    LaunchedEffect(wanted.map { it.id }) {
        for (t in wanted) {
            if (t.id in details) continue
            try { details[t.id] = app.catalog.detail(t).also { app.library.adopt(t.id, it.ref) } } catch (e: CancellationException) { throw e } catch (e: Exception) { continue }
        }
    }
    // Saved titles already in Up next are left out of Watchlist, so a title shows once.
    val savedRest = remember(saved, continuingIds) { saved.filter { it.id !in continuingIds } }
    // While focus is in the Spotlight, Home stays at the very top instead of moving the focused
    // button to the TV's pivot, so moving along its buttons doesn't scroll the page up and down.
    val inSpotlight = remember { booleanArrayOf(false) }
    val rowSpec = LocalBringIntoViewSpec.current
    val pageSpec = remember(rowSpec) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                if (inSpotlight[0] && listState.firstVisibleItemIndex == 0) -listState.firstVisibleItemScrollOffset.toFloat()
                else rowSpec.calculateScrollDistance(offset, size, containerSize)
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides pageSpec) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (picks.isNotEmpty()) {
            item(key = "spotlight") {
                Spotlight(
                    picks, details, library, open, openResume, play,
                    onArt = onArt,
                    onToggleWatchlist = { savedHere = savedHere + it.id; app.library.toggle(it) },
                    primary = nextRow,
                    onInside = { inSpotlight[0] = it },
                    // Coming up from further down, the list may not be at its first item yet: once
                    // that scroll has ended, go to the very top so the whole Spotlight shows.
                    onFocused = {
                        scope.launch {
                            withFrameNanos { }
                            snapshotFlow { listState.isScrollInProgress }.first { !it }
                            if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) listState.animateScrollToItem(0)
                        }
                    },
                )
            }
        }
        if (continuing.isNotEmpty()) {
            item(key = "continue", contentType = WIDE) {
                // OK opens the Resume screen, not the title page; resting on a card loads only what it needs.
                CompositionLocalProvider(LocalPrefetch provides prefetchResume) {
                    Shelf(
                        "Up next",
                        continuing,
                        openResume,
                        info = { upNextInfo(library, it, details[it.id]) },
                        onLongPress = { removing = it },
                        focusAt = refocus,
                        onFocused = { refocus = null },
                        key = "continue",
                        still = { upNextStill(library, it, details[it.id]) },
                    )
                }
            }
        }
        if (fresh.isNotEmpty()) {
            item(key = "fresh", contentType = SHELF) { Shelf("New episodes", fresh, open, info = { watchlistInfo(library, it, details[it.id], now) }) }
        }
        trendingMovies?.take(10)?.takeIf { it.isNotEmpty() }?.let { top ->
            item(key = "top-movies", contentType = RANKED) { Shelf("Top 10 movies this week", top, open, info = { resumeInfo(library, it) }, ranked = true) }
        }
        if (lastWatched != null && extras) {
            item(key = "because-${lastWatched.id}", contentType = SHELF) { SimilarShelf(app, lastWatched, open) }
        }
        if (savedRest.isNotEmpty()) item(key = "library", contentType = SHELF) { Shelf("Watchlist", savedRest, open, info = { watchlistInfo(library, it, details[it.id], now) }) }
        trendingShows?.take(10)?.takeIf { it.isNotEmpty() }?.let { top ->
            item(key = "top-shows", contentType = RANKED) { Shelf("Top 10 shows this week", top, open, info = { resumeInfo(library, it) }, ranked = true) }
        }
        genreRows.getOrNull(0)?.let { row -> item(key = "taste-${row.genre}-${row.kind}", contentType = SHELF) { CatalogShelf(app, row.title, row.kind, row.genre, open, exclude = popularIds(row.kind)) } }
        if (categories.isNotEmpty()) {
            item(key = "categories") { CategoryRow(app, categories, openCategory, null) }
        }
        item(key = "movies", contentType = SHELF) { CatalogShelf(app, "Popular movies", Kind.Movie, null, open, onLoaded = { l -> popularMovies = l.map { it.id }.toSet() }) }
        genreRows.getOrNull(1)?.let { row -> item(key = "taste-${row.genre}-${row.kind}", contentType = SHELF) { CatalogShelf(app, row.title, row.kind, row.genre, open, exclude = popularIds(row.kind)) } }
        item(key = "series", contentType = SHELF) {
            CatalogShelf(app, "Popular shows", Kind.Series, null, open, onLoaded = { l -> popularShows = l.map { it.id }.toSet() })
        }
        if (topRated) {
            item(key = "top-movies-rated", contentType = SHELF) { CatalogShelf(app, "Top rated movies", Kind.Movie, null, open, listing = Listing.TopRated) }
            item(key = "top-series", contentType = SHELF) { CatalogShelf(app, "Top rated shows", Kind.Series, null, open, listing = Listing.TopRated) }
        }
        item(key = "credit") { CatalogCredit(app) }
    }
    }
    removing?.let { title ->
        val index = continuing.indexOfFirst { it.id == title.id }.coerceAtLeast(0)
        val keep = { removing = null; refocus = index }
        ConfirmDialog(
            icon = R.drawable.ic_close,
            title = "Remove ${title.name}?",
            body = "It leaves Continue watching but keeps its place and watched episodes. Playing it brings it back.",
            // Keeping it is first, so a stray OK keeps it.
            first = "Keep it",
            onFirst = keep,
            second = "Remove",
            onSecond = {
                removing = null
                if (continuing.size > 1) refocus = index else focusNextRow = true
                app.library.hideFromContinue(title.id)
            },
            onDismiss = keep,
        )
    }
}

/** Every category as a row of tiles; each opens its page. */
@Composable
private fun CategoryRow(app: KinemaApp, categories: List<Category>, openCategory: (Category, Kind?) -> Unit, firstFocus: FocusRequester?) {
    val art = rememberCategoryArt(app, categories)
    Column(Modifier.fillMaxWidth()) {
        Text(
            "Browse by category",
            style = MaterialTheme.typography.titleMedium,
            color = Palette.text,
            modifier = Modifier.padding(start = 48.dp, bottom = 10.dp),
        )
        // Back from a category's page lands on its tile.
        val target = LocalBackTarget.current
        val back = rememberBackFocus(CATEGORY_ROW)
        if (back != null) LaunchedEffect(back) { focusBack(back) }
        // Sixteen tiles at most: a plain scrolling row. Coming back to it lands on the tile left last.
        Row(
            Modifier.focusRestorer().horizontalScroll(rememberScrollState()).padding(horizontal = 48.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            categories.forEachIndexed { i, c ->
                CategoryTile(
                    c,
                    onClick = { target?.note(CATEGORY_ROW, c.key); openCategory(c, null) },
                    art = art[c.key],
                    modifier = Modifier.width(CATEGORY_TILE_WIDTH).then(if (i == 0 && firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier).backFocus(back, c.key),
                )
            }
        }
    }
}

/** Titles like the last one watched, from TMDB. Left out until it has some. */
@Composable
private fun SimilarShelf(app: KinemaApp, title: TitleRef, open: (TitleRef) -> Unit) {
    val library by app.library.state.collectAsState()
    var items by remember(title.id) { mutableStateOf<List<TitleRef>?>(null) }
    LaunchedEffect(title.id) {
        items = try { app.catalog.similar(title) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() }
    }
    val list = items?.filter { it.id != title.id && library.titles.none { s -> s.title.id == app.catalog.resolved(it).id } }
    if (!list.isNullOrEmpty()) Shelf("Because you watched ${title.name}", list, open, info = { resumeInfo(library, it) })
}

/**
 * Shows or Movies: the filters, then popular, trending and top rated titles and
 * one row per genre. Rows load as they scroll into view. Once a filter or an
 * order is chosen, the rows give way to a grid of the titles that match, on this
 * tab; Clear brings the rows back.
 */
@Composable
fun BrowseScreen(app: KinemaApp, kind: Kind, open: (TitleRef) -> Unit, listState: LazyListState) {
    val noun = if (kind == Kind.Movie) "movies" else "shows"
    val genres = remember(kind) { Genre.rows(kind) }
    val prefs by app.settings.state.collectAsState()
    val tmdbRefused by app.catalog.tmdbRefused.collectAsState()
    val library by app.library.state.collectAsState()
    val trending = remember(prefs.providers, tmdbRefused) { app.catalog.listingSource(Listing.Trending) != null }
    val topRated = remember(prefs.providers, tmdbRefused) { app.catalog.listingSource(Listing.TopRated) != null }
    // Genre rows leave out what the Popular row already shows, so rows don't repeat.
    var popularIds by remember(kind) { mutableStateOf(app.catalog.cachedRow(kind)?.map { it.id }?.toSet().orEmpty()) }

    var filtersKey by rememberSaveable { mutableStateOf(Filters().key) }
    val filters = Filters.parse(filtersKey) ?: Filters()
    var chosenSort by rememberSaveable { mutableStateOf<Sort?>(null) }
    val sorts = remember(kind, filters, prefs.providers, tmdbRefused) { app.catalog.findSorts(kind, filters) }
    val sort = chosenSort?.takeIf { it in sorts } ?: sorts.firstOrNull()
    val filtering = !filters.isEmpty || chosenSort != null
    var openedId by rememberSaveable { mutableStateOf<String?>(null) }
    var total by remember { mutableStateOf<Int?>(null) }
    // The filter row is drawn anew when the rows and the grid swap; focus goes back to the chip used.
    var refocus by remember { mutableStateOf<Facet?>(null) }
    fun change(f: Filters) { filtersKey = f.key; openedId = null; total = null }
    fun clear() { refocus = Facet.Genre; chosenSort = null; change(Filters()) }

    val bar = @Composable { modifier: Modifier ->
        FilterBar(
            app, kind, filters, sorts, sort,
            onFilters = ::change,
            onSort = { chosenSort = it; openedId = null; total = null },
            modifier = modifier.padding(horizontal = 48.dp),
            clearable = filtering,
            onClear = ::clear,
            refocus = refocus,
            onPick = { refocus = it },
        )
    }

    if (!filtering) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "filters") { bar(Modifier) }
            item(key = "popular", contentType = SHELF) {
                CatalogShelf(app, "Popular $noun", kind, null, open, onLoaded = { list -> popularIds = list.map { it.id }.toSet() })
            }
            if (trending) item(key = "trending", contentType = SHELF) { CatalogShelf(app, "Trending $noun", kind, null, open, listing = Listing.Trending) }
            if (topRated) item(key = "top", contentType = SHELF) { CatalogShelf(app, "Top rated $noun", kind, null, open, listing = Listing.TopRated) }
            items(genres, key = { it.name }, contentType = { SHELF }) { genre -> CatalogShelf(app, genre.label, kind, genre, open, exclude = popularIds) }
            item(key = "credit") { CatalogCredit(app) }
        }
        return
    }

    // Back from the grid goes to the filters; Back there goes on to the tabs.
    var inGrid by remember { mutableStateOf(false) }
    val filterRow = remember { FocusRequester() }
    BackHandler(enabled = inGrid) { runCatching { filterRow.requestFocus() } }
    Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
        bar(Modifier.focusRequester(filterRow))
        // TMDB's totals for wide searches are rough (20,001 for every movie), so big ones are only "10,000+".
        val count = total?.let { "${NumberFormat.getIntegerInstance().format(minOf(it, 10_000))}${if (it > 10_000) "+" else ""} $noun" }
        val summary = listOfNotNull(filters.summary.takeIf { !filters.isEmpty }, sort?.label?.takeIf { chosenSort != null }, count).joinToString(" · ")
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(start = 48.dp, end = 48.dp, top = 12.dp, bottom = 4.dp))
        Box(Modifier.weight(1f).onFocusChanged { inGrid = it.hasFocus }) {
            if (sort == null) {
                val why = filters.genre?.takeIf { it !in app.catalog.genres(kind) }?.let { "There is no ${it.label} genre for $noun here." }
                    ?: "These filters need TMDB. Add a TMDB key in Settings."
                Message("Nothing to show", why, "Clear filters", ::clear, takeFocus = false)
            } else {
                key(kind, filtersKey, sort) {
                    TitleGrid(
                        cached = { app.catalog.cachedFind(kind, filters, sort, it) },
                        load = { app.catalog.find(kind, filters, sort, it) },
                        failed = "Couldn't load $noun",
                        empty = "No $noun match these filters.",
                        openedId = openedId,
                        onOpen = { openedId = it.id; open(it) },
                        info = { t -> resumeInfo(library, t) },
                        takeFocus = false,
                        onTotal = { total = it },
                        emptyAction = "Clear filters" to ::clear,
                    )
                }
            }
        }
    }
}

/**
 * A browse row from the catalog. It draws from the in-memory cache on the first
 * frame when it can, so returning to a tab doesn't flash "Loading".
 */
@Composable
private fun CatalogShelf(
    app: KinemaApp,
    title: String,
    kind: Kind,
    genre: Genre?,
    open: (TitleRef) -> Unit,
    exclude: Set<String> = emptySet(),
    onLoaded: (List<TitleRef>) -> Unit = {},
    listing: Listing? = null,
    firstFocus: FocusRequester? = null,
) {
    val prefs by app.settings.state.collectAsState()
    val library by app.library.state.collectAsState()
    val tmdbRefused by app.catalog.tmdbRefused.collectAsState()
    // A list no active provider offers is left out, not filled with something else.
    val source = remember(prefs.providers, tmdbRefused, listing) { listing?.let { app.catalog.listingSource(it) } }
    if (listing != null && source == null) return
    var items by remember(prefs.providers, source) {
        mutableStateOf(if (listing != null) app.catalog.cachedListing(kind, listing) else app.catalog.cachedRow(kind, genre))
    }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(prefs.providers, source, attempt) {
        if (items != null) return@LaunchedEffect
        error = null
        try {
            items = (if (listing != null) app.catalog.listing(kind, listing) else app.catalog.row(kind, genre)).also(onLoaded)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Couldn't load this row."
        }
    }
    val list = remember(items, exclude) { items?.filter { it.id !in exclude } }
    when {
        list != null -> if (list.isNotEmpty()) Shelf(title, list, open, info = { resumeInfo(library, it) }, firstFocus = firstFocus)
        error != null -> Column(Modifier.padding(horizontal = 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.text)
            Text("Couldn't load: $error", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
            OutlinedButton(onClick = { attempt++ }) { Text("Try again") }
        }
        else -> Column(Modifier.padding(horizontal = 48.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.text)
            // Same height as a shelf, so rows don't jump when posters arrive.
            Box(Modifier.height(POSTER_ROW_HEIGHT), contentAlignment = Alignment.CenterStart) {
                Text("Loading…", color = Palette.muted)
            }
        }
    }
}

@Composable
private fun CatalogCredit(app: KinemaApp) {
    val primary = app.catalog.primaryName
    val lists = app.catalog.listingSource(Listing.Trending)?.takeIf { it != primary }
    Text(
        "Catalog from $primary" + (lists?.let { "  ·  Trending and Top rated from $it" } ?: ""),
        style = MaterialTheme.typography.labelSmall,
        color = Palette.muted,
        modifier = Modifier.padding(horizontal = 48.dp),
    )
}

/** A bar for how far, the episode, and the time left, for a title with an unfinished playback. */
fun resumeInfo(library: LibraryData, title: TitleRef): PosterInfo {
    val r = library.resumePoint(title.id) ?: return PosterInfo()
    return PosterInfo(progress = r.fraction, badge = r.episodeLabel, caption = r.leftMs?.let(::timeLeft))
}

/**
 * Where a saved title stands, for the Watchlist tab: the unfinished episode and
 * time left, else the next episode (marked when it came out in the last two
 * weeks), else Watched or Not started. [detail] is null until it loads.
 */
fun watchlistInfo(library: LibraryData, title: TitleRef, detail: TitleDetail?, nowMs: Long): PosterInfo {
    val resume = library.resumePoint(title.id)
    val last = library.lastPlayed(title.id)
    if (title.kind == Kind.Movie) {
        return when {
            resume != null -> PosterInfo(progress = resume.fraction, caption = resume.leftMs?.let(::timeLeft))
            last?.watched == true -> PosterInfo(caption = "Watched")
            else -> PosterInfo(caption = "Not started")
        }
    }
    if (last == null) return PosterInfo(caption = "Not started")
    val at = detail?.let { continuePoint(it, library) }
    if (resume != null && (at == null || (at.season.toInt() == resume.season && at.episode.toInt() == resume.episode))) {
        val left = resume.leftMs?.let(::timeLeft)
        return PosterInfo(progress = resume.fraction, caption = listOfNotNull(resume.episodeLabel, left).joinToString(" · "))
    }
    if (at != null) {
        val released = detail?.episodes?.firstOrNull { it.season == at.season.toInt() && it.episode == at.episode.toInt() }?.released
        val fresh = releasedRecently(released, nowMs)
        return PosterInfo(
            badge = if (fresh) "New episode" else null,
            highlight = fresh,
            caption = "Next: ${episodeLabel(at.season.toInt(), at.episode.toInt())}",
        )
    }
    return PosterInfo(caption = if (detail != null) "Watched" else last.episodeLabel?.let { "Last: $it" })
}

private enum class LibraryView(val label: String, val kind: Kind?) { All("All", null), Movies("Movies", Kind.Movie), Shows("Shows", Kind.Series), History("History", null) }

/** Watchlist: titles the user saved, with where each one stands, and the watch history. */
@Composable
fun LibraryScreen(app: KinemaApp, open: (TitleRef) -> Unit, onBrowse: () -> Unit, listState: LazyListState) {
    val library by app.library.state.collectAsState()
    val saved = library.titles.map { it.title }
    if (saved.isEmpty() && library.history.isEmpty()) {
        Message(
            "Your watchlist is empty",
            "Open a title and press Watchlist to keep it here. What you watch is listed here too.",
            action = "Browse titles",
            onAction = onBrowse,
        )
        return
    }
    var view by rememberSaveable { mutableStateOf(if (saved.isEmpty()) LibraryView.History else LibraryView.All) }
    var confirmClear by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Show details give the next episode and its release date; usually cached.
    val details = remember { mutableStateMapOf<String, TitleDetail>() }
    val seriesIds = saved.filter { it.kind == Kind.Series }.map { it.id }
    LaunchedEffect(seriesIds) {
        for (t in saved) {
            if (t.kind != Kind.Series || t.id in details) continue
            runCatching { app.catalog.detail(t) }.getOrNull()?.let {
                details[t.id] = it
                app.library.adopt(t.id, it.ref)
            }
        }
    }
    val now = remember { System.currentTimeMillis() }
    // Up to 300 entries, each a date sum: worked out once, not each time focus moves.
    val days = remember(library.history, now) { library.history.groupBy { historyDay(it.at, now) }.toList() }
    val shown = saved.filter { view.kind == null || it.kind == view.kind }
    // History lines sit close together under their day; poster rows need the room.
    val gap = if (view == LibraryView.History) 2.dp else 20.dp
    // Down from the tab bar lands on the selected chip, not on a poster below the tab.
    val chipFocus = remember { LibraryView.entries.map { FocusRequester() } }
    // Back from a poster or a history line goes up to the chips first; Back there goes on to the tab bar.
    var inList by remember { mutableStateOf(false) }
    var onChips by remember { mutableStateOf(false) }
    // Back from a title lands on the poster or history line it was opened from.
    val target = LocalBackTarget.current
    val back = rememberBackFocus(if (view == LibraryView.History) HISTORY_LIST else WATCHLIST_GRID)
    if (back != null) LaunchedEffect(back) { focusBack(back) }
    BackHandler(enabled = inList && !onChips) {
        scope.launch {
            listState.scrollToItem(0)
            withFrameNanos { }
            runCatching { chipFocus[view.ordinal].requestFocus() }
        }
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
        modifier = Modifier
            .focusProperties {
                onEnter = {
                    if (requestedFocusDirection == FocusDirection.Down) runCatching { chipFocus[view.ordinal].requestFocus() }
                }
            }
            .focusGroup()
            .onFocusChanged { inList = it.hasFocus },
    ) {
        item(key = "filters") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.buttons),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 48.dp).onFocusChanged { onChips = it.hasFocus },
            ) {
                LibraryView.entries.forEach { v ->
                    if (v == LibraryView.History) Box(Modifier.padding(horizontal = 6.dp).size(width = 1.dp, height = 24.dp).background(Palette.hairline))
                    val label = if (v == LibraryView.History) v.label else "${v.label} · ${saved.count { v.kind == null || it.kind == v.kind }}"
                    FilterChip(selected = view == v, onClick = { view = v }, colors = chipColors(), scale = chipScale(), modifier = Modifier.focusRequester(chipFocus[v.ordinal])) { Text(label) }
                }
            }
        }
        if (view == LibraryView.History) {
            historyItems(library, days, open, back, target, onClear = { confirmClear = true })
            return@LazyColumn
        }
        if (shown.isEmpty()) {
            item(key = "none") {
                Text(
                    when (view) {
                        LibraryView.Movies -> "No movies in your watchlist yet."
                        LibraryView.Shows -> "No shows in your watchlist yet."
                        else -> "Your watchlist is empty. Open a title and press Watchlist to keep it here."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.muted,
                    modifier = Modifier.padding(horizontal = 48.dp),
                )
            }
        }
        items(shown.chunked(WATCHLIST_COLUMNS), key = { row -> row.first().id }, contentType = { "posters" }) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(horizontal = 48.dp)) {
                row.forEach { t ->
                    PosterCard(
                        t,
                        onClick = { target?.note(WATCHLIST_GRID, t.id); open(t) },
                        modifier = Modifier.backFocus(back, t.id),
                        info = watchlistInfo(library, t, details[t.id], now),
                    )
                }
            }
        }
    }
    if (confirmClear) {
        ConfirmDialog(
            icon = R.drawable.ic_close,
            title = "Clear watch history?",
            body = "The list is emptied. Where you are in each title, and what is marked watched, stay.",
            first = "Cancel",
            onFirst = { confirmClear = false },
            second = "Clear history",
            onSecond = {
                confirmClear = false
                app.library.clearHistory()
                // The button is gone with the list: keep focus on the History chip.
                scope.launch {
                    withFrameNanos { }
                    runCatching { chipFocus[LibraryView.History.ordinal].requestFocus() }
                }
            },
            onDismiss = { confirmClear = false },
        )
    }
}

/** The watch history under its day headings, newest first, with Clear at the top. */
private fun androidx.compose.foundation.lazy.LazyListScope.historyItems(
    library: LibraryData,
    days: List<Pair<String, List<HistoryEntry>>>,
    open: (TitleRef) -> Unit,
    back: BackFocus?,
    target: BackTarget?,
    onClear: () -> Unit,
) {
    if (library.history.isEmpty()) {
        item(key = "history-none") {
            Text(
                "Nothing watched yet. Titles you play are listed here with the day and time.",
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.muted,
                modifier = Modifier.padding(start = 48.dp, top = 18.dp),
            )
        }
        return
    }
    item(key = "history-clear") {
        OutlinedButton(onClick = onClear, modifier = Modifier.padding(start = 48.dp, top = 18.dp)) { Text("Clear history") }
    }
    days.forEach { (day, entries) ->
        item(key = "day-$day", contentType = "day") {
            Text(day, style = MaterialTheme.typography.titleMedium, color = Palette.text, modifier = Modifier.padding(start = 48.dp, top = 24.dp, bottom = 6.dp))
        }
        items(entries, key = { historyKey(it) }, contentType = { "history" }) { e ->
            val key = historyKey(e)
            HistoryRow(e, library, onOpen = { target?.note(HISTORY_LIST, key); open(e.title) }, modifier = Modifier.backFocus(back, key))
        }
    }
}

/** One history line: a small poster, the name and episode, where it stands, and the time. */
@Composable
private fun HistoryRow(e: HistoryEntry, library: LibraryData, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    androidx.tv.material3.ListItem(
        selected = false,
        onClick = onOpen,
        modifier = modifier.padding(horizontal = 40.dp).widthIn(max = 760.dp),
        leadingContent = {
            Box(Modifier.size(width = 40.dp, height = 60.dp).background(Palette.surfaceHigh, RoundedCornerShape(4.dp))) {
                if (e.title.poster != null) {
                    coil3.compose.AsyncImage(
                        model = e.title.poster,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)),
                    )
                }
            }
        },
        headlineContent = { Text(e.title.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        supportingContent = {
            val line = listOfNotNull(episodeLabel(e.season, e.episode), library.historyStatus(e)).joinToString(" · ")
            if (line.isNotEmpty()) Text(line)
        },
        trailingContent = { Text(historyTime(e.at), style = MaterialTheme.typography.labelMedium) },
    )
}

private const val WATCHLIST_COLUMNS = 6

private fun historyKey(e: HistoryEntry) = "h-${e.title.id}:${e.season}:${e.episode}"

/** Names for [BackTarget] of the rows that aren't a [Shelf]. */
private const val CATEGORY_ROW = "categories"
private const val WATCHLIST_GRID = "watchlist"
private const val HISTORY_LIST = "history"

/** The lazy content type of a row of posters on Home, Shows and Movies. */
private const val SHELF = "shelf"
private const val WIDE = "wide"
private const val RANKED = "ranked"
private const val SPOTLIGHT_MAX = 10

/** A catalog list for Home, from the cache on the first frame when it can; null until loaded or when [active] is false. */
@Composable
private fun rememberListing(app: KinemaApp, kind: Kind, listing: Listing, active: Boolean): List<TitleRef>? {
    val prefs by app.settings.state.collectAsState()
    var items by remember(prefs.providers, active) { mutableStateOf(if (active) app.catalog.cachedListing(kind, listing) else null) }
    LaunchedEffect(prefs.providers, active) {
        if (!active || items != null) return@LaunchedEffect
        items = try { app.catalog.listing(kind, listing) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
    }
    return items
}
