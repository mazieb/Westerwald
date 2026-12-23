package io.github.mazieb.westerwald.game

/** Ein Lerninhalt zur Energiewende, der erscheint, wenn das Spiel das Problem zeigt. */
data class Lesson(val id: String, val title: String, val text: String)

/**
 * Typische Probleme der Energiewende, erklärt in dem Moment, in dem sie im Spiel auftreten.
 * Jede Lektion erscheint einmal als Meldung und bleibt unter Technik › Energiewende verstehen nachlesbar.
 */
object Lessons {
    val all: List<Lesson> = listOf(
        Lesson("dunkelflaute", "Dunkelflaute",
            "Im Winter gibt es Tage mit wenig Wind und kaum Sonne. Dann liefern Wind und Solar fast nichts, obwohl der Bedarf hoch ist. " +
                "Dagegen helfen regelbare Kraftwerke (Gas, Biogas, Wasser), Speicher und der Import aus dem Überlandnetz. Nur Wind und Solar reichen nicht."),
        Lesson("gaspreis", "Preisschock bei Brennstoffen",
            "Wenn Gas knapp wird, steigt der Preis. Wer viel Gas verstromt, zahlt plötzlich doppelt. " +
                "Erneuerbare haben keine Brennstoffkosten und machen unabhängiger von solchen Schocks."),
        Lesson("mittag", "Mittagsspitze im Sommer",
            "Bei viel Solar liefern alle Anlagen mittags gleichzeitig, oft mehr als gebraucht wird. Dann müssen Anlagen abgeregelt werden oder der Strom braucht einen Speicher. " +
                "Abends, wenn die Sonne weg ist, fehlt der Strom wieder."),
        Lesson("speicher", "Speicher haben Aufgaben",
            "Batterien gleichen Stunden und Tage aus: mittags laden, abends entladen. Saisonspeicher (Wasserstoff) verschieben Sommerstrom in den Winter, " +
                "sind aber teuer und verlieren Energie. Kein Speicher löst alles allein."),
        Lesson("engpass", "Netzengpass",
            "Strom nützt nichts, wenn die Leitung zu schwach ist. Wo erzeugt wird, ist oft nicht dort, wo verbraucht wird. " +
                "Dann müssen Anlagen abgeregelt und andere hochgefahren werden (Redispatch). Netzausbau ist so wichtig wie neue Kraftwerke."),
        Lesson("akzeptanz", "Akzeptanz vor Ort",
            "Windräder, Biogas und Kohle stören die Nachbarn. Wer nicht gefragt wird, klagt. " +
                "Bürgerbeteiligung (Finanzierung beim Bauen) macht aus Gegnern Mitbesitzer, weil sie von der Anlage etwas haben."),
        Lesson("alter", "Anlagen altern",
            "Kraftwerke halten nicht ewig. Am Lebensende kann man erneuern, auf eine andere Technik umbauen, die Laufzeit mit einer Revision verlängern oder zurückbauen. Auf dem alten Grundstück ist ein Neubau günstiger als auf der grünen Wiese: Netzanschluss und Fläche sind schon da, dafür kostet der Abriss. " +
                "Das ist die Chance für den Wandel: Wer nur ersetzt, ändert nichts."),
        Lesson("kohle", "Kohle ist billig, aber teuer erkauft",
            "Kohlestrom ist günstig zu erzeugen, aber er verursacht den meisten CO₂-Ausstoß und Dreck vor Ort. " +
                "Ein Ausstieg braucht Ersatz, der verlässlich liefert, sonst steigen Importe und Preise."),
        Lesson("grundlast", "Regelbar und Grundlast",
            "Wasser, Biogas und Geothermie liefern verlässlich, auch bei Flaute. Sie sind teurer pro Kilowatt oder begrenzt (Fluss, Gülle, Bohrung), " +
                "aber sie sind das Rückgrat, auf dem Wind und Solar aufbauen."),
        Lesson("finanzierung", "Große Anlagen brauchen Kapital",
            "Kraftwerke kosten Millionen, bevor sie einen Euro verdienen. Kredite verteilen die Last über Jahre, kosten aber Zinsen. " +
                "Bürgerbeteiligung bringt Geld und Rückhalt, die Anwohner bekommen dafür Zinsen."),
    )

    private val byId = all.associateBy { it.id }
    fun get(id: String): Lesson? = byId[id]

    class Context(
        val dunkelflaute: Boolean,
        val congested: Boolean,
        val demandKw: Int,
        val buildingAnger: Int,
    )

    /** Lektionen, die jetzt zum ersten Mal passen. */
    fun due(state: GameState, c: Context): List<Lesson> {
        val out = mutableListOf<String>()
        val solarKw = state.plants.filter { it.type == PlantType.SOLAR }.sumOf { it.capacityKw } + state.trendKw[Trend.PV].orEmpty().values.sum()
        if (c.dunkelflaute) out += "dunkelflaute"
        if (state.gasShockMonths > 0) out += "gaspreis"
        if (state.monthOfYear in 4..8 && c.demandKw > 0 && solarKw > 0.9 * c.demandKw) out += "mittag"
        if (state.plants.any { it.type.isStorage }) out += "speicher"
        if (c.congested) out += "engpass"
        if (c.buildingAnger >= 2) out += "akzeptanz"
        if (state.plants.any { it.remainingMonths <= 24 }) out += "alter"
        if (state.month >= 24 && state.plants.any { it.type == PlantType.COAL }) out += "kohle"
        if (state.plants.any { it.type == PlantType.HYDRO || it.type == PlantType.BIOGAS || it.type == PlantType.GEOTHERMAL }) out += "grundlast"
        if (state.month >= 6 && state.budgetMio < 3.0) out += "finanzierung"
        return out.filter { it !in state.lessons }.mapNotNull { byId[it] }.take(1)
    }
}
