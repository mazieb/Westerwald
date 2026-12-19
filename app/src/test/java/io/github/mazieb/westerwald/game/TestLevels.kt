package io.github.mazieb.westerwald.game

import java.io.File

object TestLevels {
    /** Das echte Level aus den Assets (Gradle startet Tests im Modulordner, die Prüfung lokal im Repo-Wurzelordner). */
    fun goldhausen(): LevelConfig {
        val candidates = listOf(
            "src/main/assets/levels/goldhausen.json",
            "app/src/main/assets/levels/goldhausen.json",
            "/home/user/westerwald-/app/src/main/assets/levels/goldhausen.json",
        )
        val f = candidates.map(::File).first { it.exists() }
        return LevelLoader.parse(f.readText())
    }
}
