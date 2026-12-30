package com.yeshandev.kinematv.data

import com.yeshandev.kinematv.model.TitleRef
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Locale

/** The kind of device a backup came from, as the file names it. iPad and iPhone write "ios". */
enum class BackupDevice(val id: String) { Tv("tv"), Phone("phone") }

/** A backup file that can't be used; the message is for the user. */
class BackupException(message: String) : Exception(message)

/** What restoring a backup changed: titles new to the watchlist, and films and episodes whose progress moved. */
data class Restored(val titles: Int, val played: Int) {
    val summary: String
        get() {
            val parts = listOfNotNull(
                titles.takeIf { it > 0 }?.let { if (it == 1) "1 title added to your watchlist" else "$it titles added to your watchlist" },
                played.takeIf { it > 0 }?.let { if (it == 1) "progress updated for 1 film or episode" else "progress updated for $it films and episodes" },
            )
            if (parts.isEmpty()) return "Your watchlist and progress were already up to date."
            return parts.joinToString(", ").replaceFirstChar { it.uppercase() } + "."
        }
}

/**
 * One JSON file with the library, progress, history and settings, the same on
 * every Filora app. Keys and sign-ins are never in it.
 *
 * `{"app":"filora","format":1,"device":"tv","savedAt":…,"library":{…},"settings":{…}}`
 *
 * The library is [LibraryData] as it is saved, the settings the names [Settings]
 * keeps them under. The iPad and iPhone app has the same rules in Backup.swift.
 */
class Backup private constructor(val device: String?, val library: LibraryData, val settings: JsonObject) {
    companion object {
        const val FORMAT = 1
        const val MAX_BYTES = 16 * 1024 * 1024
        private const val NOT_A_BACKUP = "This file isn't a Filora backup."

        fun fileName(now: Long): String = "filora-backup-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)}.json"

        fun write(library: LibraryData, prefs: Prefs, device: BackupDevice, now: Long): String = json.encodeToString(
            JsonObject.serializer(),
            buildJsonObject {
                put("app", "filora")
                put("format", FORMAT)
                put("device", device.id)
                put("savedAt", now)
                put("library", json.encodeToJsonElement(LibraryData.serializer(), library))
                put("settings", prefs.toBackup())
            },
        )

        fun read(text: String): Backup {
            val root = try {
                json.parseToJsonElement(text.removePrefix("\uFEFF")) as? JsonObject
            } catch (e: Exception) {
                null
            } ?: throw BackupException(NOT_A_BACKUP)
            if (root.text("app") != "filora") throw BackupException(NOT_A_BACKUP)
            val format = (root["format"] as? JsonPrimitive)?.intOrNull ?: throw BackupException(NOT_A_BACKUP)
            if (format > FORMAT) throw BackupException("This backup is from a newer Filora. Update this app, then restore it.")
            val library = try {
                json.decodeFromJsonElement(LibraryData.serializer(), root.getValue("library"))
            } catch (e: Exception) {
                throw BackupException("This backup is damaged and can't be read.")
            }
            return Backup(root.text("device"), library, root["settings"] as? JsonObject ?: JsonObject(emptyMap()))
        }
    }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

/** Adds a backup to what is here and takes its settings. Nothing here is removed. */
fun restore(backup: Backup, library: Library, settings: Settings, secrets: SecretStore, device: BackupDevice): Restored {
    val restored = library.restore(backup.library)
    settings.update {
        it.restoring(backup.settings, sameDevice = backup.device == device.id, keepDebrid = secrets.has(it.debrid.secret))
    }
    return restored
}

/**
 * This library with a [saved] one added. The watchlists are joined, and where both
 * know a film or episode the one played last counts. That also decides, title by
 * title, whether it stays off Continue watching and which release and timing it keeps.
 */
fun LibraryData.restoring(saved: LibraryData, now: Long): LibraryData {
    val from = saved.tidied(now)
    fun lastTouched(data: LibraryData, id: String) = data.byTitle[id]?.maxOf { it.value.updatedAt } ?: Long.MIN_VALUE
    fun savedIsNewer(id: String) = lastTouched(from, id) > lastTouched(this, id)
    fun <T> join(here: Map<String, T>, there: Map<String, T>) = here + there.filterKeys { it !in here || savedIsNewer(it) }

    val listed = titles.mapTo(HashSet()) { it.title.id }
    val joined = HashMap(progress)
    for ((key, p) in from.progress) {
        val mine = joined[key]
        if (mine == null || p.updatedAt > mine.updatedAt) joined[key] = p
    }
    val played = (history + if (from.historyStarted || from.history.isNotEmpty()) from.history else from.seededHistory())
        .sortedByDescending { it.at }
        .distinctBy { Triple(it.title.id, it.season, it.episode) }
        .take(HISTORY_MAX)
    val inHistory = played.mapTo(HashSet()) { it.title.id }
    return copy(
        titles = (titles + from.titles.filter { listed.add(it.title.id) }).sortedByDescending { it.addedAt },
        progress = joined,
        recent = (recent + from.recent).distinctBy { it.id }.take(30),
        lastRelease = join(lastRelease, from.lastRelease),
        hiddenFromContinue = (hiddenFromContinue + from.hiddenFromContinue).filterTo(LinkedHashSet()) { id ->
            when {
                savedIsNewer(id) -> id in from.hiddenFromContinue
                lastTouched(this, id) > lastTouched(from, id) -> id in hiddenFromContinue
                else -> true
            }
        },
        history = played,
        historyStarted = true,
        genres = (from.genres + genres).filterKeys { it in inHistory },
        // No timing here for a title played here since means it was set back to none.
        nextEpisodes = join(nextEpisodes, from.nextEpisodes),
        sync = sync + from.sync.filterKeys { savedIsNewer(it) || (it !in sync && it !in byTitle) },
    )
}

/** Without entries that name no title, and with no time later than [now], so a wrong clock can't win for good. */
private fun LibraryData.tidied(now: Long): LibraryData {
    fun TitleRef.tidied() = if (poster == null || poster.startsWith("https://")) this else copy(poster = null)
    return copy(
        titles = titles.filter { it.title.id.isNotBlank() }.map { SavedTitle(it.title.tidied(), it.addedAt.coerceIn(0, now)) },
        progress = progress.filterKeys { it.isNotBlank() }.mapValues { (_, p) ->
            p.copy(
                positionMs = p.positionMs.coerceAtLeast(0),
                durationMs = p.durationMs?.takeIf { it > 0 },
                updatedAt = p.updatedAt.coerceIn(0, now),
            )
        },
        recent = recent.filter { it.id.isNotBlank() }.map { it.tidied() },
        history = history.filter { it.title.id.isNotBlank() }.map { it.copy(title = it.title.tidied(), at = it.at.coerceIn(0, now)) },
    )
}

internal fun Prefs.toBackup(): JsonObject = buildJsonObject {
    put("providers", providers.joinToString(",") { it.name })
    put("indexer", indexer.name)
    put("debrid", debrid.name)
    put("external_player", externalPlayer)
    put("play_mode", playMode.name)
    put("autoplay_next", autoplayNext)
    put("skip_mode", skipMode.name)
    put("subtitle_languages", subtitleLanguages.joinToString(","))
    put("subtitles_on", autoSubtitles)
    audioLanguage?.let { put("audio_language", it) }
    put("subtitle_style", subtitleStyle.name)
    put("subtitle_size", subtitleSize.name)
}

/**
 * These settings with a backup's in their place; one that is missing or unknown stays
 * as it is here. The external player is a choice for one kind of device ([sameDevice]),
 * and a debrid service that has its key here stays in use ([keepDebrid]).
 */
internal fun Prefs.restoring(saved: JsonObject, sameDevice: Boolean, keepDebrid: Boolean): Prefs {
    if (saved.isEmpty()) return this
    fun flag(key: String, now: Boolean) = (saved[key] as? JsonPrimitive)?.booleanOrNull ?: now
    fun list(key: String) = saved.text(key)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    val order = list("providers").mapNotNull { name -> MetadataProvider.entries.find { it.name == name } }
    return Prefs(
        providers = if (order.isEmpty()) providers else (order + MetadataProvider.entries).distinct(),
        indexer = Indexer.entries.find { it.name == saved.text("indexer") } ?: indexer,
        debrid = DebridService.entries.find { it.name == saved.text("debrid") }?.takeUnless { keepDebrid } ?: debrid,
        externalPlayer = if (sameDevice) flag("external_player", externalPlayer) else externalPlayer,
        playMode = PlayMode.entries.find { it.name == saved.text("play_mode") } ?: playMode,
        autoplayNext = flag("autoplay_next", autoplayNext),
        skipMode = SkipMode.entries.find { it.name == saved.text("skip_mode") } ?: skipMode,
        subtitleLanguages = list("subtitle_languages").ifEmpty { subtitleLanguages },
        autoSubtitles = flag("subtitles_on", autoSubtitles),
        // Left out of the file when the video's own default is used.
        audioLanguage = saved.text("audio_language")?.takeIf { it.isNotBlank() },
        subtitleStyle = SubtitleStyle.entries.find { it.name == saved.text("subtitle_style") } ?: subtitleStyle,
        subtitleSize = SubtitleSize.entries.find { it.name == saved.text("subtitle_size") } ?: subtitleSize,
    )
}
