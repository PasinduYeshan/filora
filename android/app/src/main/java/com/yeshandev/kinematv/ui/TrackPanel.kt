package com.yeshandev.kinematv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.DenseListItem
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.yeshandev.kinematv.R
import androidx.compose.foundation.focusable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import com.yeshandev.kinematv.core.Speed
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import com.yeshandev.kinematv.core.PictureFit
import com.yeshandev.kinematv.core.Subtitle
import com.yeshandev.kinematv.core.SyncKind
import com.yeshandev.kinematv.core.SyncOffset
import com.yeshandev.kinematv.core.languageName
import com.yeshandev.kinematv.data.SubtitleSize
import com.yeshandev.kinematv.data.SubtitleStyle
import kotlin.math.sign

/** A track in a side panel. `key` is the player track's ID, or null for "Off"; [value] sits at the row's end. */
class TrackRow(val key: Long?, val label: String, val value: String?, val selected: Boolean)

/** The list key of the Off row, whose track key is null. */
private const val OFF_KEY = -1L

/** How much of the screen's right side a side panel takes. */
internal val SIDE_PANEL_WIDTH = 404.dp

/** Shade from the right so the panel reads over any picture; it deepens between [from] and [to] of the width. */
@Composable
private fun RightShade(from: Float = 0.3f, to: Float = 0.55f, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    from to Color.Transparent,
                    to to Color.Black.copy(alpha = 0.85f),
                    1f to Color.Black.copy(alpha = 0.94f),
                ),
            ),
        contentAlignment = Alignment.CenterEnd,
    ) { content() }
}

/**
 * A panel on the right with the picture in view on the left: a title, its rows, and at the
 * bottom a line about the row focus is on. The line keeps its room, so rows never move.
 */
@Composable
private fun SidePanel(title: String, hint: String?, content: @Composable ColumnScope.() -> Unit) {
    // Only just before the panel: subtitles beside it keep their own white.
    RightShade(from = 0.5f, to = 0.58f) {
        Column(
            Modifier.fillMaxHeight().width(SIDE_PANEL_WIDTH).padding(top = 32.dp, bottom = 24.dp, end = 48.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Palette.text, modifier = Modifier.padding(start = 12.dp))
            Column(Modifier.weight(1f), content = content)
            Text(
                hint.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.accentHigh,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}

/** Where focus starts in the subtitles panel: the chosen track, or the row another panel was opened from. */
enum class SubtitlesFocus { Chosen, More, Find }

/** The rows with a value of their own, which say something about it at the bottom of the panel. */
private enum class Adjust { Size, Style, Timing, Picture }

/**
 * Subtitles over the picture: the tracks in the viewer's languages, [more] for the others
 * (null when there are none), the online search, then size, style and timing, which Left and
 * Right change at once. Those three stay in place however long the list is.
 * OK picks a track and the panel stays open; Back closes it.
 *
 * [images]: the track's subtitles are pictures, which size and style can't change.
 * [onLook] says whether focus is on size or style, so the player can show a sample line.
 */
@Composable
fun SubtitlesPanel(
    rows: List<TrackRow>,
    more: TrackRow?,
    style: SubtitleStyle,
    size: SubtitleSize,
    offsetMs: Long,
    images: Boolean,
    focus: SubtitlesFocus,
    firstFocus: FocusRequester,
    onPick: (Long?) -> Unit,
    onMore: () -> Unit,
    onFind: () -> Unit,
    onStyle: (SubtitleStyle) -> Unit,
    onSize: (SubtitleSize) -> Unit,
    onTiming: (Int) -> Unit,
    onTimingReset: () -> Unit,
    onLook: (Boolean) -> Unit,
) {
    var at by remember { mutableStateOf<Adjust?>(null) }
    fun Modifier.adjusts(row: Adjust) = onFocusChanged {
        if (it.isFocused) at = row else if (at == row) at = null
        if (row != Adjust.Timing) onLook(at == Adjust.Size || at == Adjust.Style)
    }
    DisposableEffect(Unit) { onDispose { onLook(false) } }
    val off = rows.firstOrNull { it.key == null }?.selected == true
    val hint = when (at) {
        Adjust.Size, Adjust.Style ->
            if (images) "This track's subtitles are pictures, so their size and style can't change."
            else "Changes as you go. Kept for everything you watch."
        Adjust.Timing -> when {
            offsetMs != 0L -> timingHint(SyncKind.Subtitles, offsetMs)
            off -> "Pick a track to see it move."
            else -> "Words before anyone speaks? Press ▶ to show them later."
        }
        else -> null
    }
    SidePanel("Subtitles", hint) {
        val chosen = when (focus) {
            SubtitlesFocus.Chosen -> rows.indexOfFirst { it.selected }.let { if (it >= 0) it else if (more?.selected == true) rows.size else 0 }
            SubtitlesFocus.More -> rows.size
            SubtitlesFocus.Find -> rows.size + if (more != null) 1 else 0
        }
        fun start(i: Int) = if (i == chosen) Modifier.focusRequester(firstFocus) else Modifier
        TrackList(rows, chosen, firstFocus, onPick, Modifier.weight(1f, fill = false)) {
            if (more != null) item(key = "more") { LineRow(more.label, more.value, start(rows.size), checked = more.selected, opens = true, onClick = onMore) }
            item(key = "find") { LineRow("Find online", null, start(rows.size + if (more != null) 1 else 0), opens = true, onClick = onFind) }
        }
        PanelDivider()
        ChoiceStep("Size", SubtitleSize.entries, size, { it.label }, Modifier.adjusts(Adjust.Size), onSize)
        Spacer(Modifier.height(ROW_GAP))
        ChoiceStep("Style", SubtitleStyle.entries, style, { it.label }, Modifier.adjusts(Adjust.Style), onStyle)
        Spacer(Modifier.height(ROW_GAP))
        TimingStep(SyncKind.Subtitles, offsetMs, Modifier.adjusts(Adjust.Timing), onTiming, onTimingReset)
    }
}

/** The subtitle tracks outside the viewer's languages, by name. Back returns to the subtitles panel. */
@Composable
fun MoreLanguagesPanel(rows: List<TrackRow>, firstFocus: FocusRequester, onPick: (Long?) -> Unit) {
    SidePanel("More languages", null) {
        // Only where focus starts: picking another track must not move the list.
        val chosen = remember { rows.indexOfFirst { it.selected }.coerceAtLeast(0) }
        TrackList(rows, chosen, firstFocus, onPick, Modifier.weight(1f))
    }
}

/** Audio tracks and their timing, over the picture. OK picks a track and the panel stays open; Back closes it. */
@Composable
fun AudioPanel(rows: List<TrackRow>, offsetMs: Long, firstFocus: FocusRequester, onPick: (Long) -> Unit, onTiming: (Int) -> Unit, onTimingReset: () -> Unit) {
    var timing by remember { mutableStateOf(false) }
    val hint = when {
        !timing -> null
        offsetMs != 0L -> timingHint(SyncKind.Audio, offsetMs)
        else -> "Lips move before you hear the words? Press ◀ so the sound comes sooner."
    }
    SidePanel("Audio", hint) {
        if (rows.isEmpty()) {
            Text("No audio tracks this TV can play.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(12.dp))
        } else {
            val chosen = rows.indexOfFirst { it.selected }.coerceAtLeast(0)
            TrackList(rows, chosen, firstFocus, { key -> key?.let(onPick) }, Modifier.weight(1f, fill = false))
        }
        PanelDivider()
        TimingStep(
            SyncKind.Audio,
            offsetMs,
            (if (rows.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier).onFocusChanged { timing = it.isFocused },
            onTiming,
            onTimingReset,
        )
    }
}

/** Track rows with a tick on the chosen one, starting scrolled to the row [chosen], which takes [firstFocus]. */
@Composable
private fun TrackList(
    rows: List<TrackRow>,
    chosen: Int,
    firstFocus: FocusRequester,
    onPick: (Long?) -> Unit,
    modifier: Modifier,
    after: LazyListScope.() -> Unit = {},
) {
    // Scrolled there from the start, so the row is composed and can take focus.
    val list = rememberLazyListState(initialFirstVisibleItemIndex = chosen)
    LazyColumn(modifier, state = list, verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
        itemsIndexed(rows, key = { _, row -> row.key ?: OFF_KEY }) { i, row ->
            LineRow(row.label, row.value, if (i == chosen) Modifier.focusRequester(firstFocus) else Modifier, checked = row.selected) { onPick(row.key) }
        }
        after()
    }
}

/** Between the rows of a side panel. */
private val ROW_GAP = 2.dp

@Composable
private fun PanelDivider() {
    Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.2f)))
}

/** A one-line row: a tick when it is the one in use, its name, a value at the end, and an arrow when it [opens] another panel. */
@Composable
private fun LineRow(label: String, value: String?, modifier: Modifier, checked: Boolean = false, opens: Boolean = false, onClick: () -> Unit) {
    DenseListItem(
        selected = false,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        leadingContent = {
            Box(Modifier.size(20.dp)) {
                if (checked) Icon(painterResource(R.drawable.ic_check), contentDescription = "In use", modifier = Modifier.size(20.dp))
            }
        },
        headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = if (value == null && !opens) null else {
            {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
                    if (opens) Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        },
        shape = ListItemDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Palette.text,
            focusedContainerColor = Palette.focus,
            focusedContentColor = Palette.onFocus,
        ),
        scale = ListItemDefaults.scale(focusedScale = 1f),
    )
}

/**
 * A row whose value Left and Right change in place (several steps at a time when held), with
 * an arrow at each side that fades where it can't go further. OK calls [onOk].
 */
@Composable
private fun StepRow(label: String, value: String, canLess: Boolean, canMore: Boolean, modifier: Modifier, onStep: (Int) -> Unit, onOk: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val content = if (focused) Palette.onFocus else Palette.text
    Row(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(if (focused) Palette.focus else Color.Transparent, RoundedCornerShape(8.dp))
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val steps = SyncOffset.stepsFor(event.nativeKeyEvent.repeatCount)
                when (event.key) {
                    Key.DirectionLeft -> { onStep(-steps); true }
                    Key.DirectionRight -> { onStep(steps); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onOk(); true }
                    else -> false
                }
            }
            .focusable()
            // The name lines up with the track names, past their ticks.
            .padding(start = 40.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = content, modifier = Modifier.weight(1f))
        StepArrow(-1f, content, canLess)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = content, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(112.dp))
        StepArrow(1f, content, canMore)
    }
}

@Composable
private fun StepArrow(side: Float, tint: Color, enabled: Boolean) {
    Icon(
        painterResource(R.drawable.ic_chevron_right),
        contentDescription = null,
        tint = tint.copy(alpha = if (enabled) 1f else 0.25f),
        modifier = Modifier.size(20.dp).graphicsLayer { scaleX = side },
    )
}

/** A [StepRow] over a few named choices; OK goes to the next one, and round to the first. */
@Composable
private fun <T> ChoiceStep(label: String, choices: List<T>, value: T, name: (T) -> String, modifier: Modifier, onPick: (T) -> Unit) {
    val i = choices.indexOf(value)
    StepRow(
        label,
        name(value),
        canLess = i > 0,
        canMore = i < choices.lastIndex,
        modifier = modifier,
        onStep = { steps -> choices[(i + steps.sign).coerceIn(0, choices.lastIndex)].let { if (it != value) onPick(it) } },
        onOk = { onPick(choices[(i + 1) % choices.size]) },
    )
}

/** A [StepRow] that moves the subtitles or the sound; OK puts them back as in the file. */
@Composable
private fun TimingStep(kind: SyncKind, offsetMs: Long, modifier: Modifier, onStep: (Int) -> Unit, onReset: () -> Unit) {
    StepRow("Timing", SyncOffset.label(offsetMs), offsetMs > -kind.maxMs, offsetMs < kind.maxMs, modifier, onStep, onReset)
}

private fun timingHint(kind: SyncKind, offsetMs: Long) = "${SyncOffset.describe(kind, offsetMs)}. OK puts it back to 0. Kept for this title."

@Composable
internal fun PanelRow(icon: Int?, primary: String, detail: String?, modifier: Modifier, onClick: () -> Unit) {
    DenseListItem(
        selected = false,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        leadingContent = {
            Box(Modifier.size(20.dp)) {
                if (icon != null) Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
            }
        },
        headlineContent = { Text(primary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = detail?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        shape = ListItemDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Palette.text,
            focusedContainerColor = Palette.focus,
            focusedContentColor = Palette.onFocus,
        ),
        scale = ListItemDefaults.scale(focusedScale = 1f),
    )
}

/** "Normal" at 1×, otherwise "1.05×". */
internal fun speedLabel(speed: Float): String = Speed.label(speed)

/**
 * Speed and picture fit on the right over the picture. The speed shows where it sits between
 * 0.25× and 2×, with quick choices under it: Left/Right step it by 0.05 and OK closes; a choice
 * picks and closes. Left/Right on Picture change the fit at once. Back closes.
 *
 * [fillSameAsFit] says Fill would look like Fit (the video has the screen's shape).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlaybackPanel(
    speed: Float,
    note: String?,
    fit: PictureFit,
    fillSameAsFit: Boolean,
    firstFocus: FocusRequester,
    onStep: (Float) -> Unit,
    onPick: (Float) -> Unit,
    onFit: (PictureFit) -> Unit,
    onDone: () -> Unit,
) {
    var at by remember { mutableStateOf<Adjust?>(null) }
    val hint = when {
        at == Adjust.Picture && fit == PictureFit.Fill && fillSameAsFit -> "Same as Fit for this video."
        at == Adjust.Picture -> "${fit.detail}. For this video only."
        else -> note ?: "◀ ▶ slower or faster by 0.05. The sound keeps its pitch."
    }
    SidePanel("Playback", hint) {
        Text("Speed", style = MaterialTheme.typography.titleSmall, color = Palette.muted, modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 8.dp))
        ValueStepper(
            value = speedLabel(speed),
            less = "Slower" to (speed > Speed.MIN),
            more = "Faster" to (speed < Speed.MAX),
            modifier = Modifier.focusRequester(firstFocus),
            onStep = { onStep(Speed.step(speed, it)) },
            onDone = onDone,
        )
        Spacer(Modifier.height(16.dp))
        SpeedScale(speed)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Speed.choices.forEach { s ->
                FilterChip(
                    selected = Speed.label(s) == Speed.label(speed),
                    onClick = { onPick(s) },
                    colors = chipColors(),
                    scale = chipScale(),
                ) { Text(speedLabel(s), maxLines = 1) }
            }
        }
        Spacer(Modifier.height(12.dp))
        PanelDivider()
        ChoiceStep(
            "Picture",
            PictureFit.entries,
            fit,
            { it.label },
            Modifier.onFocusChanged { if (it.isFocused) at = Adjust.Picture else if (at == Adjust.Picture) at = null },
            onFit,
        )
    }
}

/**
 * A value between − and +, such as the speed. Focused, Left and Right step it (−1 or +1
 * to [onStep]) and OK calls [onDone]. [less] and [more] name each side and say whether it
 * can go further.
 */
@Composable
internal fun ValueStepper(
    value: String,
    less: Pair<String, Boolean>,
    more: Pair<String, Boolean>,
    modifier: Modifier,
    onStep: (Int) -> Unit,
    onDone: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val content = if (focused) Palette.onFocus else Palette.text
    Row(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(if (focused) Palette.focus else Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> { onStep(-1); true }
                    Key.DirectionRight -> { onStep(1); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onDone(); true }
                    else -> false
                }
            }
            .focusable()
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepMark(R.drawable.ic_remove, less.first, content, enabled = less.second)
        Text(value, style = MaterialTheme.typography.titleLarge, color = content, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        StepMark(R.drawable.ic_add, more.first, content, enabled = more.second)
    }
}

@Composable
private fun StepMark(icon: Int, label: String, tint: Color, enabled: Boolean) {
    Box(Modifier.size(36.dp).background(tint.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = label, tint = if (enabled) tint else tint.copy(alpha = 0.3f), modifier = Modifier.size(18.dp))
    }
}

/** Where the speed sits between the slowest and fastest, marked at 0.5×, Normal and 1.5×. */
@Composable
private fun SpeedScale(speed: Float) {
    fun at(s: Float) = (s - Speed.MIN) / (Speed.MAX - Speed.MIN)
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(16.dp)) {
            val mid = size.height / 2
            val track = 6.dp.toPx()
            val x = size.width * at(speed)
            drawLine(Color.White.copy(alpha = 0.18f), Offset(0f, mid), Offset(size.width, mid), track, StrokeCap.Round)
            drawLine(Palette.accent, Offset(0f, mid), Offset(x, mid), track, StrokeCap.Round)
            listOf(0.5f, 1f, 1.5f).forEach { s ->
                val mx = size.width * at(s)
                drawLine(Color.White.copy(alpha = 0.45f), Offset(mx, mid - 5.dp.toPx()), Offset(mx, mid + 5.dp.toPx()), 2.dp.toPx())
            }
            drawCircle(Palette.text, 8.dp.toPx(), Offset(x, mid))
        }
        Box(Modifier.fillMaxWidth()) {
            Text("0.25×", style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier.align(Alignment.CenterStart))
            Text("Normal", style = MaterialTheme.typography.labelSmall, color = Palette.text, modifier = Modifier.align(BiasAlignment(at(1f) * 2 - 1, 0f)))
            Text("2×", style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier.align(Alignment.CenterEnd))
        }
    }
}

sealed interface SubtitleSearch {
    data object Searching : SubtitleSearch
    data class Failed(val message: String, val settings: Boolean = false) : SubtitleSearch
    data class Found(val results: List<Subtitle>, val downloading: ULong? = null, val error: String? = null) : SubtitleSearch
}

/** OpenSubtitles results for what is playing, best first. OK downloads and shows one. */
@Composable
fun SubtitleSearchPanel(
    what: String,
    languages: String,
    state: SubtitleSearch,
    firstFocus: FocusRequester,
    onPick: (Subtitle) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    RightShade {
        Column(
            Modifier.fillMaxHeight().fillMaxWidth(0.5f).padding(top = 40.dp, bottom = 32.dp, end = 48.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Subtitles for $what", style = MaterialTheme.typography.titleMedium, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("From OpenSubtitles in $languages", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
            when (state) {
                SubtitleSearch.Searching -> Text("Searching…", style = MaterialTheme.typography.bodyMedium, color = Palette.text)
                is SubtitleSearch.Failed -> {
                    Text(state.message, style = MaterialTheme.typography.bodyMedium, color = Palette.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.buttons)) {
                        if (!state.settings) {
                            OutlinedButton(onClick = onRetry, modifier = Modifier.focusRequester(firstFocus)) { Text("Try again") }
                            OutlinedButton(onClick = onBack) { Text("Back") }
                        } else {
                            OutlinedButton(onClick = onBack, modifier = Modifier.focusRequester(firstFocus)) { Text("Back") }
                        }
                    }
                }
                is SubtitleSearch.Found -> {
                    state.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.error) }
                    if (state.results.isEmpty()) {
                        Text("No subtitles found in these languages. Add languages in Settings › Subtitles and audio.", style = MaterialTheme.typography.bodyMedium, color = Palette.text)
                        OutlinedButton(onClick = onBack, modifier = Modifier.focusRequester(firstFocus)) { Text("Back") }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        itemsIndexed(state.results, key = { _, s -> s.fileId.toLong() }) { i, s ->
                            val busy = state.downloading == s.fileId
                            PanelRow(
                                icon = null,
                                primary = resultTitle(s),
                                detail = if (busy) "Downloading…" else resultDetail(s),
                                modifier = if (i == 0) Modifier.focusRequester(firstFocus) else Modifier,
                            ) { if (state.downloading == null) onPick(s) }
                        }
                    }
                }
            }
        }
    }
}

private fun resultTitle(s: Subtitle): String {
    val parts = mutableListOf(languageName(s.language) ?: s.language.uppercase())
    if (s.hearingImpaired) parts += "SDH"
    if (s.foreignPartsOnly) parts += "Foreign parts only"
    if (s.moviehashMatch) parts += "Matches this file"
    return parts.joinToString(" · ")
}

private fun resultDetail(s: Subtitle): String {
    val parts = mutableListOf<String>()
    s.release.trim().ifEmpty { s.fileName }?.let { parts += it }
    if (s.aiTranslated) parts += "AI translated"
    parts += when {
        s.downloadCount >= 1_000_000u -> "${s.downloadCount / 1_000_000u}M downloads"
        s.downloadCount >= 1_000u -> "${s.downloadCount / 1_000u}k downloads"
        else -> "${s.downloadCount} downloads"
    }
    return parts.joinToString(" · ")
}
