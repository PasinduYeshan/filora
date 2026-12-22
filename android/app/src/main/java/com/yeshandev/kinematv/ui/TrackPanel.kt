package com.yeshandev.kinematv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import com.yeshandev.kinematv.core.PictureFit
import com.yeshandev.kinematv.core.Subtitle
import com.yeshandev.kinematv.core.SyncKind
import com.yeshandev.kinematv.core.SyncOffset
import com.yeshandev.kinematv.core.languageName

/** A row in the track panel. `key` is the player track's ID, or null for "Off". */
class TrackRow(val key: Long?, val primary: String, val detail: String?, val selected: Boolean)

/** The list key of the Off row, whose track key is null. */
private const val OFF_KEY = -1L

/** Shade from the right so the panel reads over any picture. */
@Composable
private fun RightShade(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    0.3f to Color.Transparent,
                    0.55f to Color.Black.copy(alpha = 0.85f),
                    1f to Color.Black.copy(alpha = 0.94f),
                ),
            ),
        contentAlignment = Alignment.CenterEnd,
    ) { content() }
}

/** Where focus starts in the track panel: the chosen subtitle, or the row a side panel was opened from. */
enum class TracksFocus { Subtitle, Picture, Sync }

/**
 * Audio and subtitles in two centred columns over the dimmed picture, with a Picture row
 * under the audio and a Sync row under both; those two open their own panels at the side.
 * OK picks a track and the panel stays open; Back closes it.
 */
@Composable
fun TracksPanel(
    header: String,
    subtitles: List<TrackRow>,
    audio: List<TrackRow>,
    styleLabel: String,
    syncLabel: String,
    pictureLabel: String,
    focus: TracksFocus,
    firstFocus: FocusRequester,
    onSubtitle: (Long?) -> Unit,
    onAudio: (Long) -> Unit,
    onSearch: () -> Unit,
    onStyle: () -> Unit,
    onSync: () -> Unit,
    onPicture: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color(0xDB08090C))) {
        Column(
            Modifier.fillMaxSize().padding(top = 40.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Text(header, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(56.dp)) {
                Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Audio", style = MaterialTheme.typography.titleLarge, color = Palette.text, modifier = Modifier.padding(start = 16.dp))
                    if (audio.isEmpty()) {
                        Text("No audio tracks this TV can play.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(start = 16.dp))
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        itemsIndexed(audio, key = { _, row -> row.key ?: OFF_KEY }) { _, row -> Choice(row, Modifier) { row.key?.let(onAudio) } }
                        item(key = "divider") {
                            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Color(0xFF2A2D35)))
                        }
                        item(key = "picture") {
                            PanelRow(
                                R.drawable.ic_picture,
                                "Picture",
                                pictureLabel,
                                if (focus == TracksFocus.Picture) Modifier.focusRequester(firstFocus) else Modifier,
                                onPicture,
                            )
                        }
                    }
                }
                Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Subtitles", style = MaterialTheme.typography.titleLarge, color = Palette.text, modifier = Modifier.padding(start = 16.dp))
                    val focusAt = if (focus != TracksFocus.Subtitle) -1 else subtitles.indexOfFirst { it.selected }.coerceAtLeast(0)
                    // Start scrolled to the row taking focus, so it is composed and can take it.
                    val list = rememberLazyListState(initialFirstVisibleItemIndex = focusAt.coerceAtLeast(0))
                    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        itemsIndexed(subtitles, key = { _, row -> row.key ?: OFF_KEY }) { i, row ->
                            Choice(row, if (i == focusAt) Modifier.focusRequester(firstFocus) else Modifier) { onSubtitle(row.key) }
                        }
                        item {
                            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Color(0xFF2A2D35)))
                        }
                        item { PanelRow(R.drawable.ic_search, "Find more online", "OpenSubtitles", Modifier, onSearch) }
                        item { PanelRow(R.drawable.ic_captions, "Style", styleLabel, Modifier, onStyle) }
                    }
                }
            }
            // Subtitle and audio timing together, under both columns.
            Box(Modifier.width(696.dp)) {
                PanelRow(R.drawable.ic_timing, "Sync", syncLabel, if (focus == TracksFocus.Sync) Modifier.focusRequester(firstFocus) else Modifier, onSync)
            }
        }
    }
}

@Composable
private fun Choice(row: TrackRow, modifier: Modifier, onClick: () -> Unit) {
    PanelRow(if (row.selected) R.drawable.ic_check else null, row.primary, row.detail, modifier, onClick)
}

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

/** One row of the Sync panel: what it moves, its track, and its value. */
class SyncLine(val kind: SyncKind, val title: String, val track: String, val offsetMs: Long, val hint: String)

/**
 * Subtitle and audio timing on the right, so the picture and its subtitles stay in view on the
 * left while they move. On a row, Left and Right move it earlier or later (held, faster) and OK
 * closes; Up and Down move between the rows and the buttons. Back returns to the track panel.
 */
@Composable
fun SyncPanel(lines: List<SyncLine>, focusRow: Int, firstFocus: FocusRequester, onStep: (SyncKind, Int) -> Unit, onReset: () -> Unit, onDone: () -> Unit) {
    var focused by remember { mutableIntStateOf(focusRow) }
    RightShade {
        Column(
            Modifier.fillMaxHeight().width(SIDE_PANEL_WIDTH).padding(top = 40.dp, bottom = 32.dp, end = 48.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Sync", style = MaterialTheme.typography.titleLarge, color = Palette.text)
                Text("Match the subtitles and sound to the picture.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
            }
            lines.forEachIndexed { i, line ->
                SyncRow(
                    line,
                    (if (i == focusRow) Modifier.focusRequester(firstFocus) else Modifier).onFocusChanged { if (it.isFocused) focused = i },
                    onStep = { onStep(line.kind, it) },
                    onDone = onDone,
                )
            }
            lines.getOrNull(focused)?.let { Text(it.hint, style = MaterialTheme.typography.bodyMedium, color = Palette.text) }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.buttons)) {
                OutlinedButton(
                    onClick = {
                        onReset()
                        // The button turns off at 0: focus goes back to the first row.
                        firstFocus.requestFocus()
                    },
                    enabled = lines.any { it.offsetMs != 0L },
                ) { Text("Reset both") }
                OutlinedButton(onClick = onDone) { Text("Done") }
            }
            Text("Kept for this title  ·  ◀ ▶ change  ·  ▲ ▼ move", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
        }
    }
}

/** A Sync row: large with its stepper and scale when focused, one line otherwise. */
@Composable
private fun SyncRow(line: SyncLine, modifier: Modifier, onStep: (Int) -> Unit, onDone: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val content = if (focused) Palette.onFocus else Palette.text
    val muted = if (focused) Palette.onFocus.copy(alpha = 0.7f) else Palette.muted
    Column(
        modifier
            .fillMaxWidth()
            .background(if (focused) Palette.focus else Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val steps = SyncOffset.stepsFor(event.nativeKeyEvent.repeatCount)
                when (event.key) {
                    Key.DirectionLeft -> { onStep(-steps); true }
                    Key.DirectionRight -> { onStep(steps); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onDone(); true }
                    else -> false
                }
            }
            .focusable()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(line.title, style = MaterialTheme.typography.titleMedium, color = content, modifier = Modifier.weight(1f))
            if (focused) {
                Text(line.track, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(SyncOffset.label(line.offsetMs), style = MaterialTheme.typography.titleMedium, color = content)
            }
        }
        if (focused) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepMark(R.drawable.ic_remove, "Earlier", content, enabled = line.offsetMs > -line.kind.maxMs)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(SyncOffset.label(line.offsetMs), style = MaterialTheme.typography.headlineMedium, color = content)
                    Text(SyncOffset.describe(line.kind, line.offsetMs), style = MaterialTheme.typography.bodySmall, color = muted)
                }
                StepMark(R.drawable.ic_add, "Later", content, enabled = line.offsetMs < line.kind.maxMs)
            }
            SyncScale(line.offsetMs.toFloat() / line.kind.maxMs, content)
        } else {
            Text(
                listOf(line.track, SyncOffset.describe(line.kind, line.offsetMs)).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Where a value sits between earliest (-1) and latest (1), drawn out from 0 in the middle. */
@Composable
private fun SyncScale(at: Float, tint: Color) {
    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        val mid = size.height / 2
        val x0 = size.width / 2
        val x = x0 + x0 * at.coerceIn(-1f, 1f)
        drawLine(tint.copy(alpha = 0.2f), Offset(0f, mid), Offset(size.width, mid), 2.dp.toPx())
        drawLine(tint.copy(alpha = 0.5f), Offset(x0, mid - 6.dp.toPx()), Offset(x0, mid + 6.dp.toPx()), 2.dp.toPx())
        drawLine(Palette.accent, Offset(x0, mid), Offset(x, mid), 4.dp.toPx(), StrokeCap.Round)
        drawCircle(Palette.accent, 7.dp.toPx(), Offset(x, mid))
    }
}

/**
 * The picture's fit on the right, with the picture in view on the left. Moving onto a
 * choice applies it at once, so each can be seen; OK closes and Back returns to the
 * track panel. [fillSameAsFit] says Fill would look like Fit (the video has the screen's
 * shape), so its line says so.
 */
@Composable
fun PicturePanel(fit: PictureFit, fillSameAsFit: Boolean, firstFocus: FocusRequester, onFit: (PictureFit) -> Unit, onDone: () -> Unit) {
    RightShade {
        Column(
            Modifier.fillMaxHeight().width(SIDE_PANEL_WIDTH).padding(top = 40.dp, bottom = 32.dp, end = 48.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Picture", style = MaterialTheme.typography.titleLarge, color = Palette.text, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
            PictureFit.entries.forEach { f ->
                val detail = if (f == PictureFit.Fill && fillSameAsFit) "Same as Fit for this video" else f.detail
                PanelRow(
                    if (f == fit) R.drawable.ic_check else null,
                    f.label,
                    detail,
                    (if (f == fit) Modifier.focusRequester(firstFocus) else Modifier).onFocusChanged { if (it.isFocused) onFit(f) },
                    onDone,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                "Changes as you move  ·  OK closes\nFor this title only.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.muted,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

/** How much of the screen's right side the speed, timing and picture panels take. */
internal val SIDE_PANEL_WIDTH = 404.dp

/** "Normal" at 1×, otherwise "1.05×". */
internal fun speedLabel(speed: Float): String = Speed.label(speed)

/**
 * Playback speed on the right over the picture: the speed, where it sits between 0.25× and 2×,
 * and quick choices under it. On the speed, Left/Right step by 0.05 and OK closes; Down
 * reaches the choices, which pick and close. Back closes.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SpeedPanel(speed: Float, note: String?, firstFocus: FocusRequester, onStep: (Float) -> Unit, onPick: (Float) -> Unit, onDone: () -> Unit) {
    RightShade {
        Column(
            Modifier.fillMaxHeight().width(SIDE_PANEL_WIDTH).padding(top = 40.dp, bottom = 32.dp, end = 48.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Playback speed", style = MaterialTheme.typography.titleLarge, color = Palette.text, modifier = Modifier.weight(1f))
                if (note == null) Text("Sound keeps its pitch", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
            }
            if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
            ValueStepper(
                value = speedLabel(speed),
                less = "Slower" to (speed > Speed.MIN),
                more = "Faster" to (speed < Speed.MAX),
                modifier = Modifier.focusRequester(firstFocus),
                onStep = { onStep(Speed.step(speed, it)) },
                onDone = onDone,
            )
            SpeedScale(speed)
            Text("◀ ▶ slower or faster by 0.05  ·  ▼ quick choices", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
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
        }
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
