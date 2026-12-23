package com.yeshandev.kinematv.phone.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import android.provider.Settings
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import com.yeshandev.kinematv.model.PlayTarget
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.yeshandev.kinematv.data.LibraryData
import com.yeshandev.kinematv.data.continuePoint
import com.yeshandev.kinematv.data.episodeLabel
import com.yeshandev.kinematv.data.resumePoint
import com.yeshandev.kinematv.data.timeLeft
import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.TitleDetail
import com.yeshandev.kinematv.model.TitleRef
import com.yeshandev.kinematv.phone.R

// The top of Home and its new rows, as on the TV (android/app/.../ui/HomeSpotlight.kt).

/** Why a title is in the Spotlight, which decides its buttons. */
enum class SpotlightReason(val label: String) {
    Continue("Pick up where you left off"),
    NewEpisode("New episode"),
    Trending("Trending this week"),
}

data class SpotlightPick(val title: TitleRef, val reason: SpotlightReason)

/**
 * The Spotlight's picks, movies before shows: the last title watched, a new episode from the
 * watchlist, the top trending movie and show not in the library, the second Up next title,
 * then more trending titles until there are five. Six at most.
 */
fun spotlightPicks(continuing: List<TitleRef>, fresh: List<TitleRef>, movies: List<TitleRef>, shows: List<TitleRef>, inLibrary: Set<String>): List<SpotlightPick> {
    val m = movies.filter { it.id !in inLibrary }
    val s = shows.filter { it.id !in inLibrary }
    return buildList {
        continuing.firstOrNull()?.let { add(SpotlightPick(it, SpotlightReason.Continue)) }
        fresh.firstOrNull()?.let { add(SpotlightPick(it, SpotlightReason.NewEpisode)) }
        m.firstOrNull()?.let { add(SpotlightPick(it, SpotlightReason.Trending)) }
        s.firstOrNull()?.let { add(SpotlightPick(it, SpotlightReason.Trending)) }
        continuing.getOrNull(1)?.let { add(SpotlightPick(it, SpotlightReason.Continue)) }
        var i = 1
        while (size < SPOTLIGHT_MAX && (i < m.size || i < s.size)) {
            m.getOrNull(i)?.let { add(SpotlightPick(it, SpotlightReason.Trending)) }
            if (size < SPOTLIGHT_MAX) s.getOrNull(i)?.let { add(SpotlightPick(it, SpotlightReason.Trending)) }
            i++
        }
    }.distinctBy { it.title.id }.take(SPOTLIGHT_MAX)
}

private const val SPOTLIGHT_MAX = 10
private const val SPOTLIGHT_ADVANCE_MS = 8_000L

/**
 * The top of Home, edge to edge: one title at a time with its backdrop and logo. Swipe for the
 * next; it also moves on by itself, unless animations are off. Play carries on or starts
 * straight away; the round buttons keep it and open its page.
 */
@Composable
fun Spotlight(
    picks: List<SpotlightPick>,
    details: Map<String, TitleDetail>,
    library: LibraryData,
    open: (TitleRef) -> Unit,
    play: (PlayTarget) -> Unit,
    onToggleWatchlist: (TitleRef) -> Unit,
) {
    val pager = rememberPagerState { picks.size }
    val context = LocalContext.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    LaunchedEffect(pager.currentPage, pager.isScrollInProgress, picks.size) {
        if (still || picks.size < 2 || pager.isScrollInProgress) return@LaunchedEffect
        delay(SPOTLIGHT_ADVANCE_MS)
        pager.animateScrollToPage((pager.currentPage + 1) % picks.size)
    }
    // Upright, the width sets the height; on its side, it stays within the screen.
    val screen = LocalConfiguration.current
    val height = minOf(screen.screenWidthDp * 1.25f, maxOf(screen.screenHeightDp * 0.85f, 340f)).dp
    Box(Modifier.fillMaxWidth().height(height)) {
        HorizontalPager(pager, modifier = Modifier.fillMaxSize()) { page ->
            SpotlightPage(picks[page], details[picks[page].title.id], library, open, play, onToggleWatchlist)
        }
        if (picks.size > 1) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                picks.indices.forEach { i ->
                    val on = i == pager.currentPage
                    Box(Modifier.size(width = if (on) 16.dp else 5.dp, height = 5.dp).background(if (on) Palette.text else Palette.text.copy(alpha = 0.4f), RoundedCornerShape(3.dp)))
                }
            }
        }
    }
}

@Composable
private fun SpotlightPage(
    pick: SpotlightPick,
    detail: TitleDetail?,
    library: LibraryData,
    open: (TitleRef) -> Unit,
    play: (PlayTarget) -> Unit,
    onToggleWatchlist: (TitleRef) -> Unit,
) {
    val title = pick.title
    val resume = library.resumePoint(title.id)
    Box(Modifier.fillMaxSize().background(Palette.background).clickable { open(title) }) {
        val image = detail?.background ?: title.poster
        // The backdrop across the top, at most 4:3 so its sides are kept, fading into the page below.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val art = Modifier.fillMaxWidth().height(minOf(maxHeight, maxWidth * 0.75f))
            if (image != null) AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = art)
            Box(art.background(Brush.verticalGradient(0f to Palette.background.copy(alpha = 0.35f), 0.2f to Color.Transparent, 0.45f to Color.Transparent, 1f to Palette.background)))
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(pick.reason.label.uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp), color = Palette.accentHigh)
            TitleLogo(title, detail)
            val facts = listOfNotNull(if (title.kind == Kind.Series) "Show" else "Movie", title.year, detail?.genres?.take(2)?.joinToString(", ")?.ifEmpty { null })
            Text(facts.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (pick.reason == SpotlightReason.Continue && resume != null) {
                val line = listOfNotNull(resume.episodeLabel, episodeName(detail, resume.season, resume.episode), resume.leftMs?.let(::timeLeft)).joinToString(" · ")
                if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ProgressLine(resume.fraction ?: 0f, Modifier.width(140.dp))
            } else if (pick.reason == SpotlightReason.NewEpisode) {
                nextLine(title, detail, library)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            val start = when (pick.reason) {
                SpotlightReason.Continue -> resume?.let { PlayTarget(detail?.ref ?: title, it.season, it.episode) }
                else -> startOf(detail, library)
            }
            val label = when {
                pick.reason == SpotlightReason.Continue -> resume?.episodeLabel?.let { "Resume $it" } ?: "Resume"
                start?.season != null -> "Play ${episodeLabel(start.season, start.episode ?: 1)}"
                else -> "Play"
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Button(
                    onClick = { if (start != null) play(start) else open(title) },
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.text, contentColor = Palette.background),
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    AppIcon(R.drawable.ic_play_filled, contentDescription = null, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(label, fontWeight = FontWeight.Bold)
                }
                // Saved under the ID its details give, as the title's page saves it.
                val entry = if (library.titles.any { it.title.id == title.id }) title else detail?.ref ?: title
                val saved = library.titles.any { it.title.id == entry.id }
                RoundButton(if (saved) R.drawable.ic_check else R.drawable.ic_add, if (saved) "In watchlist" else "Add to watchlist") { onToggleWatchlist(entry) }
                RoundButton(R.drawable.ic_info, if (title.kind == Kind.Series) "Episodes and details" else "Details") { open(title) }
            }
        }
    }
}

/** The title as its logo, else its name in large type when there is none or it fails to load. */
@Composable
private fun TitleLogo(title: TitleRef, detail: TitleDetail?) {
    val logo = detail?.logo
    var failed by remember(logo) { mutableStateOf(false) }
    if (logo != null && !failed) {
        AsyncImage(
            model = logo,
            contentDescription = title.name,
            contentScale = ContentScale.Fit,
            onError = { failed = true },
            modifier = Modifier.size(width = 260.dp, height = 84.dp),
        )
    } else {
        Text(title.name, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = Palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun RoundButton(icon: Int, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AppIcon(icon, contentDescription = label, size = 20.dp, tint = Palette.text)
    }
}

/** Where Play starts a title not begun: the film, or the episode to watch next. Null until it can be played by IMDb ID. */
private fun startOf(detail: TitleDetail?, library: LibraryData): PlayTarget? {
    val ref = detail?.ref?.takeIf { it.imdbId != null } ?: return null
    if (ref.kind == Kind.Movie) return PlayTarget(ref)
    val next = continuePoint(detail, library) ?: return null
    return PlayTarget(ref, next.season.toInt(), next.episode.toInt())
}

private fun episodeName(detail: TitleDetail?, season: Int?, episode: Int?): String? {
    if (season == null || episode == null) return null
    return detail?.episodes?.firstOrNull { it.season == season && it.episode == episode }?.title
}

/** "S2 E7 · Episode name" for the next episode of a show, or null when it isn't known yet. */
private fun nextLine(title: TitleRef, detail: TitleDetail?, library: LibraryData): String? {
    if (title.kind != Kind.Series || detail == null) return null
    val at = continuePoint(detail, library) ?: return null
    return listOfNotNull(episodeLabel(at.season.toInt(), at.episode.toInt()), episodeName(detail, at.season.toInt(), at.episode.toInt())).joinToString(" · ")
}

/** Where a title in Up next stands: the episode, its name and the time left, else the next episode. */
fun upNextInfo(library: LibraryData, title: TitleRef, detail: TitleDetail?): PosterInfo {
    val r = library.resumePoint(title.id)
    if (r != null) {
        val caption = listOfNotNull(r.episodeLabel, episodeName(detail, r.season, r.episode), r.leftMs?.let(::timeLeft)).joinToString(" · ")
        return PosterInfo(progress = r.fraction, caption = caption.ifEmpty { null })
    }
    return PosterInfo(caption = nextLine(title, detail, library)?.let { "Next: $it" })
}

/** The still for a title's wide card: the episode it is at, else its backdrop. Null draws the poster. */
fun upNextStill(library: LibraryData, title: TitleRef, detail: TitleDetail?): String? {
    if (detail == null) return null
    val r = library.resumePoint(title.id)
    val at = if (r?.season != null && r.episode != null) r.season to r.episode
    else continuePoint(detail, library)?.let { it.season.toInt() to it.episode.toInt() }
    val still = at?.let { (s, e) -> detail.episodes.firstOrNull { it.season == s && it.episode == e }?.thumbnail }
    return still ?: detail.background
}

/** Continue watching as 16:9 cards. A long press asks to take a title off the row. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UpNextShelf(items: List<TitleRef>, details: Map<String, TitleDetail>, library: LibraryData, open: (TitleRef) -> Unit, onLongPress: (TitleRef) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Up next")
        LazyRow(contentPadding = PaddingValues(horizontal = Spacing.page), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items, key = { it.id }) { t ->
                val info = upNextInfo(library, t, details[t.id])
                Column(Modifier.width(220.dp).combinedClickable(onClick = { open(t) }, onLongClick = { onLongPress(t) })) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Palette.surfaceHigh)) {
                        Text(t.name, style = MaterialTheme.typography.labelMedium, color = Palette.muted, maxLines = 2, modifier = Modifier.align(Alignment.Center).padding(8.dp))
                        val image = upNextStill(library, t, details[t.id]) ?: t.poster
                        if (image != null) AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        val p = info.progress
                        if (p != null && p > 0f) {
                            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Palette.background.copy(alpha = 0.75f))) {
                                Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).height(5.dp).background(Palette.accent))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(t.name, style = MaterialTheme.typography.bodyMedium, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    info.caption?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

/** A Top 10 row: each poster with its place beside it in large type. */
@Composable
fun RankedShelf(title: String, items: List<TitleRef>, library: LibraryData, open: (TitleRef) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title)
        LazyRow(contentPadding = PaddingValues(horizontal = Spacing.page), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(items.take(10), key = { _, it -> it.id }) { i, t ->
                Row {
                    Box(Modifier.height(POSTER_WIDTH * 1.5f), contentAlignment = Alignment.BottomStart) {
                        Text(
                            "${i + 1}",
                            style = MaterialTheme.typography.displayLarge.copy(fontSize = 84.sp, lineHeight = 84.sp, fontWeight = FontWeight.Black),
                            color = Palette.muted.copy(alpha = 0.45f),
                            modifier = Modifier.offset(y = 10.dp),
                        )
                    }
                    PosterCard(t, onClick = { open(t) }, modifier = Modifier.offset(x = (-14).dp).width(POSTER_WIDTH), info = resumeInfo(library, t))
                }
            }
        }
    }
}
