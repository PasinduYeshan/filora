package com.yeshandev.kinematv.data

import com.yeshandev.kinematv.model.CastMember
import com.yeshandev.kinematv.model.Category
import com.yeshandev.kinematv.model.EpisodeInfo
import com.yeshandev.kinematv.model.Filters
import com.yeshandev.kinematv.model.Genre
import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.Listing
import com.yeshandev.kinematv.model.Page
import com.yeshandev.kinematv.model.Release
import com.yeshandev.kinematv.model.Sort
import com.yeshandev.kinematv.model.TitleDetail
import com.yeshandev.kinematv.model.TitleRef
import com.yeshandev.kinematv.providers.Cinemeta
import com.yeshandev.kinematv.providers.MetadataSource
import com.yeshandev.kinematv.providers.Tmdb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Metadata from the ordered provider list: the first active provider is
 * primary (search and browse); the others only fill in what is missing.
 */
class Catalog(private val settings: Settings, secrets: SecretStore) {
    private val cinemeta = Cinemeta()
    private val tmdb = Tmdb({ secrets.get(Secret.Tmdb) })
    /**
     * What is kept of titles, and the providers it was read from. Each cache holds the last
     * titles opened or rested on: a poster that keeps focus loads its whole title, episodes
     * included, so an unbounded map grows all session.
     */
    private class Kept(val from: List<String>, val at: Long) {
        val details = BoundedCache<String, TitleDetail>(TITLES_KEPT)
        val partial = BoundedCache<String, Partial>(TITLES_KEPT)
        val casts = BoundedCache<String, List<CastMember>>(TITLES_KEPT)
        val similars = BoundedCache<String, List<TitleRef>>(TITLES_KEPT)
        val collections = BoundedCache<Long, List<TitleRef>>(TITLES_KEPT)
    }

    @Volatile private var kept = Kept(emptyList(), 0)

    /**
     * A new provider order, or a key added, taken away or turned down, starts afresh: a
     * title read before then would lack what the providers now in use add to it. So does
     * [KEPT_TTL_MS], or an app left open for days would never list a new episode.
     */
    private fun kept(): Kept {
        val from = ordered().map { it.name }
        val now = now()
        fun Kept.fits() = this.from == from && now - at < KEPT_TTL_MS
        kept.let { if (it.fits()) return it }
        return synchronized(this) { kept.takeIf { it.fits() } ?: Kept(from, now).also { kept = it } }
    }

    private val details get() = kept().details
    private val partial get() = kept().partial
    private val casts get() = kept().casts
    private val similars get() = kept().similars
    private val collections get() = kept().collections

    private fun source(p: MetadataProvider): MetadataSource = when (p) {
        MetadataProvider.Cinemeta -> cinemeta
        MetadataProvider.Tmdb -> tmdb
    }

    private fun ordered(): List<MetadataSource> = settings.state.value.providers.map(::source).filter { it.active }

    val primaryName: String get() = ordered().firstOrNull()?.name ?: cinemeta.name

    /**
     * Browse rows are kept in memory, so switching tabs or coming back from a title shows
     * them at once instead of downloading them again.
     */
    private val rows = AgingCache<String, List<TitleRef>>(ROWS_KEPT, ROW_TTL_MS, ::now)

    /** The keys being brought up to date by [kept]. */
    private val renewing = ConcurrentHashMap.newKeySet<String>()

    /**
     * What [cache] has under [key], however old: a page you come back to after a long film
     * shows the same titles, and your place among them. One past its time is loaded again by
     * [renew] for the next time, not swapped in under you.
     */
    private fun <V : Any> kept(cache: AgingCache<String, V>, key: String, renew: suspend () -> Unit): V? {
        val value = cache[key] ?: return null
        if (cache.fresh(key) == null && renewing.add(key)) {
            scope.launch {
                try {
                    quietly { renew() }
                } finally {
                    renewing.remove(key)
                }
            }
        }
        return value
    }

    /** The row as last loaded. Lets a screen draw it on the first frame. */
    fun cachedRow(kind: Kind, genre: Genre? = null): List<TitleRef>? =
        kept(rows, rowKey(primaryName, kind, genre)) { row(kind, genre) }

    /** Popular titles, or popular titles of one genre. */
    suspend fun row(kind: Kind, genre: Genre? = null): List<TitleRef> {
        rows.fresh(rowKey(primaryName, kind, genre))?.let { return it }
        val primary = ordered().firstOrNull() ?: cinemeta
        // Kept under the provider asked, even if the order changes while it loads.
        val key = rowKey(primary.name, kind, genre)
        val list = out(if (genre == null) primary.popular(kind, 1) else primary.genre(kind, genre))
        rows[key] = list
        return list
    }

    /** Browse rows hold only titles that are out: one that isn't has no sources yet. Search keeps them. */
    private fun out(list: List<TitleRef>): List<TitleRef> {
        val today = Release.today()
        return list.filterNot { Release.notOutYet(it, today) }
    }

    private fun rowKey(provider: String, kind: Kind, genre: Genre?) = "$provider|$kind|${genre?.name ?: "popular"}"

    /** The provider that gives [listing]: the primary if it can, else the first other active one. Null hides the row. */
    fun listingSource(listing: Listing): String? = ordered().firstOrNull { it.offers(listing) }?.name

    fun cachedListing(kind: Kind, listing: Listing): List<TitleRef>? =
        listingKey(kind, listing)?.let { key -> kept(rows, key) { listing(kind, listing) } }

    /** Trending or Top rated; empty when no active provider offers it. */
    suspend fun listing(kind: Kind, listing: Listing): List<TitleRef> {
        listingKey(kind, listing)?.let(rows::fresh)?.let { return it }
        val source = ordered().firstOrNull { it.offers(listing) } ?: return emptyList()
        val list = out(source.listing(kind, listing))
        rows["${source.name}|$kind|${listing.name}"] = list
        return list
    }

    private fun listingKey(kind: Kind, listing: Listing) = listingSource(listing)?.let { "$it|$kind|${listing.name}" }

    /** The provider that lists [category]'s [kind] in [sort]: the primary when it can. */
    private fun browser(category: Category, kind: Kind, sort: Sort? = null): MetadataSource? =
        ordered().ifEmpty { listOf(cinemeta) }.firstOrNull { s -> s.sorts(category, kind).let { if (sort == null) it.isNotEmpty() else sort in it } }

    /** The orders [category]'s [kind] can be listed in, the default first; empty when no provider has it. */
    fun sorts(category: Category, kind: Kind): List<Sort> = browser(category, kind)?.sorts(category, kind).orEmpty()

    /** Movies, then shows: the kinds [category] has. Empty hides it. */
    fun kinds(category: Category): List<Kind> = listOf(Kind.Movie, Kind.Series).filter { browser(category, it) != null }

    /** The category tiles to show: those some active provider can list. */
    fun categories(): List<Category> = Category.tiles.filter { kinds(it).isNotEmpty() }

    private fun browseKey(category: Category, kind: Kind, sort: Sort, page: Int) =
        browser(category, kind, sort)?.let { "${it.name}|${category.key}|$kind|${sort.name}|$page" }

    fun cachedPage(category: Category, kind: Kind, sort: Sort, page: Int): Page? =
        browseKey(category, kind, sort, page)?.let { key -> kept(pages, key) { browse(category, kind, sort, page) } }

    /** One page of a category page; an empty last page when no provider lists it. */
    suspend fun browse(category: Category, kind: Kind, sort: Sort, page: Int): Page {
        browseKey(category, kind, sort, page)?.let(pages::fresh)?.let { return it }
        val source = browser(category, kind, sort) ?: return Page(emptyList(), more = false)
        val result = source.browse(category, kind, sort, page).let { it.copy(items = out(it.items)) }
        pages["${source.name}|${category.key}|$kind|${sort.name}|$page"] = result
        return result
    }

    private val pages = AgingCache<String, Page>(ROWS_KEPT, ROW_TTL_MS, ::now)

    /**
     * The provider that lists [kind] narrowed by [filters] in [sort]: the first in the
     * user's order that can, so a plain genre page stays with the primary and a
     * filtered one goes to TMDB.
     */
    private fun finder(kind: Kind, filters: Filters, sort: Sort): MetadataSource? =
        ordered().ifEmpty { listOf(cinemeta) }.firstOrNull { it.canFind(kind, filters, sort) }

    /** Whether Year, Rating and Language can be set: only TMDB lists by them. */
    val filtersActive: Boolean get() = tmdb.active

    /** The genres [kind] can be narrowed to. */
    fun genres(kind: Kind): List<Genre> = Genre.entries.filter { finder(kind, Filters(genre = it), Sort.Popular) != null }

    /** The orders [kind] with [filters] can be listed in, Popular first; empty when no provider can list it. */
    fun findSorts(kind: Kind, filters: Filters): List<Sort> = Sort.entries.filter { finder(kind, filters, it) != null }

    private fun findKey(kind: Kind, filters: Filters, sort: Sort, page: Int) =
        finder(kind, filters, sort)?.let { "${it.name}|find|$kind|${filters.key}|${sort.name}|$page" }

    fun cachedFind(kind: Kind, filters: Filters, sort: Sort, page: Int): Page? =
        findKey(kind, filters, sort, page)?.let { key -> kept(pages, key) { find(kind, filters, sort, page) } }

    /**
     * A wide still for [category]'s tile: the first popular title that has one not in [taken],
     * from the same list the tile opens. Null when no list has one.
     */
    suspend fun categoryArt(category: Category, taken: Set<String>): String? {
        val filters = Filters.of(category)
        for (kind in kinds(category)) {
            val page = try {
                if (filters != null && finder(kind, filters, Sort.Popular) != null) find(kind, filters, Sort.Popular, 1)
                else browse(category, kind, Sort.Popular, 1)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            page.items.firstNotNullOfOrNull { it.backdrop?.takeIf { b -> b !in taken } }?.let { return it }
        }
        return null
    }

    /** One page of [kind] narrowed by [filters]; an empty last page when no provider can list it. */
    suspend fun find(kind: Kind, filters: Filters, sort: Sort, page: Int): Page {
        findKey(kind, filters, sort, page)?.let(pages::fresh)?.let { return it }
        val source = finder(kind, filters, sort) ?: return Page(emptyList(), more = false)
        val result = source.find(kind, filters, sort, page).let { it.copy(items = out(it.items)) }
        pages["${source.name}|find|$kind|${filters.key}|${sort.name}|$page"] = result
        return result
    }

    private val peopleFound = BoundedCache<String, List<Category.Person>>(PEOPLE_KEPT)

    /** The people [people] last found for [query], if it was asked. */
    fun cachedPeople(query: String): List<Category.Person>? = if (tmdb.active) peopleFound[query.trim().lowercase()] else null

    /** People whose names match [query], for search suggestions; empty without TMDB. */
    suspend fun people(query: String): List<Category.Person> {
        if (!tmdb.active) return emptyList()
        return cachedPeople(query) ?: tmdb.people(query).also { peopleFound[query.trim().lowercase()] = it }
    }

    /**
     * Our genres of a title, from the page already loaded or else one light request
     * to the first provider that knows it. Empty when none of its genres are ours.
     */
    suspend fun genresOf(ref: TitleRef): List<Genre> {
        val names = knownDetail(ref)?.genres ?: ordered().ifEmpty { listOf(cinemeta) }.firstNotNullOfOrNull { s ->
            quietly { s.detail(ref, episodes = false) }?.genres?.takeIf { it.isNotEmpty() }
        }
        return names.orEmpty().mapNotNull(Genre::fromName).distinct()
    }

    private fun now() = android.os.SystemClock.elapsedRealtime()

    /** The last few searches, so going back to the results doesn't search again. */
    private val searches = AgingCache<String, Pair<List<TitleRef>, List<TitleRef>>>(SEARCHES_KEPT, SEARCH_TTL_MS, ::now)

    private fun searchKey(provider: String, query: String) = "$provider|${query.trim().lowercase()}"

    fun cachedSearch(query: String): Pair<List<TitleRef>, List<TitleRef>>? =
        kept(searches, searchKey(primaryName, query)) { search(query) }

    /** Searches movies and series in parallel on the primary provider. */
    suspend fun search(query: String): Pair<List<TitleRef>, List<TitleRef>> {
        searches.fresh(searchKey(primaryName, query))?.let { return it }
        val primary = ordered().firstOrNull() ?: cinemeta
        val key = searchKey(primary.name, query)
        val result = coroutineScope {
            val movies = async { primary.search(Kind.Movie, query) }
            val series = async { primary.search(Kind.Series, query) }
            movies.await() to series.await()
        }
        searches[key] = result
        return result
    }

    /** A title's page as far as it has loaded: the full detail, else the first provider's answer. */
    fun knownDetail(ref: TitleRef): TitleDetail? = details[ref.id] ?: loads[ref.id]?.state?.value

    /**
     * [ref] as its loaded page names it: a TMDB title takes its IMDb ID once its details are
     * in. The watchlist and progress go by that ID.
     */
    fun resolved(ref: TitleRef): TitleRef = knownDetail(ref)?.ref ?: ref

    /** True once [detail] would return at once. */
    fun hasDetail(ref: TitleRef): Boolean = details.containsKey(ref.id)

    /** The full detail: every provider merged. */
    suspend fun detail(ref: TitleRef): TitleDetail = details[ref.id] ?: load(ref).job.await()

    /**
     * The detail as it arrives: the primary provider's answer first, so the page
     * can draw, then the merged one. Ends after the merged one; fails only when
     * no provider knows the title.
     */
    fun detailUpdates(ref: TitleRef): Flow<TitleDetail> = channelFlow {
        details[ref.id]?.let { send(it); return@channelFlow }
        val load = load(ref)
        val partial = launch { load.state.collect { if (it != null) send(it) } }
        val full = load.job.await()
        partial.cancel()
        send(full)
    }

    /**
     * Starts loading a title in the background, such as when its card has focus
     * for a moment, and hands the result to [loaded] (to fetch its backdrop, say).
     */
    fun prefetch(ref: TitleRef, loaded: (TitleDetail) -> Unit = {}) {
        if (details.containsKey(ref.id)) return
        val load = load(ref)
        scope.launch { runCatching { load.job.await() }.getOrNull()?.let(loaded) }
    }

    /**
     * A show as far as playing one episode needs: its details and the episode's season,
     * plus the next season when the episode ends its season (for Next episode). Opening
     * Continue watching or the player costs a request or two, not one per season. The
     * full detail is used when it is already loaded.
     */
    suspend fun around(ref: TitleRef, season: Int?, episode: Int?): TitleDetail {
        details[ref.id]?.let { return it }
        // A provider that sends every episode with the title (Cinemeta) makes the whole load cheap already.
        if (ref.kind != Kind.Series || season == null || episode == null || ordered().firstOrNull()?.seasonsSeparately != true) return detail(ref)
        return partialGates.getOrPut(ref.id) { Mutex() }.withLock {
            details[ref.id]?.let { return@withLock it }
            // A season counts as loaded only once it has episodes: one that failed to load is
            // asked for again, not taken for an empty season.
            var part = partial[ref.id] ?: mergeDetail(ordered().ifEmpty { listOf(cinemeta) }, ref, primaryName, seasons = setOf(season))
                .let { d -> Partial(d, d.episodes.mapTo(HashSet()) { it.season }) }
            suspend fun add(s: Int) {
                if (s in part.seasons) return
                val more = quietly { firstWithEpisodes(part.detail.ref, setOf(s)) }.orEmpty()
                if (more.isEmpty()) return
                part = Partial(part.detail.copy(episodes = (part.detail.episodes + more).distinctBy { it.season to it.episode }), part.seasons + s)
            }
            add(season)
            // The next season only when this one is known to have ended: without its episodes,
            // the next season's first would pass for the next episode.
            if (season > 0 && season in part.seasons && part.detail.episodeAfter(season, episode) == null) add(season + 1)
            partial[ref.id] = part
            part.detail
        }
    }

    /** Starts [around] in the background, as [prefetch] does for the whole title. */
    fun prefetchAround(ref: TitleRef, season: Int?, episode: Int?, loaded: (TitleDetail) -> Unit = {}) {
        if (details.containsKey(ref.id)) return
        scope.launch { runCatching { around(ref, season, episode) }.getOrNull()?.let(loaded) }
    }

    private class Partial(val detail: TitleDetail, val seasons: Set<Int>)
    private val partialGates = BoundedCache<String, Mutex>(TITLES_KEPT)

    private suspend fun firstWithEpisodes(ref: TitleRef, seasons: Set<Int>): List<EpisodeInfo> {
        for (p in ordered().ifEmpty { listOf(cinemeta) }) {
            val list = quietly { p.episodes(ref, seasons) }.orEmpty()
            if (list.isNotEmpty()) return list
        }
        return emptyList()
    }

    private suspend fun <T> quietly(block: suspend () -> T): T? =
        try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

    private class Load(val state: MutableStateFlow<TitleDetail?>, val job: Deferred<TitleDetail>)

    /** One load per title at a time, shared by the page, the player and prefetching. */
    private val loads = ConcurrentHashMap<String, Load>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun load(ref: TitleRef): Load = loads.computeIfAbsent(ref.id) {
        val state = MutableStateFlow<TitleDetail?>(null)
        val job = scope.async(start = CoroutineStart.LAZY) { merged(ref) { state.value = it } }
        Load(state, job).also { l ->
            job.invokeOnCompletion { loads.remove(ref.id, l) }
            job.start()
        }
    }

    private suspend fun merged(ref: TitleRef, first: (TitleDetail) -> Unit): TitleDetail {
        // Kept with the providers it was asked of, even if they change while it loads.
        val details = details
        val merged = mergeDetail(ordered().ifEmpty { listOf(cinemeta) }, ref, primaryName, first = first)
        // A show whose episodes didn't load is not kept, so opening it again asks again.
        if (merged.ref.kind != Kind.Series || merged.episodes.isNotEmpty()) {
            details[ref.id] = merged
            details[merged.ref.id] = merged
        }
        return merged
    }

    suspend fun checkTmdb() = tmdb.check()

    /** Whether cast and More like this can be shown: they come from TMDB. */
    val extrasActive: Boolean get() = tmdb.active

    /** Changes when TMDB turns a token down; screens that ask what TMDB offers read it to update. */
    val tmdbRefused: StateFlow<String?> get() = tmdb.refused


    /** The main cast, loaded the first time it is asked for and kept for recent titles. */
    suspend fun cast(ref: TitleRef): List<CastMember> = casts.let { kept -> kept[ref.id] ?: tmdb.cast(ref).also { kept[ref.id] = it } }

    /** The cast, titles like this one and a collection's films when already loaded, so a page you come back to has them on its first frame. */
    fun cachedCast(ref: TitleRef): List<CastMember>? = casts[ref.id]
    fun cachedSimilar(ref: TitleRef): List<TitleRef>? = similars[ref.id]
    fun cachedCollection(c: com.yeshandev.kinematv.model.FilmCollection): List<TitleRef>? = collections[c.id]

    /** Titles like this one, loaded the first time they are asked for and kept for recent titles. */
    suspend fun similar(ref: TitleRef): List<TitleRef> = similars.let { kept -> kept[ref.id] ?: tmdb.similar(ref).also { kept[ref.id] = it } }

    /** A collection's films in release order, loaded the first time they are asked for. */
    suspend fun collection(c: com.yeshandev.kinematv.model.FilmCollection): List<TitleRef> =
        collections.let { kept -> kept[c.id] ?: tmdb.collection(c.id).also { kept[c.id] = it } }

    companion object {
        /** After this, a browse row or category page is loaded again for the next time it is shown. */
        const val ROW_TTL_MS = 30 * 60 * 1000L
        const val SEARCH_TTL_MS = 10 * 60 * 1000L

        /** The last searches whose results and people stay in memory. */
        const val SEARCHES_KEPT = 12
        const val PEOPLE_KEPT = 20

        /** How long titles' details are kept before they are asked for again. */
        const val KEPT_TTL_MS = 6 * 60 * 60 * 1000L

        /** Titles whose details stay in memory. */
        const val TITLES_KEPT = 60

        /** Browse rows and category pages that stay in memory: every row of Home, Shows and Movies, and more. */
        const val ROWS_KEPT = 120
    }
}

/**
 * Primary detail first, then each other provider fills only missing fields.
 * Enrichment and the episode list load in parallel, after [first] has the
 * primary answer; their failures are quiet.
 */
internal suspend fun mergeDetail(
    providers: List<MetadataSource>,
    ref: TitleRef,
    primaryName: String,
    /** Only these seasons' episodes, for a provider that loads them separately; null for all. */
    seasons: Set<Int>? = null,
    first: (TitleDetail) -> Unit = {},
): TitleDetail = coroutineScope {
    var base: TitleDetail? = null
    var from: MetadataSource? = null
    var firstError: Exception? = null
    for (p in providers) {
        try {
            base = p.detail(base?.ref ?: ref, episodes = false) ?: continue
            from = p
            break
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (firstError == null) firstError = e
        }
    }
    val primary = base ?: throw (firstError ?: ProviderException.Service(primaryName, "this title wasn't found"))
    first(primary)

    suspend fun <T> quiet(block: suspend () -> T): T? =
        try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

    val others = providers.filter { it !== from && it.name !in primary.sources }
    // The primary's own episodes first; another provider's only if it has none.
    val ownEpisodes = async {
        if (primary.ref.kind == Kind.Series && primary.episodes.isEmpty()) quiet { from!!.loadEpisodes(primary.ref, seasons) }.orEmpty() else primary.episodes
    }
    val extras = others.map { p -> p to async { quiet { p.detail(primary.ref, episodes = false) } } }

    var merged = primary
    for ((p, pending) in extras) {
        val extra = pending.await() ?: continue
        if (extra.ref.imdbId != null && merged.ref.imdbId != null && extra.ref.imdbId != merged.ref.imdbId) continue
        merged = merged.copy(
            ref = merged.ref.copy(
                id = merged.ref.imdbId ?: extra.ref.imdbId ?: merged.ref.id,
                poster = merged.ref.poster ?: extra.ref.poster,
                year = merged.ref.year ?: extra.ref.year,
                released = merged.ref.released ?: extra.ref.released,
            ),
            description = merged.description ?: extra.description,
            background = merged.background ?: extra.background,
            logo = merged.logo ?: extra.logo,
            genres = merged.genres.ifEmpty { extra.genres },
            runtime = merged.runtime ?: extra.runtime,
            rating = joinRatings(merged.rating, extra.rating),
            episodes = merged.episodes.ifEmpty { extra.episodes },
            sources = merged.sources + p.name,
            originalLanguage = merged.originalLanguage ?: extra.originalLanguage,
            countryLanguage = merged.countryLanguage ?: extra.countryLanguage,
            trailer = merged.trailer ?: extra.trailer,
            collection = merged.collection ?: extra.collection,
        )
    }
    var episodes = ownEpisodes.await().ifEmpty { merged.episodes }
    if (merged.ref.kind == Kind.Series && episodes.isEmpty()) {
        for ((p, _) in extras) {
            episodes = quiet { p.loadEpisodes(merged.ref, seasons) }.orEmpty()
            if (episodes.isNotEmpty()) break
        }
    }
    merged.copy(episodes = episodes)
}

/** Each site's rating once, IMDb first: "IMDb 7.8 · TMDB 7.5". Null when there is none. */
internal fun joinRatings(vararg ratings: String?): String? =
    ratings.filterNotNull().flatMap { it.split(" · ") }.filter { it.isNotBlank() }
        .distinctBy { it.substringBefore(' ') }
        .sortedBy { if (it.startsWith("IMDb ")) 0 else 1 }
        .joinToString(" · ").ifEmpty { null }

private suspend fun MetadataSource.loadEpisodes(ref: TitleRef, seasons: Set<Int>?): List<EpisodeInfo> =
    if (seasons == null) episodes(ref) else episodes(ref, seasons)
