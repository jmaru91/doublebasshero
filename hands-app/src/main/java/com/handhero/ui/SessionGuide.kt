package com.handhero.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handhero.engine.Kind

/** What a session is for and what you play in it. */
private class Guide(val why: String, val base: String, val harder: String, val feel: String)

private fun guide(k: Kind): Guide = when (k) {
    Kind.A -> Guide(
        "You learn to get two strokes out of one wrist movement: the wrist throws, the fingers catch.",
        "Five minutes without a click to find the flow, then quarters to 8ths, one hand at a time.",
        "The same notes by wrist, then open / close. They must sound identical. Then one hand each way.",
        "Slow and loose. Speed doesn't matter here.",
    )
    Kind.B -> Guide(
        "Cleaner single strokes, and a weaker hand that keeps up with the other.",
        "Very short groups that double in length, up to 16 bars. Hands apart, then together.",
        "One hand plays 8ths without stopping, the other joins every 4 bars. Then they swap roles.",
        "Every long group feels like the short one before it.",
    )
    Kind.C -> Guide(
        "Takes open / close out of the exercise and into your playing, by switching to it on the move.",
        "8ths, triplets, 16ths and back. Wrist on the slower ones, open / close on the 16ths.",
        "Right hand, left hand, then both at double speed, through 8ths, triplets and 16ths.",
        "You land on each new speed at once, without searching for it.",
    )
    Kind.D -> Guide(
        "Stamina for blast beats: long stretches at an even volume, without stiffening up.",
        "Right hand, left hand, then both, in longer and longer groups. Two minutes of easy playing between tempos.",
        "Three runs of five minutes of 16ths, with two minutes of easy playing between them.",
        "Hard work, but never forced. If you stiffen up, slow down without stopping.",
    )
}

/** [phase]: 1 or 2 shows only what is played now, null shows both. */
@Composable
fun GuideText(k: Kind, phase: Int? = null) {
    val g = guide(k)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Body(g.why, size = 16.sp, color = C.text)
        if (phase != 2) Entry(if (phase == null) "Weeks 1 to 3" else "What you play", g.base)
        if (phase != 1) Entry(if (phase == null) "From week 4" else "What you play", g.harder)
        Entry("How it should feel", g.feel)
    }
}

@Composable
private fun Entry(title: String, text: String) = Column {
    Text(title, color = C.muted, fontSize = 13.sp)
    Body(text, size = 15.sp)
}

/** The four sessions; a tap opens one. */
@Composable
fun SessionGuide() = Card {
    var open by rememberSaveable { mutableStateOf<Kind?>(null) }
    Label("The four sessions")
    Kind.entries.forEach { k ->
        Column(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { open = if (open == k) null else k },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Tile(k.name, k.color(), C.ink, 44.dp, 34.dp, size = 18.sp)
                HGap(12.dp)
                Column(Modifier.weight(1f)) {
                    Text(k.title, color = C.text, fontSize = 16.sp)
                    Text(k.aim, color = C.muted, fontSize = 13.sp)
                }
                Text(if (open == k) "Close" else "Read", color = C.speedSoft, fontSize = 14.sp)
            }
            if (open == k) GuideText(k)
        }
    }
    Body("Each one takes about 30 minutes, once a week: warm-up, the exercise from slow to fast tempos, a slow ending.", color = C.muted, size = 13.sp)
}
