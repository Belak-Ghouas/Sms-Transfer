package com.sms.pipe.services

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.sms.pipe.R
import com.sms.pipe.view.splash.SplashScreenActivity

class AnnouncementMessagingService : FirebaseMessagingService() {

    @Deprecated("Deprecated in Java")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.i(TAG, "FCM registration token refreshed $token")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val announcement = message.notification
        if (announcement == null) {
            Log.w(TAG, "Ignoring push without a notification payload")
            return
        }
        val manager = NotificationManagerCompat.from(this)
        if (!manager.areNotificationsEnabled() ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) !=
                    PackageManager.PERMISSION_GRANTED)
        ) {
            Log.i(TAG, "Announcement notifications are disabled")
            return
        }
        createChannel(this)
        val intent = Intent(this, SplashScreenActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val openApp = PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_sms)
            .setLargeIcon(applicationInfo.loadIcon(packageManager).toBitmap())
            .setContentTitle(announcement.title ?: getString(R.string.app_name))
            .setContentText(announcement.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(announcement.body))
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .build()
        try {
            manager.notify(message.messageId ?: TAG, 300, notification)
        } catch (exception: SecurityException) {
            Log.w(TAG, "Announcement notification permission was revoked", exception)
        }
    }

    companion object {
        private const val TAG = "Announcements"
        const val CHANNEL_ID = "app_announcements"

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID, context.getString(R.string.app_announcements),
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description =
                            context.getString(R.string.app_announcements_channel_description)
                    }
                )
            }
        }
    }
}
