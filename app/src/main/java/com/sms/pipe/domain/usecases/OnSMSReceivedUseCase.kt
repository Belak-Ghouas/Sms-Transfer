package com.sms.pipe.domain.usecases

import android.util.Log
import com.sms.pipe.data.models.MessageModel
import com.sms.pipe.data.models.UserModel
import com.sms.pipe.domain.models.Packet
import com.sms.pipe.domain.models.PacketSlack
import com.sms.pipe.domain.models.PacketSms
import com.sms.pipe.domain.models.PacketEmail
import com.sms.pipe.domain.repositories.AppletRepository
import com.sms.pipe.domain.repositories.MessagingRepository
import com.sms.pipe.domain.repositories.UserRepository
import com.sms.pipe.utils.ErrorCodes.MESSAGING_TEMPORARY_FAILURE
import com.sms.pipe.utils.Result
import com.sms.pipe.view.model.AppletType
import com.sms.pipe.view.model.AppletUi
import kotlinx.coroutines.withTimeoutOrNull

class OnSMSReceivedUseCase(
    private val messagingRepository: MessagingRepository,
    private val appletRepository: AppletRepository,
    private val userRepository: UserRepository
) {

    /**
     * Forwards the SMS to every enabled applet it matches.
     *
     * Slack sends get at most [slackBudgetMillis] in total. Returns the Slack packets that still
     * have to be sent later, together with email packets for background delivery.
     */
    suspend operator fun invoke(
        smsReceived: MessageModel,
        slackBudgetMillis: Long = DEFAULT_SLACK_BUDGET_MILLIS
    ): List<Packet> {
        Log.d("OnSMSReceivedUseCase", " check enabled applets")
        val user = userRepository.getUser() ?: return emptyList()

        val packets = appletRepository.getEnabledApplets(user.email).mapNotNull { applet ->
            applet.match(smsReceived)?.let {
                createPacket(it, smsReceived, user)
            }
        }

        packets.filterNot { it is PacketSlack || it is PacketEmail }
            .forEach { messagingRepository.sendMessage(it) }

        val pending = packets.filterIsInstance<PacketSlack>().toMutableList()
        val toRetry = mutableListOf<PacketSlack>()
        withTimeoutOrNull(slackBudgetMillis) {
            for (packet in pending.toList()) {
                val result = messagingRepository.sendMessage(packet)
                pending.remove(packet)
                if (result is Result.Failure && result.errorCode == MESSAGING_TEMPORARY_FAILURE) {
                    toRetry.add(packet)
                }
            }
        }
        return toRetry + pending + packets.filterIsInstance<PacketEmail>()
    }

    private fun createPacket(
        appletUi: AppletUi,
        messageModel: MessageModel,
        userModel: UserModel
    ): Packet? {
        return when (appletUi.type) {
            AppletType.DEVICE -> {
                PacketSms(
                    "Sms Transfer : "+messageModel.messageBody,
                    appletUi.channelName,
                    from = messageModel.sender
                )
            }
            AppletType.SLACK -> {
                userModel.slack_access_token?.let {
                    PacketSlack("Sms Transfer : "+messageModel.messageBody, appletUi.channelName, it)
                }
            }
            AppletType.MAIL -> {
                PacketEmail("Sms Transfer : " + messageModel.messageBody, userModel.email)
            }
            else -> {
                null
            }
        }
    }

    companion object {
        const val DEFAULT_SLACK_BUDGET_MILLIS = 8_000L
    }
}
