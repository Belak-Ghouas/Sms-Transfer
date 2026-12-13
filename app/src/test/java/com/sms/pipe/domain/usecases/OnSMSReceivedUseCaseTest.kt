package com.sms.pipe.domain.usecases

import android.os.Parcel
import com.sms.pipe.data.models.ChannelModel
import com.sms.pipe.data.models.MessageModel
import com.sms.pipe.data.models.UserModel
import com.sms.pipe.domain.models.Packet
import com.sms.pipe.domain.models.PacketSlack
import com.sms.pipe.domain.models.PacketSms
import com.sms.pipe.domain.repositories.AppletRepository
import com.sms.pipe.domain.repositories.MessagingRepository
import com.sms.pipe.domain.repositories.UserRepository
import com.sms.pipe.utils.ErrorCodes.MESSAGING_API_CALL_FAILED
import com.sms.pipe.utils.ErrorCodes.MESSAGING_TEMPORARY_FAILURE
import com.sms.pipe.utils.Result
import com.sms.pipe.view.model.AppletFilter
import com.sms.pipe.view.model.AppletType
import com.sms.pipe.view.model.AppletUi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnSMSReceivedUseCaseTest {

    private val sms = MessageModel(messageBody = "hello", sender = "+33600000000")

    @Test
    fun slackMessageThatFailsTemporarilyIsReturnedForRetry() = runTest {
        val messaging = FakeMessagingRepository(
            results = mapOf("general" to Result.Failure(MESSAGING_TEMPORARY_FAILURE, "no network"))
        )
        val useCase = useCase(messaging, slackApplet("general"))

        val toRetry = useCase(sms)

        assertEquals(listOf(PacketSlack("Sms Transfer : hello", "general", "xoxp-token")), toRetry)
    }

    @Test
    fun slackMessageThatIsSentOrRefusedForGoodIsNotRetried() = runTest {
        val messaging = FakeMessagingRepository(
            results = mapOf("refused" to Result.Failure(MESSAGING_API_CALL_FAILED, "channel_not_found"))
        )
        val useCase = useCase(messaging, slackApplet("general"), slackApplet("refused"))

        val toRetry = useCase(sms)

        assertEquals(emptyList<PacketSlack>(), toRetry)
        assertEquals(listOf("general", "refused"), messaging.completed.map { it.to })
    }

    @Test
    fun slackMessagesTheBudgetDoesNotReachAreReturnedForRetryAndDeviceSmsIsStillSent() = runTest {
        val messaging = FakeMessagingRepository(slackDelayMillis = 6_000)
        val useCase = useCase(
            messaging,
            slackApplet("first"),
            slackApplet("second"),
            slackApplet("third"),
            deviceApplet("+33611111111")
        )

        val toRetry = useCase(sms, slackBudgetMillis = 8_000)

        assertEquals(listOf("second", "third"), toRetry.map { it.to })
        assertEquals(listOf("+33611111111", "first"), messaging.completed.map { it.to })
    }

    private fun useCase(messaging: MessagingRepository, vararg applets: AppletUi) =
        OnSMSReceivedUseCase(messaging, FakeAppletRepository(applets.toList()), FakeUserRepository())

    private fun slackApplet(channel: String) = applet(channel, AppletType.SLACK)

    private fun deviceApplet(number: String) = applet(number, AppletType.DEVICE)

    private fun applet(channel: String, type: AppletType) = AppletUi(
        appletName = channel,
        channelName = channel,
        filters = listOf(MatchEverything),
        userId = "user@example.com",
        isEnabled = true,
        type = type
    )
}

private object MatchEverything : AppletFilter {
    override fun match(messageModel: MessageModel) = true
    override fun describeContents() = 0
    override fun writeToParcel(dest: Parcel, flags: Int) = Unit
}

private class FakeMessagingRepository(
    private val results: Map<String, Result<Unit>> = emptyMap(),
    private val slackDelayMillis: Long = 0
) : MessagingRepository {
    val completed = mutableListOf<Packet>()

    override fun initialize(token: String) = true

    override suspend fun getListChannels(): Result<List<ChannelModel>> = Result.Success(emptyList())

    override suspend fun sendMessage(packet: Packet): Result<Unit> {
        if (packet is PacketSlack) delay(slackDelayMillis)
        completed.add(packet)
        return results[packet.to] ?: Result.Success(Unit)
    }
}

private class FakeAppletRepository(private val applets: List<AppletUi>) : AppletRepository {
    override suspend fun storeApplet(applet: AppletUi) = true
    override suspend fun getApplet(id: Long) = applets.first()
    override suspend fun getAllApplet(username: String): Flow<List<AppletUi>> = flowOf(applets)
    override suspend fun getEnabledApplets(username: String) = applets
    override suspend fun deleteApplet(id: Long) = true
}

private class FakeUserRepository : UserRepository {
    private val user = UserModel(
        email = "user@example.com",
        username = "user",
        slack_access_token = "xoxp-token",
        slack_token_type = null,
        bot_user_id = null,
        slack_app_id = null,
        slack_team = null
    )

    override suspend fun login(email: String, password: String): Result<UserModel> = Result.Success(user)
    override suspend fun signUp(email: String, username: String, password: String): Result<String> = Result.Success("verification-token")
    override suspend fun resumeRegistrationVerification(email: String, password: String): Result<String> =
        Result.Success("verification-token")
    override suspend fun getLoggedUser(): Flow<UserModel?> = flowOf(user)
    override suspend fun getUser(): UserModel? = user
    override suspend fun logout() = true
    override suspend fun refreshData(token: String) = Unit
    override fun getUserSession(): UserModel? = user
    override suspend fun deleteAccount(token: String): Result<Unit> = Result.Success(Unit)
}
