package org.example.starter.game

/**
 * Erfundene Testregion, nur zum Entwickeln. Ortsnamen, Positionen und Zahlen sind keine
 * echten Daten. Echte Westerwald-Level kommen später aus OpenStreetMap-Daten.
 */
object SampleLevel {
    fun create(): LevelConfig = LevelConfig(
        name = "Testregion",
        towns = listOf(
            Town("altdorf", "Altdorf", 10.0, 10.0, 12_000, 40.0),
            Town("bergheim", "Bergheim", 30.0, 8.0, 6_000, 20.0),
            Town("cronau", "Cronau", 50.0, 18.0, 9_000, 30.0),
            Town("dietental", "Dietental", 28.0, 32.0, 4_000, 12.0),
            Town("elsbach", "Elsbach", 8.0, 34.0, 3_000, 8.0),
        ),
        lines = listOf(
            Line(1, "altdorf", "bergheim", 35, 20.1),
            Line(2, "bergheim", "cronau", 20, 22.8),
            Line(3, "bergheim", "dietental", 15, 24.1),
            Line(4, "altdorf", "elsbach", 10, 24.1),
        ),
        plants = listOf(
            Plant(5, PlantType.COAL, "altdorf", 80),
            Plant(6, PlantType.GAS, "bergheim", 40),
            Plant(7, PlantType.WIND, "cronau", 30),
        ),
        startBudgetMio = 150.0,
        startFeePerMwh = Rules.REFERENCE_FEE,
        termMonths = 48,
        demandGrowthPerMonth = 0.008,
    )
}
