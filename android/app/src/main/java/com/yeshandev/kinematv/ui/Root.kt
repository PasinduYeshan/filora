package com.yeshandev.kinematv.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Tab
import androidx.tv.material3.TabDefaults
import androidx.tv.material3.TabRow
import androidx.tv.material3.TabRowDefaults
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.yeshandev.kinematv.KinemaApp
import com.yeshandev.kinematv.R
import com.yeshandev.kinematv.data.Catalog
import com.yeshandev.kinematv.data.ResumeLink
import com.yeshandev.kinematv.data.knownTitle
import com.yeshandev.kinematv.data.upNextPoint
import com.yeshandev.kinematv.model.Category
import com.yeshandev.kinematv.model.Filters
import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.PlayTarget
import com.yeshandev.kinematv.model.TitleDetail
import com.yeshandev.kinematv.model.TitleRef
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private enum class TopTab(val label: String) { Home("Home"), Movies("Movies"), Shows("Shows"), Library("Watchlist"), Settings("Settings") }

private val tabs = TopTab.entries

private const val PAGE_FADE_MS = 150

@Composable
fun KinemaRoot(
    app: KinemaApp,
    link: MutableStateFlow<ResumeLink?>,
    /** Kinema came back after Android ended it: Home starts on Continue watching, on what was being watched. */
    focusContinue: Boolean = false,
) {
    val nav = rememberNavController()
    var continueFocus by remember { mutableStateOf(focusContinue) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // A tab chosen from elsewhere (the Watchlist's "Browse titles"); focus moves to it, since
    // a focused tab selects itself and the tab row would otherwise restore the last one.
    var pendingTab by rememberSaveable { mutableStateOf<Int?>(null) }
    val tabFocus = remember { tabs.map { FocusRequester() } }
    // Each tab keeps its own scroll position and state while you move between tabs.
    val tabState = rememberSaveableStateHolder()
    // A press opens one page: a second one that lands while that page is still coming in
    // would put the same page on the stack twice, so it is dropped.
    val settled = { nav.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED }
    // A title is only once on the way back: opened again from further on (More like this leads
    // round), it opens afresh where its page was, and the pages since then go.
    val openTitle: (TitleRef) -> Unit = { ref ->
        if (settled()) {
            val open = nav.titlePage(ref, app.catalog)
            nav.navigate(Routes.detail(Handoff.title(ref))) { if (open != null) popUpTo(open) { inclusive = true } }
        }
    }
    // Films of one collection take each other's place, so Back leaves for where the first was opened.
    val swapTitle: (TitleRef) -> Unit = { ref ->
        if (settled()) {
            val open = nav.titlePage(ref, app.catalog) ?: Routes.DETAIL
            nav.navigate(Routes.detail(Handoff.title(ref))) { popUpTo(open) { inclusive = true } }
        }
    }
    val openResume: (TitleRef) -> Unit = { if (settled()) nav.navigate(Routes.resume(Handoff.title(it))) }
    val openSources: (PlayTarget) -> Unit = { if (settled()) nav.navigate(Routes.sources(Handoff.target(it))) }
    val chooseSource: (PlayTarget) -> Unit = {
        if (settled()) {
            val key = Handoff.target(it)
            Handoff.choose = key
            nav.navigate(Routes.sources(key))
        }
    }
    val openCategory: (Category, Kind?) -> Unit = { c, kind -> if (settled()) nav.navigate(Routes.category(Handoff.category(c), kind)) }

    // A poster that keeps focus starts loading its title and backdrop, so opening it is quick.
    val context = LocalContext.current
    val warm: (TitleDetail) -> Unit = remember(context) {
        { d -> d.background?.let { SingletonImageLoader.get(context).enqueue(ImageRequest.Builder(context).data(it).build()) } }
    }
    val prefetch: (TitleRef) -> Unit = remember(app) { { ref -> app.catalog.prefetch(ref, warm) } }
    // A Continue watching card opens the Resume screen, which needs only the season you are in.
    val prefetchResume: (TitleRef) -> Unit = remember(app) {
        { ref ->
            val at = app.library.state.value.upNextPoint(ref.id)
            app.catalog.prefetchAround(ref, at?.season, at?.episode, warm)
        }
    }

    CompositionLocalProvider(LocalPrefetch provides prefetch) {
    // The default is a 700 ms cross-fade, which draws both whole screens each frame and runs at
    // about 18 fps on a TV. A short fade-in of the new screen alone keeps moving between them quick.
    NavHost(
        nav,
        startDestination = Routes.HOME,
        enterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
        popExitTransition = { ExitTransition.None },
    ) {
        composable(Routes.HOME) {
            var barFocused by remember { mutableStateOf(false) }
            var confirmExit by remember { mutableStateOf(false) }
            // The current tab's list, so Back can scroll it to the top.
            var tabList by remember { mutableStateOf<LazyListState?>(null) }
            // The current tab's way back, which ends with the first key pressed.
            var tabBack by remember { mutableStateOf<BackTarget?>(null) }
            // The Spotlight's backdrop, drawn behind the top bar while Home is on.
            var homeArt by remember { mutableStateOf<String?>(null) }
            val scope = rememberCoroutineScope()
            val activity = LocalActivity.current

            // Back in a tab goes to the top bar; Back in the top bar asks before leaving.
            BackHandler {
                tabBack?.done()
                if (barFocused) {
                    confirmExit = true
                } else {
                    tabList?.let { scope.launch { it.scrollToItem(0) } }
                    runCatching { tabFocus[tab].requestFocus() }
                }
            }
            if (confirmExit) {
                ExitDialog(onExit = { activity?.finish() }, onStay = { confirmExit = false })
            }

            if (tabs[tab] == TopTab.Home) HomeBackdrop(homeArt, tabList)
            Column(Modifier.fillMaxSize().keysEndReturn { tabBack }) {
                Row(
                    Modifier
                        .padding(start = 48.dp, top = 20.dp, end = 48.dp, bottom = 8.dp)
                        .onFocusChanged { barFocused = it.hasFocus }
                        // Coming up from the content lands on the tab you were on, not the nearest item.
                        .focusProperties { onEnter = { tabFocus[tab].requestFocus() } }
                        .focusGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.padding(end = 32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_filora_mark), contentDescription = null, tint = Color.Unspecified, modifier = Modifier.height(22.dp))
                        Text(
                            "Filora",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Palette.text,
                        )
                    }
                    IconButton(
                        onClick = { if (settled()) nav.navigate(Routes.SEARCH) },
                        modifier = Modifier.padding(end = 12.dp),
                        colors = IconButtonDefaults.colors(focusedContainerColor = Palette.focus, focusedContentColor = Palette.onFocus),
                    ) {
                        Icon(painterResource(R.drawable.ic_search), contentDescription = "Search")
                    }
                    TabRow(
                        selectedTabIndex = tab,
                        // The focused tab takes the same white fill as every other focused control.
                        indicator = { positions, rowFocused ->
                            positions.getOrNull(tab)?.let {
                                TabRowDefaults.PillIndicator(currentTabPosition = it, doesTabRowHaveFocus = rowFocused, activeColor = Palette.focus)
                            }
                        },
                    ) {
                        tabs.forEachIndexed { index, t ->
                            Tab(
                                selected = tab == index,
                                onFocus = { if (pendingTab == null) tab = index },
                                modifier = Modifier.focusRequester(tabFocus[index]),
                                colors = TabDefaults.pillIndicatorTabColors(focusedContentColor = Palette.onFocus),
                            ) {
                                Text(t.label, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                            }
                        }
                    }
                }
                LaunchedEffect(pendingTab) {
                    val want = pendingTab ?: return@LaunchedEffect
                    tab = want
                    runCatching { tabFocus[want].requestFocus() }
                    pendingTab = null
                }
                tabState.SaveableStateProvider(tab) {
                    val list = rememberLazyListState()
                    // The poster this tab opened last, so Back from its page lands on it.
                    val back = rememberSaveable(saver = BackTarget.Saver) { BackTarget() }
                    SideEffect {
                        tabList = list
                        tabBack = back
                    }
                    CompositionLocalProvider(LocalBackTarget provides back) {
                        when (tabs[tab]) {
                            TopTab.Home -> HomeScreen(app, openTitle, openResume, prefetchResume, openCategory, list, openSources, onArt = { homeArt = it }, focusContinue = continueFocus, onContinueFocused = { continueFocus = false })
                            TopTab.Shows -> BrowseScreen(app, Kind.Series, openTitle, list)
                            TopTab.Movies -> BrowseScreen(app, Kind.Movie, openTitle, list)
                            TopTab.Library -> LibraryScreen(app, openTitle, onBrowse = { pendingTab = TopTab.Home.ordinal }, list)
                            TopTab.Settings -> SettingsScreen(app, list)
                        }
                    }
                }
            }
        }
        composable(Routes.SEARCH) { BackPage { SearchScreen(app, openTitle, openCategory) } }
        composable(Routes.CATEGORY) { entry ->
            val category = entry.arguments?.getString("key")?.let(Handoff::category)
            val kind = entry.arguments?.getString("kind")?.let { k -> Kind.entries.firstOrNull { it.name == k } }
            if (category == null) Message("This page has expired.", action = "Back", onAction = { nav.popBackStack() }, takeFocus = true)
            else BackPage {
                Filters.of(category)?.let { FindScreen(app, it, kind, openTitle) } ?: CategoryScreen(app, category, kind, openTitle)
            }
        }
        // The key is declared, so the pages of two titles are told apart when one is looked for on the way back.
        composable(Routes.DETAIL, arguments = listOf(navArgument("key") { type = NavType.StringType })) { entry ->
            val ref = entry.arguments?.getString("key")?.let(Handoff::title)
            if (ref == null) Message("This page has expired.", action = "Back", onAction = { nav.popBackStack() }, takeFocus = true)
            else BackPage { DetailScreen(app, ref, onPlay = openSources, onChoose = chooseSource, onOpenTitle = openTitle, onSwapTitle = swapTitle) }
        }
        composable(Routes.RESUME) { entry ->
            val ref = entry.arguments?.getString("key")?.let(Handoff::title)
            if (ref == null) Message("This page has expired.", action = "Back", onAction = { nav.popBackStack() }, takeFocus = true)
            else ResumeScreen(
                app,
                ref,
                onPlay = { target, fromStart ->
                    if (nav.shows(entry)) {
                        val key = Handoff.target(target)
                        if (fromStart) Handoff.fromStart = key
                        nav.navigate(Routes.sources(key))
                    }
                },
                // In place of the Resume screen, so Back never comes round to it again.
                onTitle = {
                    if (nav.shows(entry)) {
                        nav.navigate(Routes.detail(Handoff.title(ref))) {
                            popUpTo(Routes.RESUME) { inclusive = true }
                        }
                    }
                },
            )
        }
        composable(Routes.SOURCES) { entry ->
            val key = entry.arguments?.getString("key")
            val target = key?.let(Handoff::target)
            // Kept while Settings is open over the page, which comes back as it was opened.
            val auto = rememberSaveable(key) { key != null && Handoff.autoPlay == key }
            if (auto) Handoff.autoPlay = null
            val fromStart = rememberSaveable(key) { key != null && Handoff.fromStart == key }
            if (fromStart) Handoff.fromStart = null
            val switched = remember(key) { Handoff.switched?.takeIf { it.key == key } }
            if (switched != null) Handoff.switched = null
            val choose = rememberSaveable(key) { key != null && Handoff.choose == key }
            if (choose) Handoff.choose = null
            if (target == null) Message("This page has expired.", action = "Back", onAction = { nav.popBackStack() }, takeFocus = true)
            else SourcesScreen(
                app,
                target,
                autoPlay = auto,
                listOnly = switched != null || choose,
                switched = switched,
                onPlay = { picked ->
                    val request = if (fromStart) {
                        PlayRequest(
                            picked.target, picked.url, picked.stream, picked.fileName, fromStart = true,
                            fallbacks = picked.fallbacks, triedBefore = picked.triedBefore, failed = picked.failed,
                        )
                    } else {
                        picked
                    }
                    // Only from the sources page itself: once the player has taken its place,
                    // another start would put a second player over the first.
                    if (nav.shows(entry)) {
                        nav.navigate(Routes.player(Handoff.play(request))) {
                            popUpTo(Routes.SOURCES) { inclusive = true }
                        }
                    }
                },
                // Over this page, so Back from Settings comes back to it.
                onSettings = { if (nav.shows(entry)) nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.SETTINGS) { SettingsScreen(app, rememberLazyListState(), takeFocus = true) }
        composable(Routes.PLAYER) { entry ->
            val key = entry.arguments?.getString("key")
            // Held for this screen's life: the link is dropped on exit, and the screen must
            // not redraw as "expired" while it closes.
            val request = remember(key) { key?.let(Handoff::play) }
            val before = remember(key) { request?.target?.let { app.library.progress(it.title.id, it.season, it.episode) } }
            // Leaving the player for the title's page: the one under it when Play was pressed
            // there, else in place of the Resume screen, which would only repeat the player's own
            // panel, or over Home when the Spotlight played it.
            // The player is left once: a second press that lands while it goes would act on
            // the page that takes its place.
            val toTitle: (TitleRef) -> Unit = { title ->
                if (nav.shows(entry)) {
                    key?.let(Handoff::dropPlay)
                    nav.popBackStack()
                    val below = nav.currentBackStackEntry?.destination?.route
                    if (below != Routes.DETAIL) {
                        if (below == Routes.RESUME) nav.popBackStack()
                        nav.navigate(Routes.detail(Handoff.title(title)))
                    }
                }
            }
            // The player is left for another screen, over the title's page, so Back from there
            // goes to it and never comes round to the Resume screen again.
            val leaveFor: (title: TitleRef, route: String) -> Unit = { title, route ->
                if (nav.shows(entry)) {
                    toTitle(title)
                    nav.navigate(route)
                }
            }
            if (request == null) Message("This video link has expired.", action = "Back", onAction = { nav.popBackStack() }, takeFocus = true)
            else PlayerScreen(
                app,
                request,
                onExit = { toTitle(request.target.title) },
                // The list in place of the player; the source picked there resumes where this one was.
                onSources = { stream, failed, failedKeys ->
                    if (nav.shows(entry)) {
                        val target = Handoff.target(request.target)
                        Handoff.switched = Switched(target, stream, failed, failedKeys)
                        // Play from beginning holds until some of it has played; then the next source carries on.
                        val now = request.target.let { app.library.progress(it.title.id, it.season, it.episode) }
                        if (request.fromStart && now == before) Handoff.fromStart = target
                        leaveFor(request.target.title, Routes.sources(target))
                    }
                },
                onNext = { next, auto ->
                    if (nav.shows(entry)) {
                        val target = Handoff.target(next)
                        if (auto) Handoff.autoPlay = target
                        leaveFor(next.title, Routes.sources(target))
                    }
                },
            )
        }
    }

    // A resume link from a home screen: the Resume screen, then its sources, which start
    // the release played last on their own (or stay up to pick one) and resume where it was.
    // Back from the player lands on the title's page in place of the Resume screen.
    val pending by link.collectAsState()
    LaunchedEffect(pending) {
        val open = pending ?: return@LaunchedEffect
        link.value = null
        val title = app.library.state.value.knownTitle(open.id) ?: return@LaunchedEffect
        nav.popBackStack(Routes.HOME, inclusive = false)
        nav.navigate(Routes.resume(Handoff.title(title)))
        val target = Handoff.target(PlayTarget(title, open.season, open.episode))
        Handoff.autoPlay = target
        nav.navigate(Routes.sources(target))
    }
    }
}

/** Asks before leaving the app. "Keep watching" has focus, so a stray OK doesn't exit. */
@Composable
private fun ExitDialog(onExit: () -> Unit, onStay: () -> Unit) = ConfirmDialog(
    icon = R.drawable.ic_logout,
    title = "Leave Filora?",
    body = "Your place in anything you were watching is saved.",
    first = "Keep watching",
    onFirst = onStay,
    second = "Exit",
    onSecond = onExit,
    onDismiss = onStay,
)

/** The route of [ref]'s page when it is on the way back, under whichever of its IDs it was opened. */
private fun NavController.titlePage(ref: TitleRef, catalog: Catalog): String? {
    val id = catalog.resolved(ref).id
    return Handoff.titleIds { it.id == ref.id || catalog.resolved(it).id == id }
        .map(Routes::detail)
        .firstOrNull { runCatching { getBackStackEntry(it) }.isSuccess }
}

/** Whether [entry]'s page is the one showing: a page on its way out, or under another, acts on nothing. */
private fun NavController.shows(entry: androidx.navigation.NavBackStackEntry): Boolean =
    currentBackStackEntry?.id == entry.id
