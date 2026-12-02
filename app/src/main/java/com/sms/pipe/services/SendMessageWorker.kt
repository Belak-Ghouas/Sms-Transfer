package com.sms.pipe.services

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.sms.pipe.domain.models.PacketSlack
import com.sms.pipe.domain.repositories.MessagingRepository
import com.sms.pipe.domain.repositories.UserRepository
import com.sms.pipe.utils.ErrorCodes.MESSAGING_TEMPORARY_FAILURE
import org.koin.java.KoinJavaComponent.inject
import java.util.concurrent.TimeUnit
import com.sms.pipe.utils.Result as SendResult

/**
 * Sends to Slack a message that could not be delivered while the SMS broadcast was being handled.
 * It waits for a network connection and retries temporary failures with a growing delay.
 */
class SendMessageWorker(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {

    private val messagingRepository: MessagingRepository by inject(MessagingRepository::class.java)
    private val userRepository: UserRepository by inject(UserRepository::class.java)

    override suspend fun doWork(): Result {
        val channel = inputData.getString(KEY_CHANNEL)
        val content = inputData.getString(KEY_CONTENT)
        // The Slack token is read when the work runs, so it is not copied into the work queue
        // and a user who logged out in the meantime no longer forwards anything.
        val token = userRepository.getUser()?.slack_access_token
        if (channel.isNullOrEmpty() || content.isNullOrEmpty() || token.isNullOrEmpty()) {
            return Result.failure()
        }

        val result = messagingRepository.sendMessage(PacketSlack(content, channel, token))
        return when {
            result is SendResult.Success -> Result.success()
            result is SendResult.Failure && result.errorCode == MESSAGING_TEMPORARY_FAILURE &&
                runAttemptCount < MAX_ATTEMPTS - 1 -> Result.retry()
            else -> Result.failure()
        }
    }

    companion object {
        private const val TAG = "SendMessageWorker"
        private const val KEY_CHANNEL = "channel"
        private const val KEY_CONTENT = "content"
        private const val MAX_ATTEMPTS = 5
        private const val FIRST_RETRY_DELAY_SECONDS = 30L

        fun enqueue(context: Context, packet: PacketSlack) {
            try {
                val request = OneTimeWorkRequestBuilder<SendMessageWorker>()
                    .setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                    )
                    .setBackoffCriteria(
                        BackoffPolicy.EXPONENTIAL,
                        FIRST_RETRY_DELAY_SECONDS,
                        TimeUnit.SECONDS
                    )
                    .setInputData(workDataOf(KEY_CHANNEL to packet.to, KEY_CONTENT to packet.content))
                    .build()
                WorkManager.getInstance(context).enqueue(request)
            } catch (exception: IllegalStateException) {
                // Thrown when the message exceeds WorkManager's input size limit.
                Log.e(TAG, "Could not schedule the Slack message for a later attempt", exception)
            }
        }
    }
}
