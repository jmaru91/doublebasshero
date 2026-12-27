package com.doublebasshero.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doublebasshero.data.Backups
import com.doublebasshero.engine.Levels
import java.time.LocalDate

/** Settings: save everything to a file, or put a file back. */
@Composable
fun BackupCard(vm: AppViewModel) {
    val message by vm.backupMessage.collectAsState()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(vm::exportBackup) }
    Card {
        Body("One file with your level, BPMs, history and settings. Keep it off this phone, for example on Google Drive.", size = 13.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("Export", { save.launch(Backups.fileName(LocalDate.now())) }, Modifier.weight(1f), C.text, C.speed)
            RestoreButton(vm, "Import", Modifier.weight(1f))
        }
        if (message.isNotEmpty()) Body(message, color = C.hybrid, size = 13.sp)
    }
}

@Composable
fun RestoreButton(vm: AppViewModel, text: String, modifier: Modifier = Modifier) {
    // Any type: some file apps don't know JSON. The content is checked.
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::readBackup) }
    GhostButton(text, { open.launch(arrayOf("*/*")) }, modifier)
}

/** Shown over any screen: what is in the chosen file, before it replaces what is on the phone. */
@Composable
fun RestoreDialog(vm: AppViewModel) {
    val pending by vm.pendingBackup.collectAsState()
    val current by vm.data.collectAsState()
    val b = pending ?: return
    val cancel = { vm.pendingBackup.value = null }
    Modal(cancel) {
        Hud("Restore this backup?", 26.sp)
        Body(
            "Saved ${b.date.label()} ${b.date.year}: level ${Levels.forTrueBpm(b.profile.trueBpm).number}, True BPM ${b.profile.trueBpm}, " +
                "${b.sessions.size} session${if (b.sessions.size == 1) "" else "s"}.",
        )
        current?.let {
            Body(
                "It replaces everything on this phone (True BPM ${it.profile.trueBpm}, ${it.sessions.size} session${if (it.sessions.size == 1) "" else "s"}). This can't be undone: export first if in doubt.",
                color = C.bad, size = 13.sp,
            )
        }
        PrimaryButton("Restore", { vm.restoreBackup() })
        GhostButton("Cancel", cancel, Modifier.fillMaxWidth())
    }
}
