package com.pocketkeyboard.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.pocketkeyboard.MainActivity
import com.pocketkeyboard.R

/**
 * Foreground service that keeps the camera/microphone streamers alive while the phone sleeps.
 *
 * Android 9+ revokes camera and microphone access once an app leaves the foreground: after a short
 * grace period (~10-15 s) the camera device dies with `ERROR_CAMERA_DISABLED` (error 3) and the
 * microphone with the same restriction. A foreground service with the matching type (`camera` /
 * `microphone`) is exempt from that rule, so capture keeps running with the screen off.
 *
 * Camera and microphone are while-in-use permissions, so [start] must happen while the app is
 * visible (MediaScreen does that while the user watches the page); Android 12+ throws when a
 * foreground service of these types is started from the background.
 */
class MediaForegroundService : Service() {
    companion object {
        private const val CHANNEL_ID = "pocketkeyboard_media_stream"
        private const val NOTIFICATION_ID = 4711
        private const val EXTRA_CAMERA = "camera"
        private const val EXTRA_MIC = "microphone"

        /** Promotes the service to the foreground with the given capture types. Call while the app is visible. */
        fun start(context: Context, camera: Boolean, mic: Boolean) {
            val intent = Intent(context, MediaForegroundService::class.java)
                .putExtra(EXTRA_CAMERA, camera)
                .putExtra(EXTRA_MIC, mic)
            try {
                context.startForegroundService(intent)
            } catch (_: Exception) {
                // Android 12+ throws ForegroundServiceStartNotAllowedException when the app is not
                // visible; the page composes again (and retries) the next time it is visible.
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, MediaForegroundService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    /** Types already promoted; -1 means the service is not in the foreground yet. */
    private var foregroundType = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val camera = intent?.getBooleanExtra(EXTRA_CAMERA, false) ?: false
        val mic = intent?.getBooleanExtra(EXTRA_MIC, false) ?: false
        if (!camera && !mic) {
            stopSelf()
            return START_NOT_STICKY
        }
        promoteToForeground(camera, mic)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun promoteToForeground(camera: Boolean, mic: Boolean) {
        var wanted = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (camera) wanted = wanted or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            if (mic) wanted = wanted or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        if (wanted == foregroundType) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, buildNotification(camera, mic), wanted)
            } else {
                startForeground(NOTIFICATION_ID, buildNotification(camera, mic))
            }
            foregroundType = wanted
        } catch (_: Exception) {
            // Android 14 re-checks the while-in-use permission on every promotion; if a promotion
            // fails while the service is already foreground, keep the old types and carry on.
            if (foregroundType == -1) stopSelf()
        }
    }

    private fun buildNotification(camera: Boolean, mic: Boolean): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Media streaming", NotificationManager.IMPORTANCE_LOW)
        )
        val text = when {
            camera && mic -> "Camera and microphone streaming to the PC"
            camera -> "Camera streaming to the PC"
            else -> "Microphone streaming to the PC"
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_camera)
            .setContentTitle("PocketKeyboard")
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .build()
    }
}