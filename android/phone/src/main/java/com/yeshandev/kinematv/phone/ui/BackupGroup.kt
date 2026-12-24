package com.yeshandev.kinematv.phone.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yeshandev.kinematv.data.Backup
import com.yeshandev.kinematv.data.BackupDevice
import com.yeshandev.kinematv.data.BackupException
import com.yeshandev.kinematv.data.restore
import com.yeshandev.kinematv.phone.PhoneApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

private data class Outcome(val ok: Boolean, val title: String, val detail: String)

/** Settings › Backup: the library, progress, history and settings to a file, and back from one. */
@Composable
internal fun BackupGroup(app: PhoneApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<Outcome?>(null) }

    fun run(failed: String, work: suspend () -> Outcome) {
        busy = true
        outcome = null
        scope.launch {
            outcome = try {
                withContext(Dispatchers.IO) { work() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                Outcome(false, failed, e.message.orEmpty())
            } catch (e: Exception) {
                Outcome(false, failed, "The file couldn't be opened. Try another place.")
            }
            busy = false
        }
    }

    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) run("Couldn't save the backup") {
            val file = Backup.write(app.library.state.value, app.settings.state.value, BackupDevice.Phone, System.currentTimeMillis())
            (context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(file.encodeToByteArray()) }
            Outcome(true, "Backup saved", "Keep the file somewhere other than this phone.")
        }
    }
    val openFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run("Couldn't restore") {
            val before = app.settings.state.value.debrid
            val restored = restore(Backup.read(readText(context, uri)), app.library, app.settings, app.secrets, BackupDevice.Phone)
            if (app.settings.state.value.debrid != before) app.playback.onCredentialChanged()
            Outcome(true, "Backup restored", restored.summary)
        }
    }
    fun open(launch: () -> Unit) = try {
        launch()
    } catch (e: ActivityNotFoundException) {
        outcome = Outcome(false, "No Files app", "This phone has no app to choose a file with.")
    }

    Intro("A file with your watchlist, progress, history and settings. Filora on a TV, iPad or iPhone can use it too. Your keys are never in it.")
    outcome?.let { StatusCard(if (it.ok) Palette.ok else Palette.error, it.title, it.detail, null) }
    Section("Back up") {
        Button(onClick = { open { saveTo.launch(Backup.fileName(System.currentTimeMillis())) } }, enabled = !busy) { Text("Save a backup") }
    }
    Section("Restore") {
        Hint("Adds to what this phone has and removes nothing. The backup's settings replace this phone's.")
        // Any type: a file that came through another app often loses its own.
        OutlinedButton(onClick = { open { openFrom.launch(arrayOf("*/*")) } }, enabled = !busy) { Text("Choose a backup file") }
    }
}

private fun readText(context: Context, uri: Uri): String {
    val out = ByteArrayOutputStream()
    (context.contentResolver.openInputStream(uri) ?: throw IOException()).use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n == -1) break
            out.write(buffer, 0, n)
            if (out.size() > Backup.MAX_BYTES) throw BackupException("This file is too large to be a Filora backup.")
        }
    }
    return out.toByteArray().decodeToString()
}
