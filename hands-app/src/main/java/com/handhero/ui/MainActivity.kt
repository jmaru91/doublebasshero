package com.handhero.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.handhero.app
import com.handhero.data.Store
import com.handhero.session.Phase
import com.handhero.session.SessionController
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val today = MutableStateFlow(LocalDate.now())
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            HandTheme {
                val live by app.controller.state.collectAsState()
                val date by today.collectAsState()
                val playing = live != null && live?.phase != Phase.DONE
                LaunchedEffect(playing) {
                    if (playing) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                App(app.store, app.controller, date) {
                    if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        today.value = LocalDate.now()
    }
}

enum class Tab(val title: String, val icon: ImageVector) {
    TODAY("Today", Icons.home), WEEK("Week", Icons.calendar), PROGRESS("Progress", Icons.chart), EXTRA("Extra", Icons.book), SETTINGS("Settings", Icons.gear)
}

@Composable
fun App(store: Store, session: SessionController, today: LocalDate, askNotifications: () -> Unit) {
    val data by store.data.collectAsState()
    val live by session.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    Box(Modifier.fillMaxSize().background(C.night).statusBarsPadding().navigationBarsPadding()) {
        val s = live
        when {
            !data.onboarded -> OnboardingScreen(store, today, askNotifications)
            s != null -> PlayerScreen(s, session, data)
            else -> Column(Modifier.fillMaxSize()) {
                BackHandler(enabled = tab != Tab.TODAY) { tab = Tab.TODAY }
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        Tab.TODAY -> TodayScreen(data, store, session, today)
                        Tab.WEEK -> WeekScreen(data, store, today)
                        Tab.PROGRESS -> ProgressScreen(data)
                        Tab.EXTRA -> ExtraScreen()
                        Tab.SETTINGS -> SettingsScreen(data, store, session, today)
                    }
                }
                Row(Modifier.fillMaxWidth().background(C.navBar).padding(top = 6.dp, bottom = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Tab.entries.forEach { t -> NavItem(t, t == tab) { tab = t } }
                }
            }
        }
    }
}

@Composable
private fun RowScope.NavItem(t: Tab, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) C.speed else C.dim
    Column(
        Modifier.weight(1f).clickable(role = Role.Tab, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(t.icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Text(t.title, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
