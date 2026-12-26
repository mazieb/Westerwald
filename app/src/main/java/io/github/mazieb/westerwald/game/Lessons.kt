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
        Lesson("zeithorizont", "Stunden, Tage, Monate",
            "Strom lässt sich unterschiedlich weit verschieben. Kurzfristig, über Stunden, helfen Tarife, Heimspeicher und Batterien. " +
                "Mittelfristig, über Tage, zählt der Vorrat: Pumpspeicher und andere Langzeitspeicher. Langfristig, vom Sommer in den Winter, schafft es bisher nur Wasserstoff. " +
                "Unter Netz › Analyse siehst du, wie weit du schon kommst."),
        Lesson("engpass", "Netzengpass",
            "Strom nützt nichts, wenn die Leitung zu schwach ist. Wo erzeugt wird, ist oft nicht dort, wo verbraucht wird. " +
                "Dann müssen Anlagen abgeregelt und andere hochgefahren werden (Redispatch). Netzausbau ist so wichtig wie neue Kraftwerke."),
        Lesson("akzeptanz", "Akzeptanz vor Ort",
            "Windräder, Biogas und Kohle stören die Nachbarn. Wer nicht gefragt wird, klagt. " +
                "Bürgerbeteiligung (Finanzierung beim Bauen) macht aus Gegnern Mitbesitzer, weil sie von der Anlage etwas haben."),
        Lesson("flaechen", "Platz ist knapp",
            "Gute Windflächen, Flüsse und freie Äcker gibt es nicht unbegrenzt. Auf den Kuppen weht viel Wind, in Tälern wenig: Dort laufen Windräder weniger Volllaststunden, und der Strom wird teurer. " +
                "Deshalb kommt ein Teil von weit her, zum Beispiel von der Nordsee. Dafür braucht es starke Leitungen."),
        Lesson("alter", "Anlagen altern",
            "Kraftwerke halten nicht ewig. Am Lebensende kann man erneuern, auf eine andere Technik umbauen, die Laufzeit mit einer Revision verlängern oder zurückbauen. Auf dem alten Grundstück ist ein Neubau günstiger als auf der grünen Wiese: Netzanschluss und Fläche sind schon da, dafür kostet der Abriss. " +
                "Das ist die Chance für den Wandel: Wer nur ersetzt, ändert nichts."),
        Lesson("kohle", "Kohle war billig, wird aber teuer",
            "Der Brennstoff ist günstig, aber für jede Tonne CO₂ braucht man ein Zertifikat, und Kohle stößt am meisten aus. Dazu kommt der Dreck vor Ort. " +
                "Ein Ausstieg braucht Ersatz, der verlässlich liefert, sonst steigen Importe und Preise."),
        Lesson("grundlast", "Regelbar und Grundlast",
            "Wasser, Biogas und Geothermie liefern verlässlich, auch bei Flaute. Sie sind teurer pro Kilowatt oder begrenzt (Fluss, Gülle, Bohrung), " +
                "aber sie sind das Rückgrat, auf dem Wind und Solar aufbauen."),
        Lesson("finanzierung", "Große Anlagen brauchen Kapital",
            "Kraftwerke kosten Millionen, bevor sie einen Euro verdienen. Kredite verteilen die Last über Jahre, kosten aber Zinsen. " +
                "Bürgerbeteiligung bringt Geld und Rückhalt, die Anwohner bekommen dafür Zinsen."),
        Lesson("netzentgelt", "Netzentgelte: Die Spitze zählt",
            "Für den Anschluss ans Überlandnetz zahlst du nach der höchsten Lastspitze der letzten 12 Monate, nicht nach der Strommenge. " +
                "Ein einziger kalter Winterabend macht das ganze Jahr teurer. Eigene Kraftwerke, Batterien und Lastverschiebung senken die Spitze."),
        Lesson("reform", "Wer bezahlt das Netz?",
            "Lange zahlten nur Verbraucher. Weil immer mehr Haushalte eigenen Solarstrom nutzen, verteilen sich die Kosten auf weniger Kilowattstunden. " +
                "Ab 2029 sollen deshalb in Deutschland auch Kraftwerke und Speicher ein Entgelt zahlen. Kritiker warnen, dass das neue Anlagen bremst."),
        Lesson("regulierung", "Netze sind ein Monopol",
            "Niemand baut ein zweites Stromnetz daneben, also fehlt der Wettbewerb. Deshalb begrenzt eine Behörde, wie viel ein Netzbetreiber verdienen darf. " +
                "Für Investitionen gibt es eine Rendite, Extragewinne gehen an die Kunden zurück."),
        Lesson("fachkraefte", "Geld allein baut kein Netz",
            "Für die Energiewende fehlen Elektriker, Tiefbauer und Planer, und auf große Trafos wartet man Jahre. " +
                "Wer früh bestellt und mit Vorfertigung arbeitet, kommt besser durch solche Engpässe."),
        Lesson("co2preis", "Der CO₂-Preis",
            "Kraftwerke brauchen für jede Tonne CO₂ ein Zertifikat. Es gibt jedes Jahr weniger davon, also werden sie auf Dauer teurer. " +
                "So wird Kohlestrom unattraktiv, ohne dass man ihn verbieten muss."),
        Lesson("reifegrad", "Vom Labor ins Netz",
            "Manche Technik ist fertig, manche läuft gerade an, manche gibt es nur im Labor. Zwischen Durchbruch und Massenprodukt liegen oft Jahrzehnte. " +
                "Wer nur auf Wunder wie die Fusion wartet, verliert Zeit, die vorhandene Technik schon nutzen könnte."),
    )

    private val byId = all.associateBy { it.id }
    fun get(id: String): Lesson? = byId[id]

    class Context(
        val dunkelflaute: Boolean,
        val congested: Boolean,
        val demandKw: Int,
        val buildingAnger: Int,
        val clawback: Boolean = false,
    )

    /** Lektionen, die jetzt zum ersten Mal passen. */
    fun due(state: GameState, c: Context): List<Lesson> {
        val out = mutableListOf<String>()
        val solarKw = state.plants.filter { it.type == PlantType.SOLAR }.sumOf { it.capacityKw } + state.trendKw[Trend.PV].orEmpty().values.sum()
        if (c.dunkelflaute) out += "dunkelflaute"
        if (state.market.on(MarketEvent.GAS_CRISIS)) out += "gaspreis"
        if (state.monthOfYear in 4..8 && c.demandKw > 0 && solarKw > 0.9 * c.demandKw) out += "mittag"
        if (state.plants.any { it.type.isStorage }) out += "speicher"
        if (state.plants.any { it.type.isStorage && it.type != PlantType.BATTERY } || state.has(Tech.VPP) || state.has(Tech.DYNAMIC_TARIFF)) out += "zeithorizont"
        if (c.congested) out += "engpass"
        if (c.buildingAnger >= 2) out += "akzeptanz"
        if (Ground.use(state).any { (it.resource == Resource.LAND || it.resource == Resource.WIND) && it.used >= 0.6 * it.total } || state.plants.any { Ground.isFar(state, it.stationId) }) out += "flaechen"
        if (state.plants.any { it.remainingMonths <= 24 }) out += "alter"
        if (state.month >= 24 && state.plants.any { it.type == PlantType.COAL }) out += "kohle"
        if (state.plants.any { it.type == PlantType.HYDRO || it.type == PlantType.BIOGAS || it.type == PlantType.GEOTHERMAL }) out += "grundlast"
        if (state.month >= 10) out += "netzentgelt"
        if (state.market.reformed) out += "reform"
        if (c.clawback) out += "regulierung"
        if (state.market.on(MarketEvent.LABOR_SHORTAGE) || state.market.on(MarketEvent.TRAFO_SHORTAGE)) out += "fachkraefte"
        if (state.month >= 18) out += "co2preis"
        if (state.techs.size >= 2) out += "reifegrad"
        if (state.month >= 6 && state.budgetMio < 3.0) out += "finanzierung"
        return out.filter { it !in state.lessons }.mapNotNull { byId[it] }.take(1)
    }
}
