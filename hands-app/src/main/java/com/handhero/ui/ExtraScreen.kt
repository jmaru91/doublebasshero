package com.handhero.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp

private class Note(val title: String, val group: String, val lines: List<String>)

/** Short notes in our own words; the chapter numbers point back to the course. */
private val notes = listOf(
    Note("Wrist stroke", "Technique · ch. 3", listOf(
        "Keep the hand closed for as long as you can, so the wrist does the work.",
        "Muscle for the stroke only. Let go at impact and the rebound lifts the hand.",
        "The hand opens by itself at high speed. Push that point to a faster tempo, a bit at a time.",
    )),
    Note("Open / close", "Technique · ch. 13, 14, 21, 34", listOf(
        "Two strokes from one wrist movement: throw with the wrist and open the hand, then close the fingers to play the second.",
        "A weak second stroke usually comes from a weak first one: no throw, no rebound to catch.",
        "The wrist is neutral at impact. A bent wrist locks the fingers.",
        "Little and ring finger stay on the stick. The ring finger does most of the second stroke.",
        "If it sounds like a shuffle, slow down and compare it with the same 8ths by wrist.",
        "To play 16ths open / close at a tempo, you need clean triplets by wrist at that same tempo.",
    )),
    Note("Weaker hand", "Technique · ch. 15, 18", listOf(
        "It lacks control more than muscle. Leading with it, and listening to it, is what helps most.",
    )),
    Note("Tension", "Technique · ch. 1, 32", listOf(
        "Breathe out, drop the shoulders, look ahead and not down at the pad.",
        "Stiff on 16ths? Go to triplets or 8ths without stopping, then come back.",
        "Repeating a wrong motion trains the wrong motion. Slower is better than forced.",
    )),
    Note("Pad and posture", "Technique · ch. 1, 11", listOf(
        "Pad on a stand, a round stool, no sofa. Sticks about parallel to the floor when they land.",
        "On the kit, keep the grip you use on the pad and move from shoulders and elbows.",
    )),
    Note("Accents on one hand", "Accents · ch. 29", listOf(
        "16ths with one hand, accent on the first of every four. Two bars, then move it to the second, the third, the fourth.",
        "Same with the other hand. Keep the quiet strokes loud enough to be heard in a mix.",
        "Then 32nds: one hand keeps its accents, the other fills in quietly between them.",
    )),
    Note("Accents in blasts", "Accents · ch. 29, 30", listOf(
        "Both hands together: one plays the moving accent, the other stays flat.",
        "On the kit: snare even, accents on the bell of the ride.",
    )),
    Note("Accents in fills", "Accents · ch. 10, 30", listOf(
        "Two bars of accents alone, then two bars with the ghost notes filled in. Singles, doubles, paradiddles.",
        "Accents to the toms, ghost notes on the snare.",
    )),
    Note("After playing", "Stretching · ch. 23", listOf(
        "Join your hands and draw slow circles with the wrists.",
        "Arm straight, wrist bent back, other hand pulling gently. Then bend it the other way. 20 seconds each side.",
        "Roll the shoulders forward and back. Slow half circles with the head.",
        "A mild pull is fine, pain is not. Breathe out slowly.",
        "Before playing keep it short and moving: long holds are for afterwards.",
    )),
    Note("Away from the pad", "Stretching · ch. 22, 23", listOf(
        "Finger warm-up from session A: works anywhere, also before a gig.",
        "A hand gripper, closed at a steady pace, not slowly.",
        "A rubber band around the fingers, to train opening as well.",
    )),
)

@Composable
fun ExtraScreen() = Page("Extra", "Optional. None of this counts towards the plan.") {
    var open by rememberSaveable { mutableStateOf("Open / close") }
    notes.forEach { n ->
        val on = open == n.title
        Card(onClick = { open = if (on) "" else n.title }, border = if (on) C.lineStrong else C.line) {
            Hud(n.title, 22.sp)
            Body(n.group, color = C.muted, size = 13.sp)
            if (on) n.lines.forEach { Body(it, size = 16.sp) }
        }
    }
    Body("Technique notes after Kevin Paradis' Full Hand Technique Course, in short. The course explains and shows each one.", color = C.muted, size = 13.sp)
}
