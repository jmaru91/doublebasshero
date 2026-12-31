package com.handhero.session

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.handhero.HandApp
import com.handhero.R
import com.handhero.app
import com.handhero.engine.Rating
import com.handhero.engine.TestItem
import com.handhero.ui.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps a session alive with the screen off, as in Double Bass Hero: foreground service
 * with lock-screen buttons, a wake lock, and headphone buttons (one press = pause or go
 * on, two = skip).
 */
class SessionService : LifecycleService() {
    private val session get() = app.controller
    private lateinit var media: MediaSessionCompat
    private var wakeLock: PowerManager.WakeLock? = null
    private var pendingPress: Job? = null
    private var lastShown = ""

    override fun onCreate() {
        super.onCreate()
        val n = build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIFICATION_ID, n)
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "handhero:session").apply { acquire(2 * 60 * 60 * 1000L) }
        media = MediaSessionCompat(this, "handhero").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onMediaButtonEvent(intent: Intent): Boolean {
                    val ev = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
                    if (ev.action != KeyEvent.ACTION_DOWN) return true
                    when (ev.keyCode) {
                        KeyEvent.KEYCODE_MEDIA_NEXT -> session.skip()
                        KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                        KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> headsetPress()
                        else -> return false
                    }
                    return true
                }
            })
            setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setActions(PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_SKIP_TO_NEXT)
                    .setState(PlaybackStateCompat.STATE_PLAYING, 0, 1f)
                    .build(),
            )
            isActive = true
        }
        lifecycleScope.launch {
            session.state.collect { s ->
                if (s == null || s.phase == Phase.DONE) {
                    ServiceCompat.stopForeground(this@SessionService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    // Changes at most once a second.
                    val key = "${s.index}|${s.phase}|${s.paused}|${s.countingIn}|${s.elapsedMs / 1000}|${s.needsRating}|${s.block.bpm}|${s.block.title}"
                    if (key != lastShown) {
                        lastShown = key
                        runCatching { NotificationManagerCompat.from(this@SessionService).notify(NOTIFICATION_ID, build()) }
                    }
                }
            }
        }
    }

    private fun headsetPress() {
        if (pendingPress?.isActive == true) {
            pendingPress?.cancel()
            pendingPress = null
            session.skip()
        } else {
            pendingPress = lifecycleScope.launch {
                delay(400)
                session.primary()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            PAUSE -> session.togglePause()
            SKIP -> session.skip()
            READY -> session.ready()
            CLEAN -> session.rate(Rating.CLEAN)
            SHAKY -> session.rate(Rating.SHAKY)
            BROKEN -> session.rate(Rating.BROKEN)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        media.isActive = false
        media.release()
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun action(name: String) = PendingIntent.getService(
        this, name.hashCode(), Intent(this, SessionService::class.java).setAction(name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun build(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val b = NotificationCompat.Builder(this, HandApp.SESSION_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_hands)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        val s = session.state.value ?: return b.setContentTitle("Hand Hero").build()
        fun ratings() {
            b.addAction(0, "Clean", action(CLEAN))
            b.addAction(0, "Shaky", action(SHAKY))
            b.addAction(0, "Broken", action(BROKEN))
        }
        val name = s.block.title + if (s.block.hasClick) " · ${s.block.bpm} BPM" else ""
        when (s.phase) {
            Phase.READY -> b.setContentTitle(name).setContentText(s.block.gear.title).addAction(0, "Start", action(READY))
            Phase.PLAY -> {
                b.setContentTitle(name)
                b.setContentText(if (s.paused) "Paused" else if (s.countingIn) "Count-in…" else "${clock(s.leftMs)} left")
                b.setProgress((s.block.millis / 1000).toInt(), (s.elapsedMs / 1000).toInt(), false)
                b.addAction(0, if (s.paused) "Resume" else "Pause", action(PAUSE))
                b.addAction(0, "Skip", action(SKIP))
            }
            Phase.CHANGE -> if (s.needsRating) {
                b.setContentTitle("Rate: $name").setContentText("Next: ${s.next?.title} · ${s.next?.gear?.title}")
                ratings()
            } else {
                b.setContentTitle("Next: ${s.next?.title}").setContentText("${s.next?.gear?.title} · in ${clock(s.leftMs)}")
                b.addAction(0, if (s.paused) "Resume" else "Pause", action(PAUSE))
                b.addAction(0, "Go now", action(READY))
            }
            Phase.ASK -> {
                b.setContentText(name)
                if (s.test?.item == TestItem.STAMINA) {
                    b.setContentTitle("How were the five minutes?")
                    ratings()
                } else {
                    b.setContentTitle("Clean and relaxed?")
                    b.addAction(0, "Yes", action(CLEAN))
                    b.addAction(0, "No", action(BROKEN))
                }
            }
            Phase.DONE -> b.setContentTitle("Hand Hero")
        }
        return b.build()
    }

    companion object {
        const val NOTIFICATION_ID = 1
        private const val PAUSE = "hands.PAUSE"
        private const val SKIP = "hands.SKIP"
        private const val READY = "hands.READY"
        private const val CLEAN = "hands.CLEAN"
        private const val SHAKY = "hands.SHAKY"
        private const val BROKEN = "hands.BROKEN"

        fun clock(ms: Long): String = "${ms / 60_000}:${"%02d".format(ms / 1000 % 60)}"
    }
}
