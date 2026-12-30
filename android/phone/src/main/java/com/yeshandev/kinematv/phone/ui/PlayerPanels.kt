package com.yeshandev.kinematv.phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yeshandev.kinematv.core.PictureFit
import com.yeshandev.kinematv.core.Speed
import com.yeshandev.kinematv.core.SyncKind
import com.yeshandev.kinematv.core.SyncOffset
import com.yeshandev.kinematv.data.SubtitleSize
import com.yeshandev.kinematv.data.SubtitleStyle
import com.yeshandev.kinematv.phone.R
import kotlin.math.sign
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A track in a panel; the null [key] is Off. */
internal class TrackRow(val key: Long?, val label: String, val value: String?, val selected: Boolean)

private val PANEL_WIDTH = 340.dp
/** Rows are at least this tall, to be easy to tap. */
private val ROW_HEIGHT = 48.dp
/** Where a row's name starts, past the tick. */
private val NAME_START = 48.dp

/**
 * A panel at the right with the video in view on the left: a title, then rows that scroll.
 * [onBack] returns to the panel it was opened from; [onClose] goes back to the video, as a
 * tap on the video does. [onWidth] says how much of the screen it covers, in pixels.
 */
@Composable
internal fun BoxScope.SidePanel(
    title: String,
    onClose: () -> Unit,
    onWidth: (Int) -> Unit,
    onBack: (() -> Unit)? = null,
    /** The row to start scrolled to. */
    startAt: Int = 0,
    rows: LazyListScope.() -> Unit,
) {
    Column(
        Modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .onSizeChanged { onWidth(it.width) }
            .background(Palette.background.copy(alpha = 0.92f))
            // Taps between the rows are not taps on the video.
            .pointerInput(Unit) { detectTapGestures { } }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
            .width(PANEL_WIDTH),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, contentDescription = "Back to subtitles", tint = Palette.text) }
            } else {
                Spacer(Modifier.width(16.dp))
            }
            Text(title, style = MaterialTheme.typography.titleLarge, color = Palette.text, modifier = Modifier.weight(1f).semantics { heading() })
            IconButton(onClick = onClose) { AppIcon(R.drawable.ic_close, contentDescription = "Close", tint = Palette.text) }
        }
        LazyColumn(Modifier.weight(1f), state = rememberLazyListState(startAt), contentPadding = PaddingValues(bottom = 12.dp), content = rows)
    }
}

/**
 * The tracks in the viewer's languages, [more] for the others (null when there are none), the
 * online search, then size, style and timing, which change on the video at once.
 * [images]: the track's subtitles are pictures, which size and style can't change.
 */
internal fun LazyListScope.subtitleRows(
    tracks: List<TrackRow>,
    more: TrackRow?,
    style: SubtitleStyle,
    size: SubtitleSize,
    offsetMs: Long,
    images: Boolean,
    onPick: (Long?) -> Unit,
    onMore: () -> Unit,
    onFind: () -> Unit,
    onStyle: (SubtitleStyle) -> Unit,
    onSize: (SubtitleSize) -> Unit,
    onTiming: (Int) -> Unit,
    onTimingReset: () -> Unit,
) {
    trackRows(tracks, onPick)
    if (more != null) item(key = "more") { OpenRow(more.label, more.value, more.selected, onMore) }
    item(key = "find") { OpenRow("Find online", null, false, onFind) }
    item(key = "line") { PanelDivider() }
    if (images) {
        item(key = "images") { PanelNote("This track's subtitles are pictures, so their size and style can't change.") }
    } else {
        item(key = "size") { ChoiceStep("Size", SubtitleSize.entries, size, { it.label }, "Smaller subtitles", "Larger subtitles", onSize) }
        item(key = "style") { ChoiceStep("Style", SubtitleStyle.entries, style, { it.label }, "Previous style", "Next style", onStyle) }
    }
    item(key = "timing") { TimingStep(SyncKind.Subtitles, offsetMs, onTiming, onTimingReset) }
}

/** Rows to pick a track from, with a tick on the one in use. */
internal fun LazyListScope.trackRows(tracks: List<TrackRow>, onPick: (Long?) -> Unit) {
    items(tracks, key = { it.key ?: "off" }) { PickRow(it.label, it.value, it.selected) { onPick(it.key) } }
}

/** Audio tracks and their timing. */
internal fun LazyListScope.audioRows(tracks: List<TrackRow>, offsetMs: Long, onPick: (Long) -> Unit, onTiming: (Int) -> Unit, onTimingReset: () -> Unit) {
    if (tracks.isEmpty()) item(key = "none") { PanelNote("No audio tracks this phone can play.") }
    else trackRows(tracks) { key -> key?.let(onPick) }
    item(key = "line") { PanelDivider() }
    item(key = "timing") { TimingStep(SyncKind.Audio, offsetMs, onTiming, onTimingReset) }
}

/**
 * The usual speeds to pick from, then a finer speed and the picture's fit.
 * [fillSameAsFit] says Fill would look like Fit (the video has the screen's shape).
 */
internal fun LazyListScope.playbackRows(speed: Float, fit: PictureFit, fillSameAsFit: Boolean, onSpeed: (Float) -> Unit, onFit: (PictureFit) -> Unit) {
    item(key = "speed") {
        Text("Speed", style = MaterialTheme.typography.titleSmall, color = Palette.muted, modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
    }
    items(Speed.choices, key = { "speed$it" }) { s -> PickRow(Speed.label(s), null, Speed.label(s) == Speed.label(speed)) { onSpeed(s) } }
    item(key = "line") { PanelDivider() }
    item(key = "fine") {
        StepRow("Fine-tune", Speed.label(speed), "Slower", "Faster", speed > Speed.MIN, speed < Speed.MAX) { onSpeed(Speed.step(speed, it)) }
    }
    item(key = "picture") {
        Column {
            ChoiceStep("Picture", PictureFit.entries, fit, { it.label }, "Show more of the picture", "Crop more of the picture", onFit)
            PanelNote(if (fit == PictureFit.Fill && fillSameAsFit) "Same as Fit for this video." else "${fit.detail}. For this video only.")
        }
    }
}

@Composable
private fun PanelDivider() {
    Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.2f)))
}

/** A line about the row above it, in line with the names. */
@Composable
private fun PanelNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(start = NAME_START, end = 16.dp, top = 2.dp, bottom = 8.dp))
}

@Composable
private fun PickRow(label: String, value: String?, selected: Boolean, onClick: () -> Unit) {
    RowLine(label, value, selected, opens = false, Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick))
}

/** A row that opens another panel; [value] and the tick show when the one in use is in there. */
@Composable
private fun OpenRow(label: String, value: String?, selected: Boolean, onClick: () -> Unit) {
    RowLine(label, value, selected, opens = true, Modifier.clickable(role = Role.Button, onClick = onClick))
}

@Composable
private fun RowLine(label: String, value: String?, ticked: Boolean, opens: Boolean, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(20.dp)) { if (ticked) AppIcon(R.drawable.ic_check, contentDescription = null, tint = Palette.text, size = 20.dp) }
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (ticked) FontWeight.SemiBold else FontWeight.Normal,
            color = Palette.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        value?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 130.dp)) }
        if (opens) AppIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = Palette.muted, size = 18.dp)
    }
}

/** A row with a value between two arrows: a tap moves one step; held, an arrow keeps moving, faster. */
@Composable
private fun StepRow(label: String, value: String, less: String, more: String, canLess: Boolean, canMore: Boolean, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().height(ROW_HEIGHT).padding(start = NAME_START, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = Palette.text, maxLines = 1, modifier = Modifier.weight(1f))
        StepArrow(less, -1, canLess, onStep)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = Palette.text, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(92.dp))
        StepArrow(more, 1, canMore, onStep)
    }
}

@Composable
private fun StepArrow(description: String, side: Int, enabled: Boolean, onStep: (Int) -> Unit) {
    val step by rememberUpdatedState(onStep)
    val on by rememberUpdatedState(enabled)
    Box(
        Modifier
            .size(ROW_HEIGHT)
            .semantics {
                contentDescription = description
                role = Role.Button
                if (!enabled) disabled()
                onClick { if (on) step(side); on }
            }
            .pointerInput(side) {
                coroutineScope {
                    detectTapGestures(onPress = {
                        // One step when let go, so scrolling the panel from an arrow moves nothing.
                        var repeated = false
                        val held = launch {
                            delay(400)
                            var repeat = 0
                            while (on) {
                                repeated = true
                                step(side * SyncOffset.stepsFor(repeat++))
                                delay(110)
                            }
                        }
                        val released = tryAwaitRelease()
                        held.cancel()
                        if (released && !repeated && on) step(side)
                    })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AppIcon(
            R.drawable.ic_chevron_right,
            contentDescription = null,
            tint = Palette.text.copy(alpha = if (enabled) 1f else 0.25f),
            modifier = Modifier.graphicsLayer { scaleX = side.toFloat() },
        )
    }
}

/** A [StepRow] over a few named choices. */
@Composable
private fun <T> ChoiceStep(label: String, choices: List<T>, value: T, name: (T) -> String, less: String, more: String, onPick: (T) -> Unit) {
    val i = choices.indexOf(value)
    StepRow(label, name(value), less, more, i > 0, i < choices.lastIndex) { steps ->
        choices[(i + steps.sign).coerceIn(0, choices.lastIndex)].let { if (it != value) onPick(it) }
    }
}

/** A [StepRow] that moves the subtitles or the sound, what that does in words, and a way back once moved. */
@Composable
private fun TimingStep(kind: SyncKind, offsetMs: Long, onStep: (Int) -> Unit, onReset: () -> Unit) {
    val audio = kind == SyncKind.Audio
    Column {
        StepRow(
            "Timing",
            SyncOffset.label(offsetMs),
            if (audio) "Audio sooner" else "Subtitles earlier",
            if (audio) "Audio later" else "Subtitles later",
            offsetMs > -kind.maxMs,
            offsetMs < kind.maxMs,
            onStep,
        )
        // As tall with the button as without, so nothing moves when it appears.
        Row(Modifier.fillMaxWidth().height(ROW_HEIGHT).padding(start = NAME_START, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (offsetMs == 0L) "As in the file. Hold an arrow to move faster." else SyncOffset.describe(kind, offsetMs),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.muted,
                modifier = Modifier.weight(1f),
            )
            if (offsetMs != 0L) TextButton(onClick = onReset) { Text("Reset") }
        }
    }
}
