package io.github.mazieb.westerwald.game

/** Setzt Straßennamen mit dem richtigen Artikel in einen Satz ein. */
object Places {
    private val withPreposition = setOf("am", "an", "auf", "im", "in", "zum", "zur", "vor", "hinter", "unter", "ober", "beim", "bei")
    private val masculine = listOf("weg", "ring", "platz", "markt", "hof", "damm", "berg", "hang", "pfad", "steig", "garten", "graben", "park")
    private val feminine = listOf("straße", "gasse", "allee", "chaussee", "zeile")

    /** „an der Hauptstraße“, „am Bodener Weg“, „Am Ahrbach“ oder „an der Steinernen Brücke“. */
    fun at(street: String): String {
        val last = street.lowercase()
        return when {
            street == EDGE -> "am $EDGE"
            last.substringBefore(' ') in withPreposition -> street
            feminine.any { last.endsWith(it) } -> "an der $street"
            masculine.any { last.endsWith(it) } -> "am $street"
            last.endsWith("brücke") -> "an der " + if (last.substringBefore(' ').endsWith("e") && ' ' in street) street.replaceFirst(" ", "n ") else street
            else -> "in der Straße $street"
        }
    }

    /** Name für Flächen ohne Straße in der Nähe. */
    const val EDGE = "Ortsrand"
}
