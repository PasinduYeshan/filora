package com.yeshandev.kinematv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.first

/** Something opened from a page: the row it is in, its id, and its place in that row. */
data class BackPlace(val row: String, val id: String, val index: Int)

/**
 * What a page opened last, so Back lands on it again. One per page, and one per tab on Home,
 * saved with it. Only a page come back to looks for it ([wanted]), and only until focus is
 * there or a key is pressed, so a row that loads or scrolls in later never pulls focus.
 */
class BackTarget(wanted: BackPlace? = null) {
    /** Where focus has yet to go; null at all other times. */
    var wanted by mutableStateOf(wanted)
        private set

    // A plain field, not state, so noting a poster on OK redraws nothing.
    private var opened: BackPlace? = null

    fun note(row: String, id: String, index: Int) { opened = BackPlace(row, id, index) }

    /** Sends focus to a place on the page that is showing, as Back does on coming to it. */
    fun returnTo(place: BackPlace) { wanted = place }

    /** Focus is there, or the viewer has moved it. */
    fun done() { wanted = null }

    /** What was opened in [row], for a page drawn on coming back. It doesn't follow [wanted], which soon goes. */
    fun openedIn(row: String): BackPlace? = Snapshot.withoutReadObservation { wanted }?.takeIf { it.row == row }

    companion object {
        val Saver = listSaver<BackTarget, Any>(
            save = { t -> (t.opened ?: t.wanted)?.let { listOf(it.row, it.id, it.index) }.orEmpty() },
            restore = { BackTarget(BackPlace(it[0] as String, it[1] as String, it[2] as Int)) },
        )
    }
}

/** The page's [BackTarget], or the current tab's; null where Back has nothing to come back to. */
val LocalBackTarget = staticCompositionLocalOf<BackTarget?> { null }

/** A page that Back brings focus back on. */
@Composable
fun BackPage(content: @Composable () -> Unit) {
    val target = rememberSaveable(saver = BackTarget.Saver) { BackTarget() }
    CompositionLocalProvider(LocalBackTarget provides target) {
        Box(Modifier.fillMaxSize().keysEndReturn { target }) { content() }
    }
}

/** Any press means the viewer moves focus from here on. A key still held from the page before is not one. */
fun Modifier.keysEndReturn(target: () -> BackTarget?): Modifier = onPreviewKeyEvent {
    if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) target()?.done()
    false
}

/**
 * Which of a row's [ids] to focus on coming back to [place]: what was opened, wherever it is
 * now, else what took its place (the last one when the row is shorter). Null while there is
 * nothing to focus, or while the row isn't [complete] and what was opened may still come.
 */
internal fun indexOnReturn(place: BackPlace, ids: List<String>, complete: Boolean = true): Int? {
    val at = ids.indexOf(place.id)
    return when {
        at >= 0 -> at
        ids.isEmpty() || !complete -> null
        else -> place.index.coerceIn(0, ids.lastIndex)
    }
}

/** The item to focus on coming back, with a requester for that one item only. */
class BackFocus(val id: String) {
    val requester = FocusRequester()
}

/**
 * For the row named [row]: the item that takes focus on coming back, null when it isn't this
 * row's turn. [ids] are the row's items; [show] scrolls to the one at an index. It takes focus
 * once the page has finished coming in: earlier, its focus animation would run under the page
 * fade, which on a slow TV makes every frame of the fade late.
 */
@Composable
fun rememberBackFocus(
    row: String,
    ids: () -> List<String>,
    /** False while more of the row may load. */
    complete: Boolean = true,
    show: suspend (Int) -> Unit = {},
): BackFocus? {
    val target = LocalBackTarget.current ?: return null
    val page = LocalLifecycleOwner.current.lifecycle
    // Only the row concerned is drawn again when the target changes.
    val place by remember(target, row) { derivedStateOf { target.wanted?.takeIf { it.row == row } } }
    val wanted = place ?: return null
    val items = ids()
    val index = indexOnReturn(wanted, items, complete) ?: return null
    val back = remember(target, items[index]) { BackFocus(items[index]) }
    LaunchedEffect(back, index) {
        // The page's transition has ended once it is resumed.
        page.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        withFrameNanos { }
        show(index)
        back.requester.requestWhenComposed()
        target.done()
    }
    return back
}

/** Puts [back]'s requester on the item with [id], and on no other. */
fun Modifier.backFocus(back: BackFocus?, id: String): Modifier =
    if (back != null && back.id == id) focusRequester(back.requester) else this

/**
 * Focus for an item of a lazy list, which is composed only once the list is measured: tried
 * again on the next few frames until something is there to take it.
 */
suspend fun FocusRequester.requestWhenComposed() {
    repeat(10) {
        if (requestFocus()) return
        withFrameNanos { }
    }
}

/** Scrolls to the item at [index] unless it is on screen. */
suspend fun LazyListState.show(index: Int) {
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) scrollToItem(index)
}

suspend fun LazyGridState.show(index: Int) {
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) scrollToItem(index)
}
