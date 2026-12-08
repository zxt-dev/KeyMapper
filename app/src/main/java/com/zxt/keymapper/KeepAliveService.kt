package com.zxt.keymapper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings

fun startKeepAlive(ctx: Context) {
    try {
        ctx.startForegroundService(Intent(ctx, KeepAliveService::class.java))
    } catch (e: Exception) {
    }
}

fun stopKeepAlive(ctx: Context) {
    try {
        ctx.stopService(Intent(ctx, KeepAliveService::class.java))
    } catch (e: Exception) {
    }
}

/**
 * Keeps KeyMapper's process alive with a status notification (so the phone is less likely to put it
 * to sleep) and gives quick controls: Shut off / Turn on and Hide / show overlay.
 */
class KeepAliveService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            update()
            handler.postDelayed(this, 4000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel("keymapper", "KeyMapper status", NotificationManager.IMPORTANCE_LOW)
        )
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(1, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(1, build())
            }
        } catch (e: Exception) {
            stopSelf()
            return
        }
        handler.postDelayed(tick, 4000L)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "OFF" -> KeyMapperService.instance?.setMaster(false)
            "ON" -> KeyMapperService.instance?.setMaster(true)
            "HIDE" -> KeyMapperService.instance?.toggleHidden()
        }
        update()
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    private fun update() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(1, build())
    }

    @Suppress("DEPRECATION")
    private fun action(label: String, act: String, code: Int): Notification.Action {
        val pi = PendingIntent.getService(
            this, code,
            Intent(this, KeepAliveService::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Action.Builder(0, label, pi).build()
    }

    private fun build(): Notification {
        val svc = KeyMapperService.instance
        val text: String
        val tap: PendingIntent
        if (svc == null) {
            text = "Service is OFF. Tap to turn it on in Accessibility settings."
            tap = PendingIntent.getActivity(
                this, 0,
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            text = if (svc.master) "Active. Keys, macros and mouse are on." else "Shut off. Nothing is active."
            tap = PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE
            )
        }
        val b = Notification.Builder(this, "keymapper")
        b.setSmallIcon(android.R.drawable.ic_menu_manage)
        b.setContentTitle("KeyMapper")
        b.setContentText(text)
        b.setContentIntent(tap)
        b.setOngoing(true)
        if (svc != null) {
            if (svc.master) b.addAction(action("Shut off", "OFF", 1)) else b.addAction(action("Turn on", "ON", 2))
            b.addAction(action("Hide / show", "HIDE", 3))
        }
        return b.build()
    }
}
