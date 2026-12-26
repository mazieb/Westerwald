package io.github.mazieb.westerwald.game

import java.io.File
import java.io.IOException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

/** Alles, was nach einem Neustart der App wieder da sein muss. Die Karte selbst steckt im Level. */
@Serializable
data class SaveGame(
    val state: GameState,
    val report: MonthReport? = null,
    val history: List<MonthReport> = emptyList(),
    val version: Int = VERSION,
) {
    companion object {
        /** Erhöhen, wenn alte Spielstände nicht mehr passen. Neue Felder mit Vorgabewert brauchen das nicht. */
        const val VERSION = 1
    }
}

/** Kurzfassung eines Speicherplatzes für die Auswahl. */
data class SlotInfo(val month: Int, val round: Int, val budgetMio: Double, val trust: Double, val savedAt: Long)

/** Spielstände als JSON-Dateien im privaten Speicher der App: der laufende in [file], von Hand gespeicherte daneben. */
@OptIn(ExperimentalSerializationApi::class)
class SaveStore(private val file: File) {
    private fun slotStore(slot: Int) = SaveStore(File(file.path.removeSuffix(".json") + "-$slot.json"))

    fun saveSlot(slot: Int, game: SaveGame): Boolean = slotStore(slot).save(game)

    fun loadSlot(slot: Int, levelName: String): SaveGame? = slotStore(slot).load(levelName)

    fun slotInfo(slot: Int, levelName: String): SlotInfo? {
        val store = slotStore(slot)
        val s = store.load(levelName)?.state ?: return null
        return SlotInfo(s.month, s.round, s.budgetMio, s.mayorTrust, store.file.lastModified())
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        // Die Bauaufträge haben selbst ein Feld „type“.
        classDiscriminator = "art"
    }

    /** Schreibt erst in eine zweite Datei, damit ein Abbruch den alten Stand nicht zerstört. */
    fun save(game: SaveGame): Boolean {
        val tmp = File(file.path + ".tmp")
        return try {
            tmp.outputStream().buffered().use { json.encodeToStream(game, it) }
            tmp.renameTo(file)
        } catch (e: IOException) {
            tmp.delete()
            false
        }
    }

    /** Der gespeicherte Stand, oder null, wenn es keinen passenden gibt. */
    fun load(levelName: String): SaveGame? {
        if (!file.exists()) return null
        return try {
            file.inputStream().buffered().use { json.decodeFromStream<SaveGame>(it) }
                .takeIf { it.version == SaveGame.VERSION && it.state.levelName == levelName }
        } catch (e: IOException) {
            null
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
