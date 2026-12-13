package com.sms.pipe.data

import com.sms.pipe.data.models.RefreshTokenResponse
import com.sms.pipe.data.models.RegistrationResponse
import com.sms.pipe.data.models.UserLoginResponse
import retrofit2.Response
import retrofit2.http.*

interface ApiInterface {

    @FormUrlEncoded
    @POST("/api/auth/mobile/verify/start")
    suspend fun resumeRegistrationVerification(
        @Field("email") email: String,
        @Field("password") password: String
    ): Response<RegistrationResponse>

    @POST("/api/auth/mobile/verify/send")
    suspend fun sendRegistrationVerification(
        @Header("Authorization") verificationToken: String
    ): Response<EmailVerification>

    @POST("/api/auth/mobile/verify/confirm")
    suspend fun confirmRegistrationVerification(
        @Header("Authorization") verificationToken: String,
        @Body code: EmailVerificationCode
    ): Response<EmailVerification>

    @GET("/mobile/email/verification")
    suspend fun emailVerification(@Header("Authorization") authHeader: String): Response<EmailVerification>

    @POST("/mobile/email/verification/send")
    suspend fun sendEmailVerification(@Header("Authorization") authHeader: String): Response<EmailVerification>

    @POST("/mobile/email/verification/confirm")
    suspend fun confirmEmailVerification(
        @Header("Authorization") authHeader: String,
        @Body code: EmailVerificationCode
    ): Response<EmailVerification>

    @POST("/mobile/email/forward")
    suspend fun forwardEmail(
        @Header("Authorization") authHeader: String,
        @Body message: EmailForwardRequest
    ): Response<Unit>

    @FormUrlEncoded
    @POST("/mobile/login")
    suspend fun login(
        @Field("email") email: String,
        @Field("password") password: String
    ): Response<UserLoginResponse>

    @GET("/mobile/user")
    suspend fun refreshData(@Header("Authorization") authHeader: String): Response<UserLoginResponse>


    @FormUrlEncoded
    @Headers("X-Registration-Client: android")
    @POST("/api/auth/register")
    suspend fun signUp(
        @Field("email") email: String,
        @Field("password") password: String,
        @Field("username") username: String
    ): Response<RegistrationResponse>

    @FormUrlEncoded
    @POST("/api/auth/refresh")
    suspend fun refreshToken(@Field("refresh_token") refresh: String): Response<RefreshTokenResponse>

    @GET("/mobile/delete")
    suspend fun deleteAccount(@Header("Authorization") authHeader: String): Response<Unit>
}

data class EmailVerification(val verified: Boolean)
data class EmailVerificationCode(val code: String)
data class EmailForwardRequest(
    val content: String, val requestId: String, val createdAt: Long, val ownerEmail: String
)