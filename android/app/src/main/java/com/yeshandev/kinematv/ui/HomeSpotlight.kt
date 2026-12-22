package com.yeshandev.kinematv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.yeshandev.kinematv.R
import com.yeshandev.kinematv.data.LibraryData
import com.yeshandev.kinematv.data.continuePoint
import com.yeshandev.kinematv.data.episodeLabel
import com.yeshandev.kinematv.data.resumePoint
import com.yeshandev.kinematv.data.timeLeft
import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.TitleDetail
import com.yeshandev.kinematv.model.TitleRef
import kotlinx.coroutines.delay

/** Why a title is in the Spotlight, which decides its buttons. */
enum class SpotlightReason(val label: String) {
    Continue("Pick up where you left off"),
    NewEpisode("New episode"),
    Trending("Trending this week"),
}

data class SpotlightPick(val title: TitleRef, val reason: SpotlightReason)

/**
 * The top of Home: one title at a time, with its backdrop, what it is and a way to
 * play it. The arrow button moves to the next pick. The backdrop changes only then,
 * not as focus moves, so the TV redraws one large image per press at most.
 */
@Composable
fun Spotlight(
    picks: List<SpotlightPick>,
    details: Map<String, TitleDetail>,
    library: LibraryData,
    open: (TitleRef) -> Unit,
    openResume: (TitleRef) -> Unit,
    onToggleWatchlist: (TitleRef) -> Unit,
    primary: FocusRequester,
    onFocused: () -> Unit,
    /** Whether focus is in the Spotlight, for Home's scrolling. */
    onInside: (Boolean) -> Unit,
) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val pick = picks[index % picks.size]
    val title = pick.title
    val detail = details[title.id]
    // Each button keeps the whole Spotlight in view: moving along them would otherwise nudge the list.
    val keepInView = Modifier.onFocusChanged { if (it.isFocused) onFocused() }
    Box(Modifier.fillMaxWidth().height(SPOTLIGHT_HEIGHT).onFocusChanged { onInside(it.hasFocus) }) {
        detail?.background?.let { backdrop ->
            // One layer for the image and both fades, as on the title page.
            Box(
                Modifier.align(Alignment.TopEnd).fillMaxWidth(0.68f).fillMaxHeight()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
            ) {
                AsyncImage(
                    model = backdrop,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Palette.background, 0.4f to Palette.background.copy(alpha = 0.6f), 0.8f to Color.Transparent)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Palette.background)))
            }
        }
        Column(
            Modifier.padding(start = 48.dp, top = 8.dp).fillMaxWidth(0.55f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(pick.reason.label.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp), color = Palette.accentHigh)
            Text(title.name, style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold), color = Palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val facts = listOfNotNull(title.year, detail?.genres?.take(2)?.joinToString(", ")?.ifEmpty { null }, detail?.rating ?: title.score?.label)
            if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
            val resume = library.resumePoint(title.id)
            if (pick.reason == SpotlightReason.Continue && resume != null) {
                val name = resume.season?.let { s -> resume.episode?.let { e -> detail?.episodes?.firstOrNull { it.season == s && it.episode == e }?.title } }
                // A show names the episode; a film gives its overview, one line.
                Text(
                    listOfNotNull(resume.episodeLabel, name).joinToString(" · ").ifEmpty { detail?.description ?: "" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (resume.episodeLabel != null) Palette.text else Palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Progress(resume.fraction ?: 0f, Modifier.width(160.dp))
                    resume.leftMs?.let { Text(timeLeft(it), style = MaterialTheme.typography.labelMedium, color = Palette.muted) }
                }
            } else {
                val line = if (pick.reason == SpotlightReason.NewEpisode) nextLine(title, detail, library) else null
                Text(
                    line ?: detail?.description ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (line != null) Palette.text else Palette.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(2.dp))
            // Coming in from the tabs or from Up next lands on the main button, not the nearest one.
            Row(
                Modifier.focusProperties { onEnter = { runCatching { primary.requestFocus() } } }.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.buttons),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (pick.reason) {
                    SpotlightReason.Continue, SpotlightReason.NewEpisode -> {
                        val label = when {
                            pick.reason == SpotlightReason.NewEpisode -> "Play"
                            resume?.episodeLabel != null -> "Resume ${resume.episodeLabel}"
                            else -> "Resume"
                        }
                        Button(onClick = { openResume(title) }, modifier = keepInView.focusRequester(primary)) {
                            Icon(painterResource(R.drawable.ic_play), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(label)
                        }
                        OutlinedButton(onClick = { open(title) }, modifier = keepInView) { Text(if (title.kind == Kind.Series) "Episodes" else "Details") }
                    }
                    SpotlightReason.Trending -> {
                        Button(onClick = { open(title) }, modifier = keepInView.focusRequester(primary)) { Text("Details") }
                        val saved = library.titles.any { it.title.id == title.id }
                        OutlinedButton(onClick = { onToggleWatchlist(title) }, modifier = keepInView) {
                            Icon(painterResource(if (saved) R.drawable.ic_check else R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (saved) "In watchlist" else "Watchlist")
                        }
                    }
                }
                if (picks.size > 1) {
                    IconButton(
                        onClick = { index = (index + 1) % picks.size },
                        modifier = keepInView,
                        colors = IconButtonDefaults.colors(focusedContainerColor = Palette.focus, focusedContentColor = Palette.onFocus),
                    ) {
                        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "Next in Spotlight")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(start = 4.dp)) {
                        picks.indices.forEach { i ->
                            val on = i == index % picks.size
                            Box(Modifier.size(width = if (on) 18.dp else 6.dp, height = 4.dp).background(if (on) Palette.text else Palette.muted.copy(alpha = 0.5f), RoundedCornerShape(2.dp)))
                        }
                    }
                }
            }
        }
    }
}

/** "S2 E7 · Episode name" for the next episode of a show, or null when it isn't known yet. */
private fun nextLine(title: TitleRef, detail: TitleDetail?, library: LibraryData): String? {
    val at = detail?.let { continuePoint(it, library) } ?: return null
    val name = detail.episodes.firstOrNull { it.season == at.season.toInt() && it.episode == at.episode.toInt() }?.title
    return listOfNotNull(episodeLabel(at.season.toInt(), at.episode.toInt()), name).joinToString(" · ").takeIf { title.kind == Kind.Series }
}

@Composable
private fun Progress(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.height(5.dp).background(Palette.outline, RoundedCornerShape(3.dp))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(5.dp).background(Palette.accent, RoundedCornerShape(3.dp)))
    }
}

/**
 * Where a title in Up next stands, for its wide card: the episode, its name and the
 * time left, else the next episode. [detail] is null until it loads.
 */
fun upNextInfo(library: LibraryData, title: TitleRef, detail: TitleDetail?): PosterInfo {
    val r = library.resumePoint(title.id)
    if (r != null) {
        val name = r.season?.let { s -> r.episode?.let { e -> detail?.episodes?.firstOrNull { it.season == s && it.episode == e }?.title } }
        return PosterInfo(progress = r.fraction, caption = listOfNotNull(r.episodeLabel, name, r.leftMs?.let(::timeLeft)).joinToString(" · ").ifEmpty { null })
    }
    return PosterInfo(caption = nextLine(title, detail, library)?.let { "Next: $it" })
}

/** The still for a title's wide card: the episode it is at, else its backdrop. Null draws the poster. */
fun upNextStill(library: LibraryData, title: TitleRef, detail: TitleDetail?): String? {
    if (detail == null) return null
    val r = library.resumePoint(title.id)
    val (s, e) = when {
        r?.season != null && r.episode != null -> r.season to r.episode
        else -> continuePoint(detail, library)?.let { it.season.toInt() to it.episode.toInt() } ?: (null to null)
    }
    val still = detail.episodes.firstOrNull { it.season == s && it.episode == e }?.thumbnail
    return still ?: detail.background
}

/** A 16:9 card for Up next: the still, a progress bar, the name and where it stands. */
@Composable
fun WideCard(
    title: TitleRef,
    image: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    info: PosterInfo = PosterInfo(),
    onLongClick: (() -> Unit)? = null,
) {
    val prefetch = LocalPrefetch.current
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused) {
            delay(400)
            prefetch(title)
        }
    }
    Column(modifier.width(WIDE_CARD_WIDTH)) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).onFocusChanged { focused = it.isFocused },
            shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
            scale = CardDefaults.scale(focusedScale = 1.06f),
        ) {
            Box(Modifier.fillMaxSize().background(Palette.surfaceHigh)) {
                Text(title.name, modifier = Modifier.align(Alignment.Center).padding(8.dp), style = MaterialTheme.typography.labelLarge, color = Palette.muted, maxLines = 2)
                val model = image ?: title.poster
                if (model != null) {
                    AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                val p = info.progress
                if (p != null && p > 0f) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(6.dp).background(Palette.background.copy(alpha = 0.75f))) {
                        Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).height(6.dp).background(if (focused) Palette.accentHigh else Palette.accent))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(title.name, style = MaterialTheme.typography.bodySmall, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        info.caption?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** A Top 10 place: a large outlined number with the poster over its right edge. */
@Composable
fun RankedPoster(rank: Int, poster: @Composable (Modifier) -> Unit) {
    Row {
        Box(Modifier.height(POSTER_HEIGHT), contentAlignment = Alignment.BottomStart) {
            Text(
                "$rank",
                style = TextStyle(fontSize = 112.sp, lineHeight = 112.sp, fontWeight = FontWeight.Black, letterSpacing = (-6).sp, drawStyle = Stroke(width = 4f)),
                color = Palette.muted,
                modifier = Modifier.offset(y = 4.dp),
            )
        }
        poster(Modifier.offset(x = (-20).dp))
    }
}

/** The Spotlight's height, so the row under it starts in the same place for every pick. */
val SPOTLIGHT_HEIGHT = 250.dp

val WIDE_CARD_WIDTH = 216.dp

/** A poster's image height: [PosterCard] is 132 dp wide at 2:3. */
private val POSTER_HEIGHT = 198.dp
