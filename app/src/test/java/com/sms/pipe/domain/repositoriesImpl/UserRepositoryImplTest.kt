package com.sms.pipe.domain.repositoriesImpl

import com.sms.pipe.data.datasources.SecureDataStore
import com.sms.pipe.data.datasources.UserLocalDataSource
import com.sms.pipe.data.datasources.UserRemoteDataSource
import com.sms.pipe.data.models.UserModel
import com.sms.pipe.utils.KEY_TOKEN
import com.sms.pipe.utils.Result
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class UserRepositoryImplTest {
    private val secure = FakeSecureDataStore()
    private val local = FakeUserLocalDataSource()
    private val remote = FakeUserRemoteDataSource()
    private val repository = UserRepositoryImpl(remote, local, secure)

    @Test
    fun allUserReadsHydrateTokenForTheReturnedAccount() = runBlocking {
        secure.store(KEY_TOKEN, "stored-token", "user@example.com")
        secure.store(KEY_TOKEN, "other-token", "other@example.com")
        local.save(user(token = "stale-token"))

        assertEquals("stored-token", repository.getUser()?.token)
        assertEquals("stored-token", repository.getLoggedUser().first()?.token)
        assertEquals("stored-token", repository.getUserSession()?.token)
    }

    @Test
    fun loginStoresTokenBeforePublishingUserAndAwaitsSave() = runBlocking {
        local.onSave = {
            assertEquals("login-token", secure.getString(KEY_TOKEN, it.email))
        }

        assertTrue(repository.login("user@example.com", "password") is Result.Success)

        assertEquals("login-token", local.user?.token)
        assertEquals("login-token", repository.getUser()?.token)
    }

    @Test
    fun refreshPreservesCurrentCredentialsInsteadOfResavingStaleResponseToken() = runBlocking {
        secure.store(KEY_TOKEN, "current-token", "user@example.com")
        remote.refreshedUser = user(token = "old-request-token")

        repository.refreshData("old-request-token")

        assertEquals("current-token", secure.getString(KEY_TOKEN, "user@example.com"))
        assertEquals("current-token", repository.getUser()?.token)
        remote.refreshedUser = user()
        repository.refreshData("current-token")
        assertEquals("current-token", repository.getLoggedUser().first()?.token)
    }

    @Test
    fun missingCredentialsAreNotReplacedByCachedModelToken() = runBlocking {
        local.save(user(token = "stale-token"))

        assertNull(repository.getUser()?.token)
        assertNull(repository.getLoggedUser().first()?.token)
        assertNull(repository.getUserSession()?.token)
    }

    @Test
    fun absentUsersRemainAbsent() = runBlocking {
        assertNull(repository.getUser())
        assertNull(repository.getLoggedUser().first())
        assertNull(repository.getUserSession())
    }

    @Test
    fun loginWithoutTokenDoesNotPublishUser() = runBlocking {
        remote.loginUser = user()

        assertTrue(repository.login("user@example.com", "password") is Result.Failure)
        assertNull(local.user)
    }

    private class FakeSecureDataStore : SecureDataStore {
        private val values = mutableMapOf<Pair<String, String>, String>()
        override fun store(key: String, value: String, email: String) {
            values[key to email] = value
        }
        override fun getString(key: String, email: String) = values[key to email].orEmpty()
        override fun store(key: String, value: String) = error("Account must be explicit")
        override fun getString(key: String): String = error("Account must be explicit")
        override fun store(key: String, value: Boolean) = error("Not used")
        override fun getBoolean(key: String): Boolean = error("Not used")
    }

    private class FakeUserLocalDataSource : UserLocalDataSource {
        var user: UserModel? = null
        var onSave: (UserModel) -> Unit = {}
        private val users = MutableStateFlow<UserModel?>(null)
        override suspend fun save(user: UserModel) {
            onSave(user)
            this.user = user
            users.value = user
        }
        override suspend fun getUser() = user
        override fun userSession() = user
        override suspend fun getLoggedUser(): Flow<UserModel?> = users
        override suspend fun logout(): Boolean {
            user = null
            users.value = null
            return true
        }
        override suspend fun deleteAccount(token: String) {
            logout()
        }
    }

    private class FakeUserRemoteDataSource : UserRemoteDataSource {
        var loginUser = user(token = "login-token")
        var refreshedUser = user()
        override suspend fun login(email: String, password: String) = Result.Success(loginUser)
        override suspend fun refreshData(token: String) = Result.Success(refreshedUser)
        override suspend fun signUp(email: String, username: String, password: String) =
            Result.Success("verification-token")
        override suspend fun resumeRegistrationVerification(email: String, password: String) =
            Result.Success("verification-token")
        override suspend fun deleteAccount(token: String) = Result.Success(Unit)
    }

    companion object {
        private fun user(token: String? = null) = UserModel(
            email = "user@example.com",
            username = "user",
            slack_access_token = null,
            slack_token_type = null,
            bot_user_id = null,
            slack_app_id = null,
            slack_team = null,
            token = token
        )
    }
}
