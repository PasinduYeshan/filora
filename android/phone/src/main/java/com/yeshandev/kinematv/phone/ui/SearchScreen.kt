package com.yeshandev.kinematv.phone.ui

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.yeshandev.kinematv.data.Suggestion
import com.yeshandev.kinematv.data.mergeResults
import com.yeshandev.kinematv.data.suggestions
import com.yeshandev.kinematv.model.Category
import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.TitleRef
import com.yeshandev.kinematv.phone.PhoneApp
import com.yeshandev.kinematv.phone.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Waits this long after the last letter before asking the catalog. */
private const val TYPING_PAUSE_MS = 350L

/** Search: a box at the top, suggestions as you type, then the titles that match. */
@Composable
fun SearchScreen(app: PhoneApp, open: (TitleRef) -> Unit, openCategory: (Category, Kind?) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val text = query.trim()
    val searching = text.length >= 2
    var results by remember { mutableStateOf(app.catalog.cachedSearch(text)) }
    var people by remember { mutableStateOf(app.catalog.cachedPeople(text).orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf<Kind?>(null) }
    var attempt by remember { mutableStateOf(0) }
    val recent by app.recentSearches.state.collectAsState()
    val prefs by app.settings.state.collectAsState()
    val categories = remember(prefs.providers) { app.catalog.categories().filter { it != Category.All } }
    val categoryArt = rememberCategoryArt(app, categories)
    val kinds = remember(categories) { categories.associateWith { app.catalog.kinds(it) } }
    val keyboard = LocalSoftwareKeyboardController.current
    val box = remember { FocusRequester() }
    // The keyboard comes up when Search is first opened, not on coming back to it from a page or another tab.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) runCatching { box.requestFocus() }
        opened = true
    }
    val grid = rememberLazyGridState()
    OnTabTap { grid.animateScrollToItem(0) }

    LaunchedEffect(text, prefs.providers, attempt) {
        if (!searching) {
            results = null
            people = emptyList()
            error = null
            return@LaunchedEffect
        }
        app.catalog.cachedSearch(text)?.let { results = it; error = null } ?: delay(TYPING_PAUSE_MS)
        coroutineScope {
            launch { people = quietly { app.catalog.people(text) }.orEmpty() }
            if (app.catalog.cachedSearch(text) == null) {
                busy = true
                try {
                    results = app.catalog.search(text)
                    error = null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Not the last search's titles under this one's words.
                    results = null
                    error = e.message ?: "Search failed."
                } finally {
                    busy = false
                }
            }
        }
    }

    val merged = remember(results, text) { results?.let { mergeResults(it.first, it.second, text) } }
    val shown = remember(merged, filter) { merged?.filter { filter == null || it.kind == filter } }
    val list = remember(text, recent, kinds, merged, people) { suggestions(text, recent, kinds, merged.orEmpty(), people) }
    // A search that led somewhere is kept, so it is one tap next time.
    val keep = { if (searching) app.recentSearches.add(text) }
    val pick: (Suggestion) -> Unit = { s ->
        when (s) {
            is Suggestion.Recent -> query = s.text
            is Suggestion.OfCategory -> { keep(); openCategory(s.category, s.kind) }
            is Suggestion.Person -> { keep(); openCategory(s.person, null) }
            is Suggestion.Title -> { keep(); open(s.ref) }
        }
    }

    LazyVerticalGrid(
        state = grid,
        columns = GridCells.Adaptive(minSize = 104.dp),
        contentPadding = PaddingValues(start = Spacing.page, end = Spacing.page, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize().imePadding(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "box") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(100) },
                placeholder = { Text("Titles, people, genres") },
                leadingIcon = { AppIcon(R.drawable.ic_search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    { IconButton(onClick = { query = ""; runCatching { box.requestFocus() } }) { AppIcon(R.drawable.ic_close, contentDescription = "Clear") } }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).focusRequester(box),
            )
        }
        val suggestionsShown = if (searching) list.filter { it !is Suggestion.Title } else list
        if (suggestionsShown.isNotEmpty()) {
            if (!searching) item(span = { GridItemSpan(maxLineSpan) }, key = "recent-head") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent searches", style = MaterialTheme.typography.labelLarge, color = Palette.muted, modifier = Modifier.weight(1f))
                    TextButton(onClick = { app.recentSearches.clear() }) { Text("Clear") }
                }
            }
            items(suggestionsShown, span = { GridItemSpan(maxLineSpan) }, key = { "s-" + suggestionKey(it) }) { s -> SuggestionRow(s) { pick(s) } }
        }
        if (searching) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "filters") {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.buttons)) {
                    listOf<Kind?>(null, Kind.Movie, Kind.Series).forEach { k ->
                        FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(when (k) { null -> "All"; Kind.Movie -> "Movies"; Kind.Series -> "Shows" }) })
                    }
                }
            }
            when {
                error != null && shown.isNullOrEmpty() -> item(span = { GridItemSpan(maxLineSpan) }, key = "error") {
                    Message("Search failed", error, "Try again", onAction = { attempt++ })
                }
                shown == null -> item(span = { GridItemSpan(maxLineSpan) }, key = "busy") { if (busy || results == null) Loading("Searching…") }
                shown.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }, key = "none") {
                    Message("Nothing found for \"$text\"", "Check the spelling, or try fewer words.")
                }
                else -> items(shown, key = { "r-" + it.id }) { t -> PosterCard(t, onClick = { keep(); open(t) }) }
            }
        } else if (categories.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "browse-head") {
                Text("Browse by category", style = MaterialTheme.typography.titleMedium, color = Palette.text, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
            }
            categories.chunked(2).forEach { pair ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "browse-" + pair.first().key) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { c -> CategoryTile(c, categoryArt[c.key], onClick = { openCategory(c, null) }, modifier = Modifier.weight(1f)) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else if (list.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "hint") {
                Text("Search for a film or show by its name, an actor, or a genre such as \"comedy movies\".", color = Palette.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 16.dp))
            }
        }
    }
}

private fun suggestionKey(s: Suggestion): String = when (s) {
    is Suggestion.Recent -> "recent:${s.text}"
    is Suggestion.OfCategory -> "cat:${s.category.key}:${s.kind}"
    is Suggestion.Person -> "person:${s.person.id}"
    is Suggestion.Title -> "title:${s.ref.id}"
}

@Composable
private fun SuggestionRow(s: Suggestion, onClick: () -> Unit) {
    val (icon, label, detail) = when (s) {
        is Suggestion.Recent -> Triple(R.drawable.ic_history, s.text, null)
        is Suggestion.OfCategory -> Triple(R.drawable.ic_catalog, "${s.category.label} ${if (s.kind == Kind.Movie) "movies" else "shows"}", "Category")
        is Suggestion.Person -> Triple(R.drawable.ic_person, s.person.name, "Person")
        is Suggestion.Title -> Triple(R.drawable.ic_movie, s.ref.name, s.ref.year)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AppIcon(icon, contentDescription = null, tint = Palette.muted, size = 20.dp)
        Column(Modifier.weight(1f)) {
            Text(label, color = Palette.text, style = MaterialTheme.typography.bodyLarge)
            detail?.let { Text(it, color = Palette.muted, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
