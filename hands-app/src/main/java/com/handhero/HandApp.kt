package com.handhero

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.handhero.data.Store
import com.handhero.session.SessionController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class HandApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store by lazy { Store(filesDir, scope) }
    val controller by lazy { SessionController(this, store, scope) }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(SESSION_CHANNEL, "Session in progress", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Lock-screen controls while you train"
                setSound(null, null)
                enableVibration(false)
            },
        )
    }

    companion object {
        const val SESSION_CHANNEL = "session_live"
    }
}

val Context.app: HandApp get() = applicationContext as HandApp
