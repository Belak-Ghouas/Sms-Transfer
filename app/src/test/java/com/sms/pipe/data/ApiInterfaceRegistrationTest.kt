package com.sms.pipe.data

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.ConcurrentLinkedQueue

class ApiInterfaceRegistrationTest {
    @Test
    fun registrationTokenIsUsedOnlyForRegistrationVerification() = runBlocking {
        val requests = ConcurrentLinkedQueue<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            val body = Buffer()
            request.body?.writeTo(body)
            requests.add(Request(
                path,
                request.header("Authorization"),
                request.header("X-Registration-Client"),
                body.readUtf8()
            ))
            val json = when (path) {
                "/api/auth/register", "/api/auth/mobile/verify/start" ->
                    """{"verificationRequired":true,"verificationToken":"verification-only-token"}"""
                "/api/auth/mobile/verify/send" -> """{"verified":false}"""
                "/api/auth/mobile/verify/confirm" -> """{"verified":true}"""
                else -> """{"error":"unexpected endpoint"}"""
            }
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(if (path == "/api/auth/register") 201 else 200)
                .message("OK")
                .body(json.toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        try {
            val api = Retrofit.Builder()
                .baseUrl("https://example.com/")
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(ApiInterface::class.java)

            val registration = requireNotNull(
                api.signUp("owner@example.com", "password", "owner").body()
            )
            assertTrue(registration.verificationRequired)
            assertEquals("verification-only-token", registration.verificationToken)
            val authorization = "Bearer ${registration.verificationToken}"
            assertEquals(false, api.sendRegistrationVerification(authorization).body()?.verified)
            assertEquals(true, api.confirmRegistrationVerification(
                authorization, EmailVerificationCode("123456")
            ).body()?.verified)
            assertEquals("verification-only-token", api.resumeRegistrationVerification(
                "owner@example.com", "password"
            ).body()?.verificationToken)

            val received = requests.toList()
            assertEquals("android", received[0].registrationClient)
            assertEquals(null, received[0].authorization)
            assertEquals("/api/auth/mobile/verify/send", received[1].path)
            assertEquals(authorization, received[1].authorization)
            assertEquals("/api/auth/mobile/verify/confirm", received[2].path)
            assertEquals(authorization, received[2].authorization)
            assertEquals("""{"code":"123456"}""", received[2].body)
            assertEquals(null, received[3].authorization)
            assertTrue(received[3].body.contains("email=owner%40example.com"))
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    private data class Request(
        val path: String,
        val authorization: String?,
        val registrationClient: String?,
        val body: String
    )
}
