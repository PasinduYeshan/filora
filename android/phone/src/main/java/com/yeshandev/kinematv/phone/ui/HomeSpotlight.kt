package com.yeshandev.kinematv.phone.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
        while (size < SPOTLIGHT_MIN && (i < m.size || i < s.size)) {
            m.getOrNull(i)?.let { add(SpotlightPick(it, SpotlightReason.Trending)) }
            if (size < SPOTLIGHT_MIN) s.getOrNull(i)?.let { add(SpotlightPick(it, SpotlightReason.Trending)) }
            i++
        }
    }.distinctBy { it.title.id }.take(SPOTLIGHT_MAX)
}

private const val SPOTLIGHT_MIN = 5
private const val SPOTLIGHT_MAX = 6

/**
 * One title at a time with its backdrop and what it is; swipe for the next. The phone has no
 * Resume screen, so the buttons open the title's page, where Resume and the episodes are.
 */
@Composable
fun Spotlight(
    picks: List<SpotlightPick>,
    details: Map<String, TitleDetail>,
    library: LibraryData,
    open: (TitleRef) -> Unit,
    onToggleWatchlist: (TitleRef) -> Unit,
) {
    val pager = rememberPagerState { picks.size }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = Spacing.page), pageSpacing = 10.dp, verticalAlignment = Alignment.Top) { page ->
            SpotlightPage(picks[page], details[picks[page].title.id], library, open, onToggleWatchlist)
        }
        if (picks.size > 1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                picks.indices.forEach { i ->
                    val on = i == pager.currentPage
                    Box(Modifier.size(width = if (on) 18.dp else 6.dp, height = 6.dp).background(if (on) Palette.text else Palette.muted.copy(alpha = 0.5f), RoundedCornerShape(3.dp)))
                }
            }
        }
    }
}

@Composable
private fun SpotlightPage(pick: SpotlightPick, detail: TitleDetail?, library: LibraryData, open: (TitleRef) -> Unit, onToggleWatchlist: (TitleRef) -> Unit) {
    val title = pick.title
    val resume = library.resumePoint(title.id)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.surface).clickable { open(title) },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Palette.surfaceHigh)) {
            val image = detail?.background ?: title.poster
            if (image != null) AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Palette.surface)))
            Text(
                pick.reason.label.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                color = Palette.text,
                modifier = Modifier.padding(10.dp).background(Palette.background.copy(alpha = 0.7f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title.name, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val facts = listOfNotNull(title.year, detail?.genres?.take(2)?.joinToString(", ")?.ifEmpty { null }, detail?.rating ?: title.score?.label)
            if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (pick.reason == SpotlightReason.Continue && resume != null) {
                val line = listOfNotNull(resume.episodeLabel, episodeName(detail, resume.season, resume.episode), resume.leftMs?.let(::timeLeft)).joinToString(" · ")
                if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ProgressLine(resume.fraction ?: 0f, Modifier.width(160.dp))
            } else {
                val line = if (pick.reason == SpotlightReason.NewEpisode) nextLine(title, detail, library) else null
                Text(line ?: detail?.description ?: "", style = MaterialTheme.typography.bodyMedium, color = if (line != null) Palette.text else Palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.buttons), modifier = Modifier.padding(top = 4.dp)) {
                val label = when (pick.reason) {
                    SpotlightReason.Continue -> resume?.episodeLabel?.let { "Resume $it" } ?: "Resume"
                    SpotlightReason.NewEpisode -> "Watch"
                    SpotlightReason.Trending -> "Details"
                }
                Button(onClick = { open(title) }) {
                    if (pick.reason != SpotlightReason.Trending) {
                        AppIcon(R.drawable.ic_play, contentDescription = null, size = 18.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(label)
                }
                if (pick.reason == SpotlightReason.Trending) {
                    val saved = library.titles.any { it.title.id == title.id }
                    OutlinedButton(onClick = { onToggleWatchlist(title) }) {
                        AppIcon(if (saved) R.drawable.ic_check else R.drawable.ic_add, contentDescription = null, size = 18.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(if (saved) "In watchlist" else "Watchlist")
                    }
                }
            }
        }
    }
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
