package com.sms.pipe.data.datasourcesImpl

import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.sms.pipe.data.ApiInterface
import com.sms.pipe.data.datasources.UserRemoteDataSource
import com.sms.pipe.data.models.ErrorApi
import com.sms.pipe.data.models.RegistrationResponse
import com.sms.pipe.data.models.UserModel
import com.sms.pipe.utils.ErrorCodes.EMPTY_API_RESPONSE
import com.sms.pipe.utils.ErrorCodes.INTERNAL_ERROR
import com.sms.pipe.utils.ErrorCodes.NO_NETWORK
import com.sms.pipe.utils.PhoneUtils
import com.sms.pipe.utils.Result
import org.json.JSONObject
import org.json.JSONException
import retrofit2.Response
import java.io.IOException


class UserRemoteDataSourceImpl(
    private val userApi: ApiInterface,
    private val phoneUtils: PhoneUtils
) :
    UserRemoteDataSource {

    override suspend fun login(email: String, password: String): Result<UserModel> {
        try {
            return if (phoneUtils.isNetworkOnline()) {
                val loginResponse = userApi.login(email, password)
                if (loginResponse.isSuccessful) {
                    loginResponse.body()?.user?.let {
                        it.token = loginResponse.body()?.token
                        it.logged = true
                        Result.Success(it)
                    } ?: kotlin.run {
                        Result.Failure(EMPTY_API_RESPONSE, "empty response")
                    }
                } else {

                    val errorBody: String? = loginResponse.errorBody()?.string()
                    val jsonObject = errorBody?.let { JSONObject(it) }
                    val errorApi =
                        Gson().fromJson(jsonObject?.get("error").toString(), ErrorApi::class.java)
                    Result.Failure(errorApi.errorCode, errorApi.message)
                }
            } else {

                Result.Failure(errorCode = NO_NETWORK, "no network")
            }
        } catch (exception: Exception) {
            Log.e("UserRemoteDataSource", " exception : $exception")
            return Result.Failure(errorCode = INTERNAL_ERROR, "no network")
        }

    }

    override suspend fun signUp(email: String, username: String, password: String): Result<String> =
        registrationRequest { userApi.signUp(email, password, username) }

    override suspend fun resumeRegistrationVerification(
        email: String, password: String
    ): Result<String> = registrationRequest {
        userApi.resumeRegistrationVerification(email, password)
    }

    private suspend fun registrationRequest(
        request: suspend () -> Response<RegistrationResponse>
    ): Result<String> {
        try {
            return if (phoneUtils.isNetworkOnline()) {
                val loginResponse = request()
                if (loginResponse.isSuccessful) {
                    val registration = loginResponse.body()
                    val token = registration?.verificationToken
                    if (registration?.verificationRequired == true && !token.isNullOrBlank()) {
                        Result.Success(token)
                    } else {
                        Log.e("UserRemoteDataSource", "Registration response has no verification token")
                        Result.Failure(EMPTY_API_RESPONSE, "Invalid registration response")
                    }
                } else {

                    val errorBody = loginResponse.errorBody()?.string()
                    val errorJson = errorBody?.let { JSONObject(it).optJSONObject("error") }
                    if (errorJson == null) {
                        Log.e("UserRemoteDataSource", "Invalid registration error response")
                        Result.Failure(INTERNAL_ERROR, "Could not complete registration")
                    } else {
                        val errorApi = Gson().fromJson(errorJson.toString(), ErrorApi::class.java)
                        Result.Failure(errorApi.errorCode, errorApi.message)
                    }
                }
            } else {

                Result.Failure(errorCode = NO_NETWORK, "no network")
            }
        } catch (exception: IOException) {
            Log.e("UserRemoteDataSource", "Registration failed", exception)
            return Result.Failure(NO_NETWORK, "Could not connect to registration service")
        } catch (exception: JSONException) {
            Log.e("UserRemoteDataSource", "Invalid registration response", exception)
            return Result.Failure(INTERNAL_ERROR, "Invalid registration response")
        } catch (exception: JsonParseException) {
            Log.e("UserRemoteDataSource", "Invalid registration response", exception)
            return Result.Failure(INTERNAL_ERROR, "Invalid registration response")
        }
    }


    override suspend fun refreshData(token: String): Result<UserModel> {
        try {
            return if (phoneUtils.isNetworkOnline()) {
                val loginResponse = userApi.refreshData("Bearer $token")
                if (loginResponse.isSuccessful) {
                    loginResponse.body()?.user?.let {
                        it.token = loginResponse.body()?.token
                        it.logged = true
                        Result.Success(it)
                    } ?: kotlin.run {
                        Result.Failure(EMPTY_API_RESPONSE, "empty response")
                    }
                } else {
                    Result.Failure(loginResponse.code(), loginResponse.errorBody().toString())
                }
            } else {

                Result.Failure(errorCode = NO_NETWORK, "no network")
            }
        } catch (_: Exception) {
            return Result.Failure(errorCode = NO_NETWORK, "no network")
        }
    }

    override suspend fun deleteAccount(token: String): Result<Unit> {
        return try {
            if (phoneUtils.isNetworkOnline()) {
                val loginResponse = userApi.deleteAccount("Bearer $token")
                if (loginResponse.isSuccessful) {
                    Result.Success(Unit)
                } else {
                    val responseBodyString = loginResponse.errorBody()?.string()
                    Result.Failure(loginResponse.code(), responseBodyString)
                }
            } else {
                Result.Failure(errorCode = NO_NETWORK, "no network")
            }
        } catch (_: Exception) {
            Result.Failure(errorCode = INTERNAL_ERROR, "Something goes wrong")
        }
    }
}