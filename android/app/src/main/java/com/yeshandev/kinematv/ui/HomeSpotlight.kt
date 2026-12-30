package com.yeshandev.kinematv.ui

import androidx.compose.foundation.background
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.tv.material3.ButtonDefaults
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.yeshandev.kinematv.model.PlayTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.SideEffect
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
 * The top of Home: one title at a time over the whole screen. Root draws its backdrop
 * behind the top bar from [onArt]; this draws the words, the buttons and the dots.
 * It moves on to the next pick every few seconds while focus is elsewhere, and stays
 * put while focus is in it.
 */
@Composable
fun Spotlight(
    picks: List<SpotlightPick>,
    details: Map<String, TitleDetail>,
    library: LibraryData,
    open: (TitleRef) -> Unit,
    openResume: (TitleRef) -> Unit,
    play: (PlayTarget) -> Unit,
    onToggleWatchlist: (TitleRef) -> Unit,
    onFocused: () -> Unit,
    /** Whether focus is in the Spotlight, for Home's scrolling. */
    onInside: (Boolean) -> Unit,
    /** The backdrop of the pick on show, for Root to draw full screen. */
    onArt: (String?) -> Unit,
) {
    // A pick by the ID its details give, which it keeps once it is played or saved.
    fun idOf(p: SpotlightPick) = details[p.title.id]?.ref?.id ?: p.title.id
    var index by rememberSaveable { mutableIntStateOf(0) }
    var inside by remember { mutableStateOf(false) }
    val primary = remember { FocusRequester() }
    // Back from a page opened here lands on Play again, on the title that was opened.
    val target = LocalBackTarget.current
    val back = rememberBackFocus(HomeRow.Spotlight.name, { picks.map(::idOf) })
    var shownId by remember { mutableStateOf(target?.openedIn(HomeRow.Spotlight.name)?.id) }
    // The title on show stays on show when the picks around it change, as they do once one is played.
    val at = picks.indexOfFirst { it.title.id == shownId || idOf(it) == shownId }.takeIf { it >= 0 } ?: (index % picks.size)
    val pick = picks[at]
    SideEffect {
        shownId = idOf(pick)
        index = at
    }
    val showPick = { i: Int -> shownId = idOf(picks[i]) }
    val title = pick.title
    val detail = details[title.id]
    LaunchedEffect(detail?.background) { onArt(detail?.background) }
    // The next backdrop loads ahead, so moving on doesn't show an empty screen.
    val context = LocalContext.current
    val upcoming = details[picks[(at + 1) % picks.size].title.id]?.background
    LaunchedEffect(upcoming) { upcoming?.let { SingletonImageLoader.get(context).enqueue(ImageRequest.Builder(context).data(it).build()) } }
    LaunchedEffect(at, inside, picks) {
        if (inside || picks.size < 2) return@LaunchedEffect
        delay(SPOTLIGHT_ADVANCE_MS)
        showPick((at + 1) % picks.size)
    }
    // Each button keeps the whole Spotlight in view: moving along them would otherwise nudge the list.
    val keepInView = Modifier.onFocusChanged { if (it.isFocused) onFocused() }
    Box(Modifier.fillMaxWidth().height(SPOTLIGHT_HEIGHT).onFocusChanged { inside = it.hasFocus; onInside(it.hasFocus) }) {
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 36.dp).fillMaxWidth(0.5f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(pick.reason.label.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp), color = Palette.accentHigh)
            TitleLogo(title, detail)
            val facts = listOfNotNull(
                if (title.kind == Kind.Series) "Show" else "Movie",
                title.year,
                detail?.genres?.take(2)?.joinToString(", ")?.ifEmpty { null },
                detail?.rating ?: title.score?.label,
            )
            Text(facts.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium, color = Palette.text)
            val resume = library.resumePoint(title.id)
            // Paused partway, not left after a finished episode: that one goes on with the next.
            val resuming = pick.reason == SpotlightReason.Continue && resume != null
            if (resuming && resume != null) {
                val name = resume.season?.let { s -> resume.episode?.let { e -> detail?.episodes?.firstOrNull { it.season == s && it.episode == e }?.title } }
                // A show names the episode; a film gives its overview, one line.
                listOfNotNull(resume.episodeLabel, name).joinToString(" · ").ifEmpty { detail?.description }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Progress(resume.fraction ?: 0f, Modifier.width(160.dp))
                    resume.leftMs?.let { Text(timeLeft(it), style = MaterialTheme.typography.labelMedium, color = Palette.muted) }
                }
            } else {
                val line = if (pick.reason != SpotlightReason.Trending) nextLine(title, detail, library) else null
                (line ?: detail?.description)?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (line != null) Palette.text else Palette.text.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            // Coming in from the tabs or from Up next lands on Play, not the nearest button.
            Row(
                Modifier.focusProperties { onEnter = { runCatching { primary.requestFocus() } } }.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.buttons),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Play: carry on for something started, else straight to the sources of the film or the next episode.
                val start = if (!resuming) startOf(detail, library) else null
                val label = when {
                    resuming -> resume?.episodeLabel?.let { "Resume $it" } ?: "Resume"
                    pick.reason != SpotlightReason.Trending -> nextLabel(detail, library)?.let { "Play $it" } ?: "Play"
                    else -> start?.let { s -> s.season?.let { "Play ${episodeLabel(it, s.episode ?: 1)}" } } ?: "Play"
                }
                Button(
                    onClick = {
                        target?.note(HomeRow.Spotlight.name, idOf(pick), at)
                        when {
                            resuming -> openResume(title)
                            start != null -> play(start)
                            pick.reason == SpotlightReason.Continue -> openResume(title)
                            else -> open(title)
                        }
                    },
                    // Left from Play goes back a pick, as Right past the last button goes on to the next.
                    modifier = keepInView.height(ACTION_SIZE).focusRequester(primary).backFocus(back, back?.id.orEmpty()).onPreviewKeyEvent {
                        if (picks.size > 1 && it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft) {
                            showPick((at - 1 + picks.size) % picks.size)
                            true
                        } else false
                    },
                    shape = ButtonDefaults.shape(CircleShape),
                    colors = ButtonDefaults.colors(
                        containerColor = Glass,
                        contentColor = Palette.text,
                        focusedContainerColor = Palette.focus,
                        focusedContentColor = Palette.onFocus,
                    ),
                    contentPadding = PaddingValues(start = 20.dp, end = 24.dp),
                ) {
                    // Filling the height keeps the label in the middle; the library puts it at the top of a taller button.
                    Row(Modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_play_filled), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
                // Saved under the ID its details give, as the title's page saves it.
                val entry = if (library.titles.any { it.title.id == title.id }) title else details[title.id]?.ref ?: title
                val saved = library.titles.any { it.title.id == entry.id }
                RoundButton(
                    icon = if (saved) R.drawable.ic_check else R.drawable.ic_add,
                    label = if (saved) "In watchlist" else "Add to watchlist",
                    onClick = { onToggleWatchlist(entry) },
                    modifier = keepInView,
                )
                RoundButton(icon = R.drawable.ic_info, label = if (title.kind == Kind.Series) "Episodes and details" else "Details", onClick = { target?.note(HomeRow.Spotlight.name, idOf(pick), at); open(title) }, modifier = keepInView)
                if (picks.size > 1) {
                    // Right on the arrow keeps going: each press shows the next pick, with focus staying here.
                    RoundButton(
                        icon = R.drawable.ic_chevron_right,
                        label = "Next in Spotlight",
                        onClick = { showPick((at + 1) % picks.size) },
                        modifier = keepInView.onPreviewKeyEvent {
                            if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionRight) {
                                showPick((at + 1) % picks.size)
                                true
                            } else false
                        },
                    )
                }
            }
        }
        if (picks.size > 1) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)
                    .background(Palette.background.copy(alpha = 0.45f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                picks.indices.forEach { i ->
                    val on = i == at
                    Box(Modifier.size(width = if (on) 16.dp else 5.dp, height = 5.dp).background(if (on) Palette.text else Palette.text.copy(alpha = 0.4f), RoundedCornerShape(3.dp)))
                }
            }
        }
    }
}

/** The full-screen picture behind Home's top: the Spotlight's backdrop, moving up with the list and fading into the ground. */
@Composable
fun HomeBackdrop(art: String?, list: LazyListState?) {
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            val l = list
            // Only while the Spotlight is the list's first item on screen; it scrolls away with it.
            if (l == null || l.firstVisibleItemIndex > 0) alpha = 0f
            else translationY = -l.firstVisibleItemScrollOffset.toFloat()
            compositingStrategy = CompositingStrategy.Offscreen
        },
    ) {
        Crossfade(targetState = art, animationSpec = tween(500), label = "backdrop") { url ->
            if (url != null) {
                AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Palette.background.copy(alpha = 0.9f), 0.38f to Palette.background.copy(alpha = 0.55f), 0.68f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Palette.background.copy(alpha = 0.55f), 0.16f to Color.Transparent, 0.6f to Color.Transparent, 0.84f to Palette.background)))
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
            alignment = Alignment.BottomStart,
            onError = { failed = true },
            modifier = Modifier.size(width = 340.dp, height = 96.dp),
        )
    } else {
        Text(title.name, style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold), color = Palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The height of the Spotlight's buttons: Play and the round ones beside it match. */
private val ACTION_SIZE = 46.dp

/** The Spotlight's buttons at rest: clear enough that the picture shows through. */
private val Glass = Color.White.copy(alpha = 0.2f)

/** A round icon button over the backdrop: glass at rest, white when focused. */
@Composable
private fun RoundButton(icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(ACTION_SIZE),
        scale = IconButtonDefaults.scale(focusedScale = FOCUS_GROWTH),
        colors = IconButtonDefaults.colors(
            containerColor = Glass,
            contentColor = Palette.text,
            focusedContainerColor = Palette.focus,
            focusedContentColor = Palette.onFocus,
        ),
    ) {
        Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(20.dp))
    }
}

/** Where Play starts a title not begun: the film, or the episode to watch next. Null until it can be played by IMDb ID. */
private fun startOf(detail: TitleDetail?, library: LibraryData): PlayTarget? {
    val ref = detail?.ref?.takeIf { it.imdbId != null } ?: return null
    if (ref.kind == Kind.Movie) return PlayTarget(ref)
    val next = continuePoint(detail, library) ?: return null
    return PlayTarget(ref, next.season.toInt(), next.episode.toInt())
}

/** "S2 E7" for a show's next episode. */
private fun nextLabel(detail: TitleDetail?, library: LibraryData): String? =
    detail?.let { continuePoint(it, library) }?.let { episodeLabel(it.season.toInt(), it.episode.toInt()) }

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
val SPOTLIGHT_HEIGHT = 372.dp

private const val SPOTLIGHT_ADVANCE_MS = 8_000L

val WIDE_CARD_WIDTH = 216.dp

/** A poster's image height: [PosterCard] is 132 dp wide at 2:3. */
private val POSTER_HEIGHT = 198.dp
