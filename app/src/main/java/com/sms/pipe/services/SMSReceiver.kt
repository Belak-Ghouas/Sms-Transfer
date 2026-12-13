package com.sms.pipe.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.sms.pipe.data.models.MessageModel
import com.sms.pipe.domain.models.PacketEmail
import com.sms.pipe.domain.models.PacketSlack
import com.sms.pipe.domain.usecases.InitMessagingUseCase
import com.sms.pipe.domain.usecases.OnSMSReceivedUseCase
import com.sms.pipe.utils.Result
import com.sms.pipe.utils.doIfSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.java.KoinJavaComponent.inject


class SMSReceiver : BroadcastReceiver() {

    private val tag = " SMSReceiver "
    private val initMessagingUseCase : InitMessagingUseCase by inject(InitMessagingUseCase::class.java)
    private val onSmsReceivedUseCase : OnSMSReceivedUseCase by inject(OnSMSReceivedUseCase::class.java)

    override fun onReceive(context: Context?, intent: Intent?) {
        Log.d(tag,"On SMS received")
        if (context == null || intent == null) {
            Log.e(tag, "the context or the intent is null")
            return
        }
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        // Keeps the process alive until the forwarding below has finished; without it Android
        // may stop the app as soon as onReceive returns, before the message is sent.
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                extractMessage(intent).doIfSuccess { message ->
                    onSmsReceivedUseCase(message).forEach { unsent ->
                        when (unsent) {
                            is PacketSlack -> SendMessageWorker.enqueue(appContext, unsent)
                            is PacketEmail -> SendEmailWorker.enqueue(appContext, unsent)
                            else -> Log.e(tag, "Unsupported forwarding destination")
                        }
                    }
                }
            } catch (exception: Exception) {
                Log.e(tag, "failed to forward the received SMS", exception)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun extractMessage(intent: Intent): Result<MessageModel> {
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) {
            Log.e(tag, "No SMS messages found in intent")
            return Result.Failure(1000, "the smsBundle is null")
        }
        val messageModel = MessageModel()
        val smsBody = StringBuilder()
        for (message in messages) {
            messageModel.sender = message.displayOriginatingAddress ?: ""
            smsBody.append(message.messageBody)
        }
        messageModel.messageBody = smsBody.toString()
        return Result.Success(messageModel)
    }
}
