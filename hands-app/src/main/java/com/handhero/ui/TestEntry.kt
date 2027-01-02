package com.handhero.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handhero.engine.Rating
import com.handhero.engine.TestResult

/** Results from an earlier test, typed in: after reinstalling, or from a test done elsewhere. */
@Composable
fun TestEntry(onClose: () -> Unit, onSave: (TestResult) -> Unit) {
    val names = listOf("Singles", "Doubles", "Paradiddles", "Right, wrist", "Left, wrist", "Right, open / close", "Left, open / close")
    var v by remember { mutableStateOf(listOf(200, 180, 180, 170, 170, 160, 160)) }
    var stamina by remember { mutableStateOf(Rating.CLEAN) }
    fun change(i: Int, d: Int) { v = v.mapIndexed { k, x -> if (k == i) (x + d).coerceIn(60, 300) else x } }
    Label("Your last clean tempo")
    names.forEachIndexed { i, n ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(n, color = C.textSoft, fontSize = 15.sp, modifier = Modifier.weight(1f))
            GhostButton("−", { change(i, -10) }, Modifier.width(52.dp))
            Hud("${v[i]}", 24.sp, modifier = Modifier.width(48.dp), align = TextAlign.Center)
            GhostButton("+", { change(i, 10) }, Modifier.width(52.dp))
        }
    }
    Body("Five minutes of 16ths at 130")
    ChoiceRow(Rating.entries.map { Triple(it.title, it.color(), it == stamina) }, { stamina = Rating.entries[it] })
    PrimaryButton("Save", { onSave(TestResult(v[0], v[1], v[2], v[3], v[4], v[5], v[6], stamina)); onClose() })
    GhostButton("Cancel", onClose, Modifier.fillMaxWidth(), color = C.muted)
}
