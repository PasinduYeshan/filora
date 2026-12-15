package com.yeshandev.kinematv.phone.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.yeshandev.kinematv.data.historyTitles
import com.yeshandev.kinematv.data.genreRows
import com.yeshandev.kinematv.model.Category
import com.yeshandev.kinematv.model.Filters
import com.yeshandev.kinematv.model.Genre
import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.Listing
import com.yeshandev.kinematv.model.MinRating
import com.yeshandev.kinematv.model.Origin
import com.yeshandev.kinematv.model.Sort
import com.yeshandev.kinematv.model.TitleDetail
import com.yeshandev.kinematv.model.TitleRef
import com.yeshandev.kinematv.model.Years
import com.yeshandev.kinematv.phone.PhoneApp
import com.yeshandev.kinematv.phone.R
import java.text.NumberFormat

/** Home: what you were watching, the categories, then rows from the catalog and from your taste. */
@Composable
fun HomeScreen(app: PhoneApp, open: (TitleRef) -> Unit, openCategory: (Category, Kind?) -> Unit, listState: LazyListState) {
    val library by app.library.state.collectAsState()
    val continuing = remember(library) { app.library.continueWatching(library) }
    val prefs by app.settings.state.collectAsState()
    val tmdbRefused by app.catalog.tmdbRefused.collectAsState()
    val trending = remember(prefs.providers, tmdbRefused) { app.catalog.listingSource(Listing.Trending) != null }
    val topRated = remember(prefs.providers, tmdbRefused) { app.catalog.listingSource(Listing.TopRated) != null }
    val extras = remember(prefs.providers, tmdbRefused) { app.catalog.extrasActive }
    val categories = remember(prefs.providers) { app.catalog.categories() }
    val watched = remember(library.history) { library.historyTitles() }
    val lastWatched = watched.firstOrNull()
    val genreRows = remember(library.history, library.genres) { library.genreRows() }
    var popularShows by remember { mutableStateOf(app.catalog.cachedRow(Kind.Series)?.map { it.id }?.toSet().orEmpty()) }
    var popularMovies by remember { mutableStateOf(app.catalog.cachedRow(Kind.Movie)?.map { it.id }?.toSet().orEmpty()) }
    val popularIds: (Kind) -> Set<String> = { if (it == Kind.Movie) popularMovies else popularShows }
    LaunchedEffect(watched.map { it.id }) {
        // Genres of titles played before they were kept: one light request each, once.
        watched.filter { it.id !in app.library.state.value.genres }.forEach { ref ->
            val genres = quietly { app.catalog.genresOf(ref) } ?: return@forEach
            app.library.noteGenres(ref.id, genres)
        }
    }
    var removing by remember { mutableStateOf<TitleRef?>(null) }

    LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(Spacing.section), modifier = Modifier.fillMaxSize()) {
        if (continuing.isNotEmpty()) {
            item(key = "continue") {
                Shelf("Continue watching", continuing, open, info = { resumeInfo(library, it) }, onLongPress = { removing = it })
            }
        }
        if (categories.isNotEmpty()) item(key = "categories") { CategoryChips(categories) { openCategory(it, null) } }
        if (trending) {
            item(key = "trending-series") { CatalogShelf(app, "Trending shows", Kind.Series, null, open, listing = Listing.Trending) }
            item(key = "trending-movies") { CatalogShelf(app, "Trending movies", Kind.Movie, null, open, listing = Listing.Trending) }
        }
        if (lastWatched != null && extras) item(key = "because-${lastWatched.id}") { SimilarShelf(app, lastWatched, open) }
        item(key = "series") { CatalogShelf(app, "Popular shows", Kind.Series, null, open, onLoaded = { l -> popularShows = l.map { it.id }.toSet() }) }
        genreRows.getOrNull(0)?.let { row -> item(key = "taste-${row.genre}-${row.kind}") { CatalogShelf(app, row.title, row.kind, row.genre, open, exclude = popularIds(row.kind)) } }
        item(key = "movies") { CatalogShelf(app, "Popular movies", Kind.Movie, null, open, onLoaded = { l -> popularMovies = l.map { it.id }.toSet() }) }
        genreRows.getOrNull(1)?.let { row -> item(key = "taste-${row.genre}-${row.kind}") { CatalogShelf(app, row.title, row.kind, row.genre, open, exclude = popularIds(row.kind)) } }
        if (topRated) {
            item(key = "top-series") { CatalogShelf(app, "Top rated shows", Kind.Series, null, open, listing = Listing.TopRated) }
            item(key = "top-movies") { CatalogShelf(app, "Top rated movies", Kind.Movie, null, open, listing = Listing.TopRated) }
        }
        item(key = "credit") { CatalogCredit(app) }
    }
    removing?.let { title ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${title.name}?") },
            text = { Text("It leaves Continue watching but keeps its place and watched episodes. Playing it brings it back.") },
            confirmButton = { TextButton(onClick = { app.library.hideFromContinue(title.id); removing = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Keep it") } },
        )
    }
}

/** Every category as a chip in one sideways row. */
@Composable
private fun CategoryChips(categories: List<Category>, open: (Category) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = Spacing.page), horizontalArrangement = Arrangement.spacedBy(Spacing.buttons)) {
        items(categories, key = { it.key }) { c ->
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(tint(c))
                    .clickable { open(c) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(c.label, style = MaterialTheme.typography.labelLarge, color = Palette.text)
            }
        }
    }
}

private val TILE_TINTS = listOf(Color(0xFF3A2C2F), Color(0xFF2B3345), Color(0xFF3A3526), Color(0xFF283A33), Color(0xFF332B45))
private fun tint(category: Category): Color = TILE_TINTS[Math.floorMod(category.key.hashCode(), TILE_TINTS.size)]

@Composable
private fun SimilarShelf(app: PhoneApp, title: TitleRef, open: (TitleRef) -> Unit) {
    val library by app.library.state.collectAsState()
    var items by remember(title.id) { mutableStateOf<List<TitleRef>?>(null) }
    LaunchedEffect(title.id) { items = quietly { app.catalog.similar(title) }.orEmpty() }
    val list = items?.filter { it.id != title.id && library.titles.none { s -> s.title.id == it.id } }
    if (!list.isNullOrEmpty()) Shelf("Because you watched ${title.name}", list, open, info = { resumeInfo(library, it) })
}

@Composable
private fun CatalogCredit(app: PhoneApp) {
    val primary = app.catalog.primaryName
    val lists = app.catalog.listingSource(Listing.Trending)?.takeIf { it != primary }
    Text(
        "Catalog from $primary" + (lists?.let { " · Trending and Top rated from $it" } ?: ""),
        style = MaterialTheme.typography.labelSmall,
        color = Palette.muted,
        modifier = Modifier.padding(horizontal = Spacing.page),
    )
}

/** Movies or Shows: the filters, then popular, trending and top rated titles and one row per genre. */
@Composable
fun BrowseScreen(app: PhoneApp, kind: Kind, open: (TitleRef) -> Unit, listState: LazyListState) {
    val noun = if (kind == Kind.Movie) "movies" else "shows"
    val genres = remember(kind) { Genre.rows(kind) }
    val prefs by app.settings.state.collectAsState()
    val tmdbRefused by app.catalog.tmdbRefused.collectAsState()
    val library by app.library.state.collectAsState()
    val trending = remember(prefs.providers, tmdbRefused) { app.catalog.listingSource(Listing.Trending) != null }
    val topRated = remember(prefs.providers, tmdbRefused) { app.catalog.listingSource(Listing.TopRated) != null }
    var popularIds by remember(kind) { mutableStateOf(app.catalog.cachedRow(kind)?.map { it.id }?.toSet().orEmpty()) }

    var filtersKey by rememberSaveable(kind) { mutableStateOf(Filters().key) }
    val filters = Filters.parse(filtersKey) ?: Filters()
    var chosenSort by rememberSaveable(kind) { mutableStateOf<Sort?>(null) }
    val sorts = remember(kind, filters, prefs.providers, tmdbRefused) { app.catalog.findSorts(kind, filters) }
    val sort = chosenSort?.takeIf { it in sorts } ?: sorts.firstOrNull()
    val filtering = !filters.isEmpty || chosenSort != null
    var total by remember { mutableStateOf<Int?>(null) }
    fun change(f: Filters) { filtersKey = f.key; total = null }
    fun clear() { chosenSort = null; change(Filters()) }

    val bar = @Composable {
        FilterBar(app, kind, filters, sorts, sort, onFilters = ::change, onSort = { chosenSort = it; total = null }, clearable = filtering, onClear = ::clear)
    }
    if (!filtering) {
        LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(Spacing.section), modifier = Modifier.fillMaxSize()) {
            item(key = "filters") { bar() }
            item(key = "popular") { CatalogShelf(app, "Popular $noun", kind, null, open, onLoaded = { list -> popularIds = list.map { it.id }.toSet() }) }
            if (trending) item(key = "trending") { CatalogShelf(app, "Trending $noun", kind, null, open, listing = Listing.Trending) }
            if (topRated) item(key = "top") { CatalogShelf(app, "Top rated $noun", kind, null, open, listing = Listing.TopRated) }
            items(genres, key = { it.name }) { genre -> CatalogShelf(app, genre.label, kind, genre, open, exclude = popularIds) }
            item(key = "credit") { CatalogCredit(app) }
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        bar()
        val count = total?.let { "${NumberFormat.getIntegerInstance().format(minOf(it, 10_000))}${if (it > 10_000) "+" else ""} $noun" }
        val summary = listOfNotNull(filters.summary.takeIf { !filters.isEmpty }, sort?.label?.takeIf { chosenSort != null }, count).joinToString(" · ")
        Text(summary, style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(horizontal = Spacing.page, vertical = 8.dp))
        if (sort == null) {
            val why = filters.genre?.takeIf { it !in app.catalog.genres(kind) }?.let { "There is no ${it.label} genre for $noun here." }
                ?: "These filters need TMDB. Add a TMDB key in Settings."
            Message("Nothing to show", why, "Clear filters", ::clear)
        } else {
            key(kind, filtersKey, sort) {
                TitleGrid(
                    cached = { app.catalog.cachedFind(kind, filters, sort, it) },
                    load = { app.catalog.find(kind, filters, sort, it) },
                    failed = "Couldn't load $noun",
                    empty = "No $noun match these filters.",
                    onOpen = open,
                    info = { t -> resumeInfo(library, t) },
                    onTotal = { total = it },
                )
            }
        }
    }
}

private enum class Facet(val title: String) { Genre("Genre"), Year("Year"), Rating("Rating"), Language("Language"), Sort("Sort") }
private class Choice(val label: String, val selected: Boolean, val pick: () -> Unit)

/**
 * The filters in a row that scrolls sideways: Genre, and with TMDB Year, Rating and
 * Language, Sort when there is a choice, and Clear when something is set. A chip opens
 * its choices in a sheet from the bottom.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterBar(
    app: PhoneApp,
    kind: Kind,
    filters: Filters,
    sorts: List<Sort>,
    sort: Sort?,
    onFilters: (Filters) -> Unit,
    onSort: (Sort) -> Unit,
    clearable: Boolean,
    onClear: () -> Unit,
) {
    val prefs by app.settings.state.collectAsState()
    val tmdbRefused by app.catalog.tmdbRefused.collectAsState()
    val full = remember(prefs.providers, tmdbRefused) { app.catalog.filtersActive }
    val genres = remember(kind, prefs.providers) { app.catalog.genres(kind) }
    var panel by remember { mutableStateOf<Facet?>(null) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.page),
        horizontalArrangement = Arrangement.spacedBy(Spacing.buttons),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FacetChip("Genre", filters.genre?.label, onClick = { panel = Facet.Genre })
        if (full) {
            FacetChip("Year", filters.years.takeIf { it != Years.All }?.label, onClick = { panel = Facet.Year })
            FacetChip("Rating", filters.rating.takeIf { it != MinRating.All }?.label, onClick = { panel = Facet.Rating })
            FacetChip("Language", filters.origin.takeIf { it != Origin.All }?.label, onClick = { panel = Facet.Language })
        }
        if (sorts.size > 1 && sort != null) FacetChip("Sort", sort.label.takeIf { sort != sorts.first() }, onClick = { panel = Facet.Sort })
        if (clearable) TextButton(onClick = onClear) { Text("Clear") }
    }
    val groups: List<Pair<String?, List<Choice>>> = when (panel) {
        Facet.Genre -> listOf(null to (listOf(Choice("Any", filters.genre == null) { onFilters(filters.copy(genre = null)) }) +
            genres.map { g -> Choice(g.label, filters.genre == g) { onFilters(filters.copy(genre = g)) } }))
        Facet.Year -> listOf(null to Years.entries.map { y -> Choice(y.label, filters.years == y) { onFilters(filters.copy(years = y)) } })
        Facet.Rating -> listOf(null to MinRating.entries.map { r -> Choice(r.label, filters.rating == r) { onFilters(filters.copy(rating = r)) } })
        Facet.Language -> listOf(
            null to listOf(Choice("Any", filters.origin == Origin.All) { onFilters(filters.copy(origin = Origin.All)) }),
            "Language" to Origin.languages.map { o -> Choice(o.label, filters.origin == o) { onFilters(filters.copy(origin = o)) } },
            "Made in" to Origin.countries.map { o -> Choice(o.label, filters.origin == o) { onFilters(filters.copy(origin = o)) } },
        )
        Facet.Sort -> listOf(null to sorts.map { o -> Choice(o.label, o == sort) { onSort(o) } })
        null -> emptyList()
    }
    panel?.let { facet -> ChoiceSheet(facet.title, groups, onDismiss = { panel = null }) }
}

/** A filter and its value ("Year · 2010s"), filled when set. */
@Composable
private fun FacetChip(label: String, value: String?, onClick: () -> Unit) {
    FilterChip(
        selected = value != null,
        onClick = onClick,
        label = { Text(if (value != null) "$label · $value" else label) },
        trailingIcon = { AppIcon(R.drawable.ic_chevron_down, contentDescription = null, size = 16.dp) },
        modifier = Modifier.heightIn(min = 40.dp),
    )
}

/** Choices in a sheet from the bottom; picking one closes it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceSheet(title: String, groups: List<Pair<String?, List<Choice>>>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.surface) {
        LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item { Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.text, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) }
            groups.forEach { (heading, choices) ->
                if (heading != null) item {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Palette.outline)
                    Text(heading, style = MaterialTheme.typography.labelMedium, color = Palette.muted, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
                }
                items(choices, key = { "${heading}-${it.label}" }) { c -> ChoiceRow(c.label, c.selected) { c.pick(); onDismiss() } }
            }
        }
    }
}

@Composable
fun ChoiceRow(label: String, selected: Boolean, detail: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = if (selected) Palette.accentHigh else Palette.text, style = MaterialTheme.typography.bodyLarge)
            detail?.let { Text(it, color = Palette.muted, style = MaterialTheme.typography.bodySmall) }
        }
        if (selected) AppIcon(R.drawable.ic_check, contentDescription = "Selected", tint = Palette.accentHigh)
        else Spacer(Modifier.width(22.dp))
    }
}

/** A category's page: its titles in a grid, as Movies or Shows, in the order picked. */
@Composable
fun CategoryScreen(app: PhoneApp, category: Category, firstKind: Kind?, open: (TitleRef) -> Unit) {
    val prefs by app.settings.state.collectAsState()
    val library by app.library.state.collectAsState()
    val start = remember(category) { Filters.of(category) }
    // A genre or region narrows further with the filters (TMDB); a person's page lists their titles.
    if (start != null) {
        FindPage(app, start, firstKind, open)
        return
    }
    val kinds = remember(category, prefs.providers) { app.catalog.kinds(category) }
    var kind by rememberSaveable { mutableStateOf(firstKind?.takeIf { it in kinds } ?: kinds.firstOrNull()) }
    val k = kind?.takeIf { it in kinds } ?: kinds.firstOrNull()
    if (k == null) {
        Message("Nothing to show", "${category.label} needs TMDB. Add a TMDB key in Settings.")
        return
    }
    val sorts = remember(category, k, prefs.providers) { app.catalog.sorts(category, k) }
    var chosenSort by rememberSaveable { mutableStateOf(Sort.Popular) }
    val sort = chosenSort.takeIf { it in sorts } ?: sorts.first()
    Column(Modifier.fillMaxSize()) {
        if (kinds.size > 1) KindSwitch(kinds, k) { kind = it }
        if (sorts.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.page, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(Spacing.buttons)) {
                sorts.forEach { option -> FilterChip(selected = option == sort, onClick = { chosenSort = option }, label = { Text(option.label) }) }
            }
        }
        Spacer(Modifier.height(4.dp))
        key(k, sort) {
            TitleGrid(
                cached = { app.catalog.cachedPage(category, k, sort, it) },
                load = { app.catalog.browse(category, k, sort, it) },
                failed = "Couldn't load these titles",
                empty = "Try ${if (k == Kind.Movie) "Shows" else "Movies"} or another order.",
                onOpen = open,
                info = { resumeInfo(library, it) },
            )
        }
    }
}

/** Movies or Shows, side by side. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KindSwitch(kinds: List<Kind>, kind: Kind, onPick: (Kind) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = Spacing.page, vertical = 4.dp)) {
        kinds.forEachIndexed { i, option ->
            SegmentedButton(
                selected = option == kind,
                onClick = { onPick(option) },
                shape = SegmentedButtonDefaults.itemShape(i, kinds.size),
            ) { Text(if (option == Kind.Movie) "Movies" else "Shows") }
        }
    }
}

/** A genre or region, narrowed with the filters. */
@Composable
private fun FindPage(app: PhoneApp, start: Filters, firstKind: Kind?, open: (TitleRef) -> Unit) {
    val prefs by app.settings.state.collectAsState()
    val library by app.library.state.collectAsState()
    var filtersKey by rememberSaveable { mutableStateOf(start.key) }
    val filters = Filters.parse(filtersKey) ?: start
    var kind by rememberSaveable { mutableStateOf(firstKind ?: Kind.Movie) }
    val genres = remember(kind, prefs.providers) { app.catalog.genres(kind) }
    val sorts = remember(kind, filters, prefs.providers) { app.catalog.findSorts(kind, filters) }
    var chosenSort by rememberSaveable { mutableStateOf<Sort?>(null) }
    val sort = chosenSort?.takeIf { it in sorts } ?: sorts.firstOrNull()
    var total by remember { mutableStateOf<Int?>(null) }
    fun change(f: Filters) { filtersKey = f.key; total = null }
    val noun = if (kind == Kind.Movie) "movies" else "shows"
    Column(Modifier.fillMaxSize()) {
        KindSwitch(listOf(Kind.Movie, Kind.Series), kind) { kind = it; total = null }
        FilterBar(app, kind, filters, sorts, sort, onFilters = ::change, onSort = { chosenSort = it; total = null }, clearable = !filters.isEmpty, onClear = { change(Filters()) })
        val count = total?.let { "${NumberFormat.getIntegerInstance().format(minOf(it, 10_000))}${if (it > 10_000) "+" else ""} $noun" }
        Text(listOfNotNull(filters.summary, count).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(horizontal = Spacing.page, vertical = 8.dp))
        if (sort == null) {
            val why = filters.genre?.takeIf { it !in genres }?.let { "There is no ${it.label} genre for $noun here." }
                ?: "These filters need TMDB. Add a TMDB key in Settings."
            Message("Nothing to show", why)
        } else {
            key(kind, filtersKey, sort) {
                TitleGrid(
                    cached = { app.catalog.cachedFind(kind, filters, sort, it) },
                    load = { app.catalog.find(kind, filters, sort, it) },
                    failed = "Couldn't load $noun",
                    empty = "No $noun match these filters.",
                    onOpen = open,
                    info = { t -> resumeInfo(library, t) },
                    onTotal = { total = it },
                )
            }
        }
    }
}

private enum class LibraryView(val label: String, val kind: Kind?) { All("All", null), Movies("Movies", Kind.Movie), Shows("Shows", Kind.Series) }

/** Watchlist: the titles you saved, with where each one stands. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WatchlistScreen(app: PhoneApp, open: (TitleRef) -> Unit, onBrowse: () -> Unit) {
    val library by app.library.state.collectAsState()
    var view by rememberSaveable { mutableStateOf(LibraryView.All) }
    val titles = remember(library, view) { app.library.titles(view.kind) }
    // Shows need their episode lists to say what's next; they load in the background.
    val details = remember { mutableStateMapOf<String, TitleDetail>() }
    LaunchedEffect(titles.map { it.id }) {
        titles.filter { it.kind == Kind.Series && it.id !in details }.forEach { t ->
            quietly { app.catalog.detail(t) }?.let { details[t.id] = it }
        }
    }
    val now = remember { System.currentTimeMillis() }
    if (library.titles.isEmpty()) {
        Message("Your watchlist is empty", "Tap Watchlist on a title's page to keep it here.", action = "Browse", onAction = onBrowse)
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = Spacing.page, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(Spacing.buttons)) {
            LibraryView.entries.forEach { v -> FilterChip(selected = v == view, onClick = { view = v }, label = { Text(v.label) }) }
        }
        if (titles.isEmpty()) {
            Message("No ${view.label.lowercase()} here yet")
        } else {
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(minSize = 104.dp),
                contentPadding = PaddingValues(Spacing.page),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(titles.size, key = { titles[it].id }) { i ->
                    val t = titles[i]
                    PosterCard(t, onClick = { open(t) }, info = watchlistInfo(library, t, details[t.id], now))
                }
            }
        }
    }
}
