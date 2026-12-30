package com.yeshandev.kinematv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import coil3.compose.AsyncImage
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.FilterChip
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.yeshandev.kinematv.KinemaApp
import com.yeshandev.kinematv.model.Category
import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.Page
import com.yeshandev.kinematv.model.Sort
import com.yeshandev.kinematv.model.TitleRef
import kotlinx.coroutines.CancellationException

/**
 * A category to open: a still from its most popular title with its name over a dark foot,
 * or its name on a grey tile until the still is there (or when the list has none).
 */
@Composable
fun CategoryTile(category: Category, onClick: () -> Unit, modifier: Modifier = Modifier, art: String? = null, height: Dp = CATEGORY_TILE_HEIGHT) {
    Card(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
        scale = CardDefaults.scale(focusedScale = 1.06f),
        colors = CardDefaults.colors(containerColor = Palette.surface, focusedContainerColor = Palette.surface),
        border = CardDefaults.border(
            focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Palette.focus), shape = RoundedCornerShape(10.dp)),
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            if (art != null) {
                AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Palette.background.copy(alpha = 0.88f))))
            }
            Text(
                category.label,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}

/** A still for each category's tile, from the top of its own list, never the same one twice. Loaded one at a time, in order. */
@Composable
fun rememberCategoryArt(app: KinemaApp, categories: List<Category>): Map<String, String> {
    val art = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(categories) {
        for (c in categories) {
            if (c.key in art) continue
            app.catalog.categoryArt(c, art.values.toSet())?.let { art[c.key] = it }
        }
    }
    return art
}

/** A category tile's size on Home: 16:9, like the stills on it. */
val CATEGORY_TILE_WIDTH = 192.dp
val CATEGORY_TILE_HEIGHT = 108.dp

/** "Crime shows", "Keanu Reeves movies": what a page or suggestion of a category lists. */
fun categoryTitle(category: Category, kind: Kind): String = "${category.label} ${if (kind == Kind.Movie) "movies" else "shows"}"

/**
 * One category as a grid: Shows or Movies, an order when the provider has more
 * than one, and more titles as you go down.
 */
@Composable
fun CategoryScreen(app: KinemaApp, category: Category, firstKind: Kind?, open: (TitleRef) -> Unit) {
    val prefs by app.settings.state.collectAsState()
    val library by app.library.state.collectAsState()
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
    // Back from anywhere in the grid goes to the filters: the chosen Movies/Shows chip, else the chosen order.
    val filterFocus = remember { FocusRequester() }
    val hasFilters = kinds.size > 1 || sorts.size > 1
    var inGrid by remember { mutableStateOf(false) }
    BackHandler(enabled = inGrid && hasFilters) { runCatching { filterFocus.requestFocus() } }

    Column(Modifier.fillMaxSize().padding(top = 24.dp)) {
        Text(
            category.label,
            style = MaterialTheme.typography.headlineSmall,
            color = Palette.text,
            modifier = Modifier.padding(horizontal = 48.dp),
        )
        if (hasFilters) {
            Row(
                Modifier.padding(start = 48.dp, end = 48.dp, top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(Spacing.buttons),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (kinds.size > 1) kinds.forEach { option ->
                    FilterChip(
                        selected = option == k,
                        onClick = { kind = option },
                        colors = chipColors(),
                        scale = chipScale(),
                        modifier = if (option == k) Modifier.focusRequester(filterFocus) else Modifier,
                    ) {
                        Text(if (option == Kind.Movie) "Movies" else "Shows")
                    }
                }
                if (kinds.size > 1 && sorts.size > 1) {
                    Box(Modifier.width(1.dp).height(24.dp).background(Palette.outline))
                }
                if (sorts.size > 1) sorts.forEach { option ->
                    FilterChip(
                        selected = option == sort,
                        onClick = { chosenSort = option },
                        colors = chipColors(),
                        scale = chipScale(),
                        modifier = if (option == sort && kinds.size <= 1) Modifier.focusRequester(filterFocus) else Modifier,
                    ) {
                        Text(option.label)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        // Each kind and order keeps its own scroll position and pages.
        Box(Modifier.onFocusChanged { inGrid = it.hasFocus }) {
            key(k, sort) {
                TitleGrid(
                    cached = { app.catalog.cachedPage(category, k, sort, it) },
                    load = { app.catalog.browse(category, k, sort, it) },
                    failed = "Couldn't load ${categoryTitle(category, k).lowercase()}",
                    empty = "Try ${if (k == Kind.Movie) "Shows" else "Movies"} or another order.",
                    onOpen = open,
                    info = { resumeInfo(library, it) },
                )
            }
        }
    }
}

/**
 * Titles as a grid that loads the next page as you near the end. Focus goes to
 * the title just come back from; when the page opens, to the first one, unless
 * [takeFocus] is false (a filter just changed: focus stays on it).
 */
@Composable
internal fun TitleGrid(
    cached: (Int) -> Page?,
    load: suspend (Int) -> Page,
    failed: String,
    empty: String,
    onOpen: (TitleRef) -> Unit,
    info: (TitleRef) -> PosterInfo,
    takeFocus: Boolean = true,
    onFocused: () -> Unit = {},
    onTotal: (Int?) -> Unit = {},
    /** A button for the empty page, such as Clear filters. */
    emptyAction: Pair<String, () -> Unit>? = null,
) {
    // Pages wanted so far; saved, so coming back has every one of them on the first frame (from
    // the cache) and keeps the place.
    var wanted by rememberSaveable { mutableIntStateOf(1) }
    val kept = remember { (1..wanted).asSequence().map(cached).takeWhile { it != null }.filterNotNull().toList() }
    var items by remember { mutableStateOf(kept.takeIf { it.isNotEmpty() }?.flatMap { it.items }?.distinctBy { it.id }) }
    var loaded by remember { mutableIntStateOf(kept.size) }
    var more by remember { mutableStateOf(kept.lastOrNull()?.let { it.more && it.items.isNotEmpty() } ?: true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { kept.firstOrNull()?.let { onTotal(it.total) } }
    LaunchedEffect(wanted, attempt) {
        error = null
        while (loaded < wanted && more) {
            val page = try {
                load(loaded + 1)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Couldn't load this page."
                return@LaunchedEffect
            }
            if (loaded == 0) onTotal(page.total)
            items = (items.orEmpty() + page.items).distinctBy { it.id }
            more = page.more && page.items.isNotEmpty()
            loaded++
        }
    }

    val list = items
    val grid = rememberLazyGridState()
    val current by rememberUpdatedState(list)
    val canLoad by rememberUpdatedState(more && error == null)
    // Near the end, the next page.
    LaunchedEffect(grid) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            val size = current?.size ?: return@collect
            if (canLoad && last >= size - COLUMNS * 2) wanted = maxOf(wanted, loaded + 1)
        }
    }
    val target = LocalBackTarget.current
    // The title opened may be on a page that has yet to load.
    val back = rememberBackFocus(TITLE_GRID, { list.orEmpty().map { it.id } }, complete = loaded >= wanted || !more || error != null) { grid.show(it) }
    // When the page opens, the first title.
    val firstFocus = remember { FocusRequester() }
    var focused by rememberSaveable { mutableStateOf(!takeFocus) }
    LaunchedEffect(list != null) {
        if (list.isNullOrEmpty() || focused) return@LaunchedEffect
        withFrameNanos { }
        firstFocus.requestWhenComposed()
        focused = true
        onFocused()
    }

    when {
        list == null && error != null -> Message(failed, error, "Try again", { attempt++ }, takeFocus = takeFocus)
        list == null -> Loading("Loading…")
        list.isEmpty() -> Message("Nothing here yet", empty, emptyAction?.first, emptyAction?.second, takeFocus = takeFocus)
        else -> LazyVerticalGrid(
            columns = GridCells.Fixed(COLUMNS),
            state = grid,
            contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 8.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            // Back from the keyboard row or the chips lands on the poster left last.
            modifier = Modifier.fillMaxSize().focusRestorer(),
        ) {
            itemsIndexed(list, key = { _, title -> title.id }) { index, title ->
                PosterCard(
                    title,
                    onClick = { target?.note(TITLE_GRID, title.id, index); onOpen(title) },
                    modifier = (if (index == 0) Modifier.focusRequester(firstFocus) else Modifier).backFocus(back, title.id),
                    info = info(title),
                )
            }
            if (error != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Message("Couldn't load more", error, "Try again", { attempt++ })
                }
            } else if (more) {
                item(span = { GridItemSpan(maxLineSpan) }) { Loading("Loading more…", Modifier.fillMaxWidth()) }
            }
        }
    }
}

private const val COLUMNS = 6

/** The grid's name in a [BackTarget]. */
private const val TITLE_GRID = "grid"
