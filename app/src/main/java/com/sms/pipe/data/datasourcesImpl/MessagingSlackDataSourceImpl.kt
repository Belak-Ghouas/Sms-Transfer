package com.sms.pipe.data.datasourcesImpl

import android.util.Log
import com.slack.api.Slack
import com.slack.api.methods.MethodsClient
import com.slack.api.methods.SlackApiException
import com.slack.api.methods.request.chat.ChatPostMessageRequest
import com.slack.api.methods.request.conversations.ConversationsListRequest
import com.slack.api.methods.response.chat.ChatPostMessageResponse
import com.slack.api.model.ConversationType
import com.sms.pipe.data.datasources.MessagingSlackDataSource
import com.sms.pipe.data.models.ChannelModel
import com.sms.pipe.domain.models.PacketSlack
import com.sms.pipe.utils.ErrorCodes.MESSAGING_API_CALL_FAILED
import com.sms.pipe.utils.ErrorCodes.MESSAGING_TEMPORARY_FAILURE
import com.sms.pipe.utils.MessagingIsNotInitializedException
import com.sms.pipe.utils.Result
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.IOException

private const val SLACK_ERROR_RATE_LIMITED = "ratelimited"
private const val HTTP_TOO_MANY_REQUESTS = 429
private const val HTTP_SERVER_ERROR = 500


class MessagingSlackDataSourceImpl internal constructor(
    private var slack: MethodsClient?
) : MessagingSlackDataSource {
    constructor() : this(null)

    override fun initialize(token: String):Boolean {
       slack = Slack.getInstance().methods(token)
        return true
    }


    override suspend fun sendMessage(packetSlack: PacketSlack): Result<Unit> {
        val client = Slack.getInstance().methods(packetSlack.token)
        val request = ChatPostMessageRequest.builder()
            .channel(packetSlack.to)
            .text(packetSlack.content)
            .build()
        return try {
            // Interruptible so that a caller's timeout can actually stop a hanging network call.
            val response: ChatPostMessageResponse =
                runInterruptible(Dispatchers.IO) { client.chatPostMessage(request) }
            when {
                response.isOk -> Result.Success(Unit)
                response.error == SLACK_ERROR_RATE_LIMITED ->
                    Result.Failure(MESSAGING_TEMPORARY_FAILURE, response.error)
                else -> {
                    Log.e("MessagingDataSource", "Slack refused the message: ${response.error}")
                    Result.Failure(MESSAGING_API_CALL_FAILED, response.error)
                }
            }
        } catch (exception: IOException) {
            Log.e("MessagingDataSource", exception.toString())
            Result.Failure(MESSAGING_TEMPORARY_FAILURE, exception.message)
        } catch (exception: SlackApiException) {
            Log.e("MessagingDataSource", exception.toString())
            val status = exception.response?.code
            val temporary = status == HTTP_TOO_MANY_REQUESTS || (status != null && status >= HTTP_SERVER_ERROR)
            Result.Failure(
                if (temporary) MESSAGING_TEMPORARY_FAILURE else MESSAGING_API_CALL_FAILED,
                exception.message
            )
        }
    }

    override suspend fun getConversationList():Result<List<ChannelModel>>{
        val types: MutableList<ConversationType> = ArrayList()
        types.add(ConversationType.PUBLIC_CHANNEL)
        types.add(ConversationType.PRIVATE_CHANNEL)
        slack?.let { methodsClient ->
            try {
                val channels = mutableListOf<ChannelModel>()
                val seenCursors = mutableSetOf<String>()
                var cursor: String? = null
                do {
                    val request = ConversationsListRequest.builder()
                        .types(types)
                        .excludeArchived(true)
                        .cursor(cursor)
                        .build()
                    val response = methodsClient.conversationsList(request)
                    if (!response.isOk) {
                        Log.e("API call failed: ", response.error.toString())
                        return Result.Failure(MESSAGING_API_CALL_FAILED, response.error)
                    }

                    channels.addAll(response.channels.map { ChannelModel(it.name) })
                    cursor = response.responseMetadata?.nextCursor?.takeIf { it.isNotBlank() }
                    if (cursor != null && !seenCursors.add(cursor)) {
                        Log.e("Slack", "Channel listing returned a repeated cursor")
                        return Result.Failure(MESSAGING_API_CALL_FAILED, "Repeated Slack pagination cursor")
                    }
                } while (cursor != null)
                return Result.Success(channels)
            } catch (e: IOException) {
                Log.e("API call failed: " , e.toString())
            } catch (e: SlackApiException) {
                Log.e("API call failed: " , e.toString())
            }

        } ?: kotlin.run {
            throw MessagingIsNotInitializedException()
        }
        return Result.Failure(MESSAGING_API_CALL_FAILED,"failed to get conversation list")
    }
}