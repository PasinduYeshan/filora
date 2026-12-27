package com.yeshandev.kinematv.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.yeshandev.kinematv.KinemaApp
import com.yeshandev.kinematv.data.Backup
import com.yeshandev.kinematv.data.BackupDevice
import com.yeshandev.kinematv.data.BackupException
import com.yeshandev.kinematv.data.DebridService
import com.yeshandev.kinematv.data.KeyGroup
import com.yeshandev.kinematv.data.KeyState
import com.yeshandev.kinematv.data.KeyStatus
import com.yeshandev.kinematv.data.PhoneSetupServer
import com.yeshandev.kinematv.data.PhoneSubmission
import com.yeshandev.kinematv.data.RestoreResult
import com.yeshandev.kinematv.data.Secret
import com.yeshandev.kinematv.data.restore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * The keys on this TV and their checks, shared by the TV screen and the phone
 * page. Saving from the phone stores the keys, then checks the ones that changed.
 */
private class KeyBoard(private val app: KinemaApp) {
    val statuses = MutableStateFlow(KeyGroup.entries.map(::stored))

    /** What the last restore from the phone did, for the TV's own screen. */
    val restored = MutableStateFlow<RestoreResult?>(null)

    private fun secrets(group: KeyGroup): List<Secret> = when (group) {
        KeyGroup.Debrid -> listOf(app.settings.state.value.debrid.secret)
        KeyGroup.Tmdb -> listOf(Secret.Tmdb)
        KeyGroup.OpenSubtitles -> listOf(Secret.OpenSubtitlesKey)
    }

    private fun label(group: KeyGroup) =
        if (group == KeyGroup.Debrid) "${group.title} · ${app.settings.state.value.debrid.label}" else group.title

    private fun stored(group: KeyGroup) =
        KeyStatus(group, if (secrets(group).all { app.secrets.has(it) }) KeyState.Saved else KeyState.NotSet, label(group))

    private fun set(status: KeyStatus) = statuses.update { list -> list.map { if (it.group == status.group) status else it } }

    /** Checks each group's key with its service; groups without a key show Not set. */
    suspend fun check(groups: Collection<KeyGroup>) = coroutineScope {
        groups.map { group ->
            async {
                val now = stored(group)
                if (now.state == KeyState.NotSet) return@async set(now)
                set(now.copy(state = KeyState.Checking))
                val result = try {
                    withTimeout(20_000) {
                        when (group) {
                            KeyGroup.Debrid -> app.playback.check(app.settings.state.value.debrid)
                            KeyGroup.Tmdb -> app.catalog.checkTmdb()
                            KeyGroup.OpenSubtitles -> app.openSubtitles.checkKey()
                        }
                    }
                    now.copy(state = KeyState.Connected)
                } catch (e: Exception) {
                    now.copy(state = KeyState.Failed, detail = e.message ?: "The service didn't accept it.")
                }
                set(result)
            }
        }.awaitAll()
    }

    /** Runs on the page's thread: stores what the phone sent, checks it, and returns what the phone shows next. */
    fun save(submission: PhoneSubmission): List<KeyStatus> {
        val keys = submission.keys
        keys.forEach { (secret, value) -> app.secrets.set(secret, value) }
        val wanted = submission.service
        val hasWanted = app.secrets.has(wanted.secret)
        val switch = wanted != app.settings.state.value.debrid && hasWanted
        if (switch) app.settings.update { it.copy(debrid = wanted) }

        val changed = buildSet {
            if (switch || DebridService.entries.any { it.secret in keys }) add(KeyGroup.Debrid)
            if (Secret.Tmdb in keys) add(KeyGroup.Tmdb)
            if (keys.keys.any { it == Secret.OpenSubtitlesKey || it == Secret.OpenSubtitlesUser || it == Secret.OpenSubtitlesPassword }) add(KeyGroup.OpenSubtitles)
        }
        if (KeyGroup.Debrid in changed) app.playback.onCredentialChanged()
        if (KeyGroup.OpenSubtitles in changed) app.openSubtitles.reset()
        runBlocking { check(changed) }
        return statuses.value
    }

    fun backup(): String =
        Backup.write(app.library.state.value, app.settings.state.value, BackupDevice.Tv, System.currentTimeMillis())

    /** Runs on the page's thread, like [save]. */
    fun restore(file: String): RestoreResult {
        val before = app.settings.state.value.debrid
        val result = try {
            RestoreResult(true, restore(Backup.read(file), app.library, app.settings, app.secrets, BackupDevice.Tv).summary)
        } catch (e: BackupException) {
            RestoreResult(false, e.message.orEmpty())
        }
        // The backup can name another debrid service when this TV has no key yet.
        if (app.settings.state.value.debrid != before) {
            app.playback.onCredentialChanged()
            runBlocking { check(listOf(KeyGroup.Debrid)) }
        }
        restored.value = result
        return result
    }
}

/**
 * Settings › From your phone: a QR code for a page on this TV where a phone
 * pastes the API keys, beside the list of keys and their state, which updates
 * as the phone saves. The page exists only while this view is open.
 */
@Composable
fun PhoneSetupGroup(app: KinemaApp) {
    val board = remember { KeyBoard(app) }
    val statuses by board.statuses.collectAsState()
    val restored by board.restored.collectAsState()
    var url by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }

    // Saved keys are checked when the view opens, so the list can say Connected.
    LaunchedEffect(Unit) { board.check(KeyGroup.entries) }

    DisposableEffect(Unit) {
        val server = PhoneSetupServer(
            statuses = { board.statuses.value },
            service = { app.settings.state.value.debrid },
            hasKey = { app.secrets.has(it.secret) },
            onSave = board::save,
            backup = board::backup,
            onRestore = board::restore,
        )
        try {
            server.start()
            url = server.url()
            failed = url == null
        } catch (e: Exception) {
            failed = true
        }
        onDispose { server.stop() }
    }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Keys and backup from your phone", style = MaterialTheme.typography.headlineSmall, color = Palette.text)
            Text(
                "Scan the code with your phone's camera to paste your keys, or to back up this TV or restore it. " +
                    "Works on your home network while this screen is open.",
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.muted,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Top) {
            val link = url
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    failed -> Text(
                        "This TV isn't on a network. Connect it to Wi-Fi or Ethernet, then open this page again.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.error,
                        modifier = Modifier.size(width = 200.dp, height = 200.dp),
                    )
                    link == null -> Box(Modifier.size(200.dp).background(Palette.raised, RoundedCornerShape(14.dp)))
                    else -> {
                        val qr = remember(link) { qrBitmap(link) }
                        Box(Modifier.background(Color.White, RoundedCornerShape(14.dp)).padding(12.dp)) {
                            Image(qr, contentDescription = "QR code for the key page", filterQuality = FilterQuality.None, modifier = Modifier.size(176.dp))
                        }
                        Text("or open", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                        Text(
                            link.removePrefix("http://"),
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.text,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.size(width = 200.dp, height = 40.dp),
                        )
                    }
                }
            }

            // One short line per key, so all of them fit beside the code without scrolling.
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                statuses.forEach { KeyRow(it) }
                restored?.let { StatusRow(if (it.ok) Palette.ok else Palette.error, if (it.ok) "Backup restored" else "Couldn't restore the backup", it.message) }
            }
        }
    }
}

/** One key: a status dot, its name and what it does (or why its check failed), and its state. */
@Composable
private fun KeyRow(status: KeyStatus) {
    val (color, word) = when (status.state) {
        KeyState.NotSet -> Palette.muted to "Not set"
        KeyState.Saved -> Palette.accent to "Saved on TV"
        KeyState.Checking -> Palette.accent to "Checking…"
        KeyState.Connected -> Palette.ok to "Connected"
        KeyState.Failed -> Palette.error to "Check failed"
    }
    Row(
        Modifier.fillMaxWidth().background(Palette.raised, RoundedCornerShape(12.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val dot = Modifier.size(12.dp)
        Box(if (status.state == KeyState.NotSet) dot.border(2.dp, Palette.outline, CircleShape) else dot.background(color, CircleShape))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(status.label, style = MaterialTheme.typography.titleSmall, color = Palette.text)
            val failure = status.detail.takeIf { status.state == KeyState.Failed }
            Text(
                failure ?: status.group.brief,
                style = MaterialTheme.typography.bodySmall,
                color = if (failure != null) Palette.error else Palette.muted,
                maxLines = if (failure != null) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(word, style = MaterialTheme.typography.labelLarge, color = if (status.state == KeyState.NotSet) Palette.muted else color)
    }
}

/** What a restore did, drawn like a key's row. */
@Composable
private fun StatusRow(color: Color, title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth().background(Palette.raised, RoundedCornerShape(12.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(12.dp).background(color, CircleShape))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.text)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A QR code as a bitmap with one pixel per module; drawn scaled up without smoothing. */
internal fun qrBitmap(text: String): ImageBitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
    val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
        bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }
    return bitmap.asImageBitmap()
}
