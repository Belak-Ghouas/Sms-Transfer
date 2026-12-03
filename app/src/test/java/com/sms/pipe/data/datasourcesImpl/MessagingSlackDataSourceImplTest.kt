package com.sms.pipe.data.datasourcesImpl

import com.slack.api.methods.MethodsClient
import com.slack.api.methods.request.conversations.ConversationsListRequest
import com.slack.api.methods.response.conversations.ConversationsListResponse
import com.slack.api.model.Conversation
import com.slack.api.model.ConversationType
import com.slack.api.model.ResponseMetadata
import com.sms.pipe.data.models.ChannelModel
import com.sms.pipe.utils.ErrorCodes.MESSAGING_API_CALL_FAILED
import com.sms.pipe.utils.Result
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagingSlackDataSourceImplTest {
    @Test
    fun listsActiveChannelsAcrossPagesEvenWhenFirstPageIsEmpty() = runBlocking {
        val requests = mutableListOf<ConversationsListRequest>()
        val source = source { request ->
            requests.add(request)
            when (request.cursor) {
                null -> response(emptyList(), "next")
                "next" -> response(listOf("general"), "")
                else -> error("Unexpected cursor: ${request.cursor}")
            }
        }

        assertEquals(Result.Success(listOf(ChannelModel("general"))), source.getConversationList())
        assertEquals(listOf(null, "next"), requests.map { it.cursor })
        assertTrue(requests.all { it.isExcludeArchived })
        assertTrue(requests.all {
            it.types == listOf(ConversationType.PUBLIC_CHANNEL, ConversationType.PRIVATE_CHANNEL)
        })
    }

    @Test
    fun laterPageFailureDoesNotReturnPartialChannels() = runBlocking {
        val source = source { request ->
            if (request.cursor == null) response(listOf("general"), "next")
            else ConversationsListResponse().apply {
                isOk = false
                error = "missing_scope"
            }
        }

        assertEquals(
            Result.Failure<List<ChannelModel>>(MESSAGING_API_CALL_FAILED, "missing_scope"),
            source.getConversationList()
        )
    }

    @Test
    fun repeatedCursorStopsPaginationWithAnError() = runBlocking {
        val source = source { response(emptyList(), "next") }

        assertEquals(
            Result.Failure<List<ChannelModel>>(MESSAGING_API_CALL_FAILED, "Repeated Slack pagination cursor"),
            source.getConversationList()
        )
    }

    private fun source(
        list: (ConversationsListRequest) -> ConversationsListResponse
    ): MessagingSlackDataSourceImpl {
        val client = Proxy.newProxyInstance(
            MethodsClient::class.java.classLoader,
            arrayOf(MethodsClient::class.java)
        ) { _, method, args ->
            if (method.name == "conversationsList" && args?.firstOrNull() is ConversationsListRequest) {
                list(args[0] as ConversationsListRequest)
            } else {
                error("Unexpected Slack call: ${method.name}")
            }
        } as MethodsClient
        return MessagingSlackDataSourceImpl(client)
    }

    private fun response(names: List<String>, cursor: String): ConversationsListResponse =
        ConversationsListResponse().apply {
            isOk = true
            channels = names.map { name -> Conversation().apply { this.name = name } }
            responseMetadata = ResponseMetadata().apply { nextCursor = cursor }
        }
}
