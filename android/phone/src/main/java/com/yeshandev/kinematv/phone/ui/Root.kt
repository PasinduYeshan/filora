package com.yeshandev.kinematv.phone.ui

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsetsSides
import com.yeshandev.kinematv.data.episodeLabel
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.yeshandev.kinematv.data.json
import com.yeshandev.kinematv.model.Category
import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.PlayTarget
import com.yeshandev.kinematv.model.TitleRef
import com.yeshandev.kinematv.phone.PhoneApp
import com.yeshandev.kinematv.phone.R
import kotlinx.coroutines.flow.MutableSharedFlow

/** The bottom tabs, short nouns. */
private enum class Tab(val label: String, val icon: Int) {
    Home("Home", R.drawable.ic_home),
    Movies("Movies", R.drawable.ic_movie),
    Shows("Shows", R.drawable.ic_tv),
    Watchlist("Watchlist", R.drawable.ic_bookmark),
    Search("Search", R.drawable.ic_search),
}

/** How long a page takes to fade in or away. Presses wait for it, so it is short. */
private const val PAGE_FADE_MS = 180

/** A title page's title, saved with the page, so the page comes back after Android closed the app. */
private val TitleSaver = Saver<TitleRef?, String>(
    save = { ref -> ref?.let { json.encodeToString(TitleRef.serializer(), it) } },
    restore = { saved -> runCatching { json.decodeFromString(TitleRef.serializer(), saved) }.getOrNull()?.also { Handoff.title(it) } },
)

/** A person's page, saved the same way: its route has no name. A genre or region is read from its route. */
private val CategorySaver = Saver<Category?, List<Any>>(
    save = { category -> (category as? Category.Person)?.let { listOf(it.id, it.name) } },
    restore = { (id, name) -> Category.Person(id as Long, name as String) },
)

/** The app: tabs at the bottom; a title, its sources and the player open over them. */
@Composable
fun PhoneRoot(app: PhoneApp) {
    val nav = rememberNavController()
    // A press opens one page: a second one that lands while that page is still coming in is dropped.
    fun settled() = nav.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED
    /** The route of [ref]'s page, when it is open somewhere below. */
    fun openRoute(ref: TitleRef): String? =
        Handoff.keys(ref, app.catalog::resolved).map(Routes::detail).firstOrNull { runCatching { nav.getBackStackEntry(it) }.isSuccess }
    // A title that is already open starts afresh in its old place, so going from title to
    // title and round again doesn't leave the same page to go back through twice.
    fun openTitle(ref: TitleRef) {
        if (settled()) nav.navigate(Routes.detail(Handoff.title(ref))) { openRoute(ref)?.let { popUpTo(it) { inclusive = true } } }
    }
    // Films of one collection take each other's place, so Back leaves for where the first was opened.
    fun swapTitle(ref: TitleRef) {
        if (settled()) nav.navigate(Routes.detail(Handoff.title(ref))) { popUpTo(openRoute(ref) ?: Routes.DETAIL) { inclusive = true } }
    }
    fun openCategory(c: Category, kind: Kind?) {
        if (settled()) nav.navigate(Routes.category(Handoff.category(c), kind))
    }
    fun openSettings(route: String) {
        if (settled()) nav.navigate(route)
    }
    fun openSources(target: PlayTarget, fromStart: Boolean, from: String? = null, auto: Boolean = false, choose: Boolean = false) {
        val key = Handoff.target(target)
        if (auto) Handoff.autoPlay = key
        if (choose) Handoff.choose = key
        nav.navigate(Routes.sources(key, fromStart)) { from?.let { popUpTo(it) { inclusive = true } } }
    }

    CompositionLocalProvider(LocalOpenSettings provides { page -> openSettings(Routes.settings(page)) }) {
        NavHost(
            nav,
            startDestination = Routes.TABS,
            modifier = Modifier.fillMaxSize().background(Palette.background),
            // The page on top is the one that fades, over the other whole: a new page as it comes
            // in, and the one being left as it goes, or as a back gesture is held.
            enterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
            exitTransition = { ExitTransition.KeepUntilTransitionsFinished },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
        ) {
            composable(Routes.TABS) {
                Tabs(app, ::openTitle, { if (settled()) openSources(it, fromStart = false) }, ::openCategory, onSettings = { openSettings(Routes.SETTINGS) })
            }
            composable(Routes.SETTINGS) { entry ->
                SettingsScreen(app, onBack = { nav.leave(entry) })
            }
            composable(Routes.SETTINGS_PAGE) { entry ->
                SettingsScreen(app, onBack = { nav.leave(entry) }, startOn = entry.arguments?.getString("page"))
            }
            // The key is declared so that a route with one in it means that title's page, not any title's.
            composable(Routes.DETAIL, arguments = listOf(navArgument("key") { type = NavType.StringType })) { entry ->
                val ref = rememberSaveable(stateSaver = TitleSaver) { mutableStateOf(entry.arguments?.getString("key")?.let(Handoff::title)) }.value
                if (ref == null) {
                    Gone(nav, entry)
                    return@composable
                }
                TitleScreen(
                    app,
                    ref,
                    onBack = { nav.leave(entry) },
                    onPlay = { target, fromStart -> if (settled()) openSources(target, fromStart) },
                    onChoose = { target -> if (settled()) openSources(target, fromStart = false, choose = true) },
                    onOpenTitle = ::openTitle,
                    onSwapTitle = ::swapTitle,
                )
            }
            composable(Routes.SOURCES) { entry ->
                val key = entry.arguments?.getString("key")
                val target = key?.let(Handoff::target)
                if (key == null || target == null) {
                    Gone(nav, entry)
                    return@composable
                }
                val fromStart = entry.arguments?.getString("start") == "start"
                // Read once: the countdown's start, and the source the player left.
                val auto = rememberSaveable { (Handoff.autoPlay == key).also { if (it) Handoff.autoPlay = null } }
                val choose = rememberSaveable { (Handoff.choose == key).also { if (it) Handoff.choose = null } }
                val switched = remember { Handoff.switched?.takeIf { it.key == key }?.also { Handoff.switched = null } }
                val heading = listOfNotNull(target.title.name, episodeLabel(target.season, target.episode)).joinToString(" · ")
                Page(nav, entry, heading) { SourcesScreen(
                    app,
                    target,
                    onPlay = { request ->
                        // The player takes the list's place; leaving it for other sources opens the list again.
                        if (nav.shows(entry)) nav.navigate(Routes.player(Handoff.play(request))) { popUpTo(Routes.SOURCES) { inclusive = true } }
                    },
                    onSettings = { openSettings(Routes.settings("debrid")) },
                    onBack = { nav.leave(entry) },
                    autoPlay = auto,
                    fromStart = fromStart,
                    switched = switched,
                    choose = choose,
                ) }
            }
            composable(Routes.PLAYER) { entry ->
                val key = entry.arguments?.getString("key")
                val request = remember { key?.let(Handoff::play) }
                if (key == null || request == null) {
                    Gone(nav, entry)
                    return@composable
                }
                val before = remember { request.target.let { app.library.progress(it.title.id, it.season, it.episode) } }
                DisposableEffect(key) { onDispose { if (nav.currentBackStackEntry?.id != entry.id) Handoff.dropPlay(key) } }
                PlayerScreen(
                    app,
                    request,
                    onExit = { nav.leave(entry) },
                    // One stopped part way resumes there, as when it is opened from its page.
                    onNext = { next, auto -> if (nav.shows(entry)) openSources(next, fromStart = false, from = Routes.PLAYER, auto = auto) },
                    onSources = { stream, failed, failedKeys ->
                        if (nav.shows(entry)) {
                            val targetKey = Handoff.target(request.target)
                            Handoff.switched = Switched(targetKey, stream, failed, failedKeys)
                            // Play from beginning holds until some of it has played; then the next source carries on.
                            val now = request.target.let { app.library.progress(it.title.id, it.season, it.episode) }
                            nav.navigate(Routes.sources(targetKey, request.fromStart && now == before)) { popUpTo(Routes.PLAYER) { inclusive = true } }
                        }
                    },
                )
            }
            composable(Routes.CATEGORY) { entry ->
                val key = entry.arguments?.getString("key")
                val saved = rememberSaveable(stateSaver = CategorySaver) { mutableStateOf(key?.let(Handoff::category)) }.value
                val category = saved ?: key?.let(Handoff::category)
                if (category == null) {
                    Gone(nav, entry)
                    return@composable
                }
                val kind = entry.arguments?.getString("kind")?.let { k -> Kind.entries.firstOrNull { it.name == k } }
                Page(nav, entry, category.label) {
                    CategoryScreen(app, category, kind, ::openTitle)
                }
            }
        }
    }
}

/** Whether [entry] is the page on show: one being left still takes presses while it moves away. */
private fun NavHostController.shows(entry: NavBackStackEntry) = currentBackStackEntry?.id == entry.id

/** Goes back from [entry], once. */
private fun NavHostController.leave(entry: NavBackStackEntry) {
    if (shows(entry)) popBackStack()
}

/** Opens one settings page by name, such as "catalog", from anywhere under [PhoneRoot]. */
val LocalOpenSettings = staticCompositionLocalOf<(String) -> Unit> { {} }

/**
 * A route whose objects are gone, as after Android closed the app in the background: back to
 * the page below it. Only once it is the page on show: a back gesture draws it before that.
 */
@Composable
private fun Gone(nav: NavHostController, entry: NavBackStackEntry) {
    val current by nav.currentBackStackEntryAsState()
    LaunchedEffect(current) { if (current?.id == entry.id && !nav.popBackStack()) nav.navigate(Routes.TABS) }
}

/** A page over the tabs: a back arrow and its name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Page(nav: NavHostController, entry: NavBackStackEntry, title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(Palette.background)) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            // The arrow goes through the system Back, so a page that handles Back itself handles both.
            // Not from a page already left: that would go back from the one under it too.
            navigationIcon = {
                val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                IconButton(onClick = { if (nav.shows(entry)) dispatcher?.onBackPressed() }) { AppIcon(R.drawable.ic_back, contentDescription = "Back") }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.background),
        )
        Box(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) { content() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Tabs(app: PhoneApp, open: (TitleRef) -> Unit, play: (PlayTarget) -> Unit, openCategory: (Category, Kind?) -> Unit, onSettings: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    // Each tab keeps its filters, search and place while you move between tabs.
    val tabState = rememberSaveableStateHolder()
    val homeList = rememberLazyListState()
    val movieList = rememberLazyListState()
    val showList = rememberLazyListState()
    val taps = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    // Back goes to Home first; from Home it leaves the app.
    BackHandler(enabled = tab != Tab.Home) { tab = Tab.Home }
    Scaffold(
        containerColor = Palette.background,
        topBar = {
            if (tab != Tab.Search) {
                TopAppBar(
                    title = { if (tab == Tab.Home) Wordmark() else Text(tab.label) },
                    actions = { IconButton(onClick = onSettings) { AppIcon(R.drawable.ic_settings, contentDescription = "Settings") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.background),
                )
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Palette.surface) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = { if (t == tab) taps.tryEmit(Unit) else tab = t },
                        icon = { AppIcon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Palette.text,
                            selectedTextColor = Palette.text,
                            indicatorColor = Palette.accentWash,
                            unselectedIconColor = Palette.muted,
                            unselectedTextColor = Palette.muted,
                        ),
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).fillMaxSize()) {
            val shown = tab
            CompositionLocalProvider(LocalTabTaps provides taps) {
                tabState.SaveableStateProvider(shown) {
                    when (shown) {
                        Tab.Home -> HomeScreen(app, open, play, openCategory, homeList)
                        Tab.Movies -> BrowseScreen(app, Kind.Movie, open, movieList)
                        Tab.Shows -> BrowseScreen(app, Kind.Series, open, showList)
                        Tab.Watchlist -> WatchlistScreen(app, open, onBrowse = { tab = Tab.Movies })
                        Tab.Search -> Box(Modifier.fillMaxSize().statusBarsPadding()) { SearchScreen(app, open, openCategory) }
                    }
                }
            }
        }
    }
}
