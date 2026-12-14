package com.sms.pipe.domain.repositoriesImpl

import android.util.Log
import com.sms.pipe.data.datasources.SecureDataStore
import com.sms.pipe.data.datasources.UserLocalDataSource
import com.sms.pipe.data.datasources.UserRemoteDataSource
import com.sms.pipe.data.models.UserModel
import com.sms.pipe.domain.repositories.UserRepository
import com.sms.pipe.utils.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class UserRepositoryImpl(
    private val userRemoteDataSource: UserRemoteDataSource,
    private val userLocalDataSource: UserLocalDataSource,
    private val secureDataStore: SecureDataStore
) : UserRepository {

    override suspend fun login(email: String, password: String): Result<UserModel> {
        val result = userRemoteDataSource.login(email, password)
        if (result is Result.Success) {
            val token = result.value.token
            if (token.isNullOrBlank()) {
                Log.e("UserRepository", "Login response has no access token")
                return Result.Failure(ErrorCodes.EMPTY_API_RESPONSE, "Invalid login response")
            }
            secureDataStore.store(KEY_TOKEN, token, result.value.email)
            saveUserOnLocal(result.value)
        }
        return result
    }

    override suspend fun signUp(email: String, username: String, password: String) =
        userRemoteDataSource.signUp(email, username, password)

    override suspend fun resumeRegistrationVerification(email: String, password: String) =
        userRemoteDataSource.resumeRegistrationVerification(email, password)


    override suspend fun getLoggedUser(): Flow<UserModel?> {
        return userLocalDataSource.getLoggedUser().map { it?.withStoredToken() }
    }

    override suspend fun getUser(): UserModel? {
        return userLocalDataSource.getUser()?.withStoredToken()
    }

    override fun getUserSession(): UserModel? {
        return userLocalDataSource.userSession()?.withStoredToken()
    }

    override suspend fun logout() = userLocalDataSource.logout()


    override suspend fun refreshData(token: String) {
        userRemoteDataSource.refreshData(token).doIfSuccess {
            saveUserOnLocal(it)
        }
    }

    override suspend fun deleteAccount(token: String): Result<Unit> {
       return userRemoteDataSource.deleteAccount(token).doIfSuccess {
            userLocalDataSource.deleteAccount(token)
        }
    }

    private suspend fun saveUserOnLocal(user: UserModel) {
        userLocalDataSource.save(user.withStoredToken())
    }

    private fun UserModel.withStoredToken(): UserModel =
        copy(token = secureDataStore.getString(KEY_TOKEN, email).ifEmpty { null })

}