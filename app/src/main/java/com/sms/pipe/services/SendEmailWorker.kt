package com.sms.pipe.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.sms.pipe.R
import com.sms.pipe.data.ApiInterface
import com.sms.pipe.data.EmailForwardRequest
import com.sms.pipe.data.datasources.SecureDataStore
import com.sms.pipe.domain.models.PacketEmail
import com.sms.pipe.domain.repositories.UserRepository
import com.sms.pipe.utils.KEY_TOKEN
import com.sms.pipe.view.MainActivity
import org.koin.java.KoinJavaComponent.inject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

class SendEmailWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {

    private val api: ApiInterface by inject(ApiInterface::class.java)
    private val userRepository: UserRepository by inject(UserRepository::class.java)
    private val secureDataStore: SecureDataStore by inject(SecureDataStore::class.java)

    override suspend fun doWork(): Result {
        val owner = inputData.getString(KEY_OWNER)
        val content = inputData.getString(KEY_CONTENT)
        val requestId = inputData.getString(KEY_REQUEST_ID)
        val createdAt = inputData.getLong(KEY_CREATED_AT, 0)
        if (owner.isNullOrEmpty() || content.isNullOrEmpty() ||
            requestId.isNullOrEmpty() || createdAt <= 0
        ) {
            reportFailure(applicationContext, R.string.email_forward_failed)
            return Result.failure()
        }

        val user = userRepository.getUser()
        if (user == null || !user.logged || user.email != owner) {
            Log.w(TAG, "Email forwarding stopped because the account changed")
            return fail(R.string.email_forward_account_changed)
        }
        val token = secureDataStore.getString(KEY_TOKEN)
        if (token.isEmpty()) {
            reportFailure(applicationContext, R.string.email_forward_sign_in)
            return Result.failure()
        }

        return try {
            val response = api.forwardEmail(
                "Bearer $token", EmailForwardRequest(content, requestId, createdAt, owner)
            )
            when {
                response.isSuccessful -> Result.success()
                response.code() == 429 -> fail(R.string.email_forward_limit)
                response.code() == 401 || response.code() == 403 ->
                    fail(R.string.email_forward_sign_in)
                shouldRetry(response.code(), runAttemptCount) -> Result.retry()
                else -> fail(R.string.email_forward_failed)
            }
        } catch (exception: IOException) {
            if (runAttemptCount < MAX_ATTEMPTS - 1) Result.retry()
            else fail(R.string.email_forward_failed)
        }
    }

    private fun fail(message: Int): Result {
        reportFailure(applicationContext, message)
        return Result.failure()
    }

    companion object {
        private const val TAG = "SendEmailWorker"
        private const val KEY_OWNER = "owner"
        private const val KEY_CONTENT = "content"
        private const val KEY_REQUEST_ID = "request_id"
        private const val KEY_CREATED_AT = "created_at"
        private const val MAX_ATTEMPTS = 5
        const val ALERT_PREFERENCES = "email_forwarding_alerts"
        const val LAST_ALERT = "last_alert"

        internal fun shouldRetry(status: Int, attempt: Int): Boolean =
            status in listOf(500, 502, 503, 504) && attempt < MAX_ATTEMPTS - 1

        fun enqueue(context: Context, packet: PacketEmail) {
            try {
                val request = OneTimeWorkRequestBuilder<SendEmailWorker>()
                    .setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                    )
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .setInputData(workDataOf(
                        KEY_OWNER to packet.to,
                        KEY_CONTENT to packet.content,
                        KEY_REQUEST_ID to UUID.randomUUID().toString(),
                        KEY_CREATED_AT to System.currentTimeMillis()
                    ))
                    .build()
                WorkManager.getInstance(context).enqueue(request)
            } catch (exception: IllegalStateException) {
                Log.e(TAG, "Could not schedule email forwarding")
                reportFailure(context, R.string.email_forward_failed)
            } catch (exception: IllegalArgumentException) {
                Log.e(TAG, "Could not schedule email forwarding")
                reportFailure(context, R.string.email_forward_failed)
            }
        }

        fun reportFailure(context: Context, message: Int) {
            val text = context.getString(message)
            context.getSharedPreferences(ALERT_PREFERENCES, Context.MODE_PRIVATE)
                .edit().putString(LAST_ALERT, text).apply()

            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) {
                Log.w(TAG, "Notifications are disabled; the failure is available in the app")
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    TAG, context.getString(R.string.email_forward_notifications),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                context.getSystemService(NotificationManager::class.java)
                    .createNotificationChannel(channel)
            }
            val intent = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, TAG)
                .setSmallIcon(R.drawable.ic_mail_64)
                .setContentTitle(context.getString(R.string.email_forward_notifications))
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(intent)
                .build()
            try {
                manager.notify(204, notification)
            } catch (exception: SecurityException) {
                Log.w(TAG, "Notification permission is unavailable")
            }
        }
    }
}
