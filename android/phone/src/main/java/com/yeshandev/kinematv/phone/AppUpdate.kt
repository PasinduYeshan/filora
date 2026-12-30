package com.yeshandev.kinematv.phone

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yeshandev.kinematv.data.AppRelease
import com.yeshandev.kinematv.data.ProviderException
import com.yeshandev.kinematv.data.Updater
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The update being installed from About. It runs in the app's own [scope], so leaving About
 * doesn't stop the download, and coming back shows how far it is.
 */
class AppUpdate(private val updater: Updater, private val scope: CoroutineScope) {
    sealed interface Step {
        data object Idle : Step
        data object Allow : Step
        data class Downloading(val release: AppRelease) : Step
        /** Downloaded, waiting for About to be on screen: Android asks over whatever is. */
        data class Ready(val file: File) : Step
        data object Confirm : Step
        data class Failed(val message: String) : Step
    }

    var step by mutableStateOf<Step>(Step.Idle)
        private set

    /** Bytes downloaded so far. */
    var done by mutableLongStateOf(0L)
        private set

    /** The release last asked for, to go on with once Android allows it, or to try again. */
    var release: AppRelease? = null
        private set

    private var job: Job? = null

    init {
        onMain {
            updater.installError.collect { error ->
                if (error != null && step == Step.Confirm) step = if (error == Updater.CANCELLED) Step.Idle else Step.Failed(error)
            }
        }
    }

    /** Downloads [release], once Android lets Filora install apps. */
    fun start(release: AppRelease) {
        this.release = release
        if (!updater.canInstall()) {
            step = Step.Allow
            return
        }
        done = 0
        step = Step.Downloading(release)
        job = onMain {
            step = try {
                Step.Ready(updater.download(release) { done = it })
            } catch (e: ProviderException) {
                Step.Failed(e.message ?: "Couldn't download the update.")
            }
        }
    }

    /** Hands the download to Android, which asks whether to update Filora. */
    fun install(file: File) {
        step = Step.Confirm
        onMain {
            try {
                updater.install(file)
            } catch (e: ProviderException) {
                step = Step.Failed(e.message ?: "Couldn't start the update.")
            }
        }
    }

    fun fail(message: String) {
        step = Step.Failed(message)
    }

    /** Stops a download, or puts away how the last one ended. */
    fun close() {
        job?.cancel()
        step = Step.Idle
    }

    private fun onMain(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(Dispatchers.Main.immediate, block = block)
}
