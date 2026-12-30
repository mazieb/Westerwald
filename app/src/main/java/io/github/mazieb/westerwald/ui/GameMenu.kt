package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mazieb.westerwald.game.Scenario
import io.github.mazieb.westerwald.game.SlotInfo
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Alles, was das Spielmenü kann. Speichern und Laden melden zurück, ob es geklappt hat. */
class GameMenuActions(
    val slots: List<SlotInfo?> = emptyList(),
    val onOpen: () -> Unit = {},
    val onSave: (Int) -> Boolean = { false },
    val onLoad: (Int) -> Boolean = { false },
)

private class Question(val title: String, val text: String, val confirm: String, val action: () -> Unit)

/** Spielmenü: speichern, laden, neu beginnen und dabei das Szenario wählen. */
@Composable
fun GameMenu(actions: GameMenuActions, current: Scenario, onNew: (Scenario) -> Unit, onClose: () -> Unit) {
    var question by remember { mutableStateOf<Question?>(null) }
    var note by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var scenario by remember { mutableStateOf(current) }
    LaunchedEffect(Unit) { actions.onOpen() }

    fun save(slot: Int) {
        note = if (actions.onSave(slot)) "Auf Platz ${slot + 1} gespeichert." to true else "Speichern hat nicht geklappt." to false
    }

    Surface(Modifier.fillMaxSize(), color = Bp.Background) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Spielmenü", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                HelpToggle()
            }
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { PicIcon(Pic.PLAY, Bp.Background, Modifier.padding(end = 8.dp), size = 16.dp); Text("Weiterspielen") }

            SectionTitle("Speichern und laden")
            Why("Dein laufendes Spiel sichert die App von selbst. Auf diese Plätze legst du Zwischenstände.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
            note?.let { (text, ok) -> Text(text, style = MaterialTheme.typography.bodySmall, color = if (ok) Bp.Ok else Bp.Bad) }
            actions.slots.forEachIndexed { i, info ->
                Card {
                    Text("Platz ${i + 1}" + if (info == null) ": leer" else "", style = MaterialTheme.typography.titleSmall)
                    if (info != null) {
                        Text(
                            (if (info.round > 1) "Runde ${info.round} · " else "") + "${Texts.date(info.month)} · ${Texts.mio(info.budgetMio)} · Vertrauen ${info.trust.roundToInt()}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Why("gespeichert am ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.GERMANY).format(Date(info.savedAt))}", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (info == null) save(i)
                                else question = Question("Platz ${i + 1} überschreiben?", "Der Stand vom ${Texts.date(info.month)} geht dabei verloren.", "Überschreiben") { save(i) }
                            },
                            modifier = Modifier.weight(1f),
                        ) { PicIcon(Pic.SAVE, Bp.Accent, Modifier.padding(end = 6.dp), size = 18.dp); Text("Speichern", maxLines = 1) }
                        Button(
                            onClick = {
                                question = Question("Platz ${i + 1} laden?", "Dein laufendes Spiel wird ersetzt. Speichere es vorher, wenn du es behalten willst.", "Laden") {
                                    if (actions.onLoad(i)) onClose() else note = "Dieser Spielstand lässt sich nicht laden." to false
                                }
                            },
                            enabled = info != null, modifier = Modifier.weight(1f),
                        ) { PicIcon(Pic.LOAD, if (info != null) Bp.Background else Bp.TextDim, Modifier.padding(end = 6.dp), size = 18.dp); Text("Laden", maxLines = 1) }
                    }
                }
            }

            SectionTitle("Neues Spiel")
            Card {
                Why("Wähle ein Szenario: Es bestimmt, wie sich Preise, Zinsen und Krisen entwickeln.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
                Scenario.entries.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().clickable { scenario = s }.background(if (s == scenario) Bp.Surface else Bp.SurfaceHigh, RoundedCornerShape(6.dp)).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = s == scenario, onClick = { scenario = s })
                        Column(Modifier.weight(1f)) {
                            Text(s.label, style = MaterialTheme.typography.bodyMedium)
                            if (s == scenario || LocalExplain.current.on) Text(s.text, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                        }
                    }
                }
                Button(
                    onClick = {
                        question = Question("Neues Spiel?", "Dein laufendes Spiel geht verloren. Gespeicherte Plätze bleiben erhalten.", "Neu beginnen") { onNew(scenario) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Neu beginnen …") }
            }
        }
    }

    question?.let { q ->
        AlertDialog(
            onDismissRequest = { question = null },
            title = { Text(q.title) },
            text = { Text(q.text) },
            confirmButton = { TextButton(onClick = { question = null; q.action() }) { Text(q.confirm) } },
            dismissButton = { TextButton(onClick = { question = null }) { Text("Abbrechen") } },
        )
    }
}
