package io.github.mazieb.westerwald.game

import java.io.File

object TestLevels {
    /** Eine Level-Datei aus den Assets (Gradle startet Tests im Modulordner; der zweite Pfad gilt für den Repo-Wurzelordner). */
    private fun read(name: String) =
        listOf("src/main/assets/levels/$name", "app/src/main/assets/levels/$name").map(::File).first { it.exists() }.readText()

    fun goldhausen(): LevelConfig = LevelLoader.parse(read("goldhausen.json"))

    /** Mit Relief und Wald, für die Landschaftskarte. */
    fun goldhausenWithTerrain(): LevelConfig = LevelLoader.parse(read("goldhausen.json"), read("goldhausen-terrain.json"))
}
