package com.samuschat.data.repository

import com.google.gson.Gson
import com.samuschat.data.api.ApiService
import com.samuschat.data.model.*
import com.samuschat.util.TokenManager
import com.samuschat.util.Constants
import retrofit2.Response
import kotlinx.coroutines.flow.first

class ApiFailure(val status: Int, message: String, val retryAfterMs: Long = 0) : Exception(message)
fun <T> Response<ApiResponse<T>>.checked(): ApiResponse<T> {
    val envelope = body()
    if (isSuccessful && envelope?.success == true) return envelope
    val detail = runCatching { Gson().fromJson(errorBody()?.string(), ApiResponse::class.java) }.getOrNull()
    val retryMs = ((headers()["Retry-After"] ?: headers()["X-Rate-Limit-Retry-After"])?.toLongOrNull() ?: 0L).coerceIn(0, 3600) * 1000
    throw ApiFailure(code(), detail?.error ?: detail?.message ?: envelope?.error ?: "Falha na solicitação (${code()})", retryMs)
}
fun <T> Response<ApiResponse<T>>.data(): T = checked().data ?: error("Resposta sem dados")
class AuthRepository(private val api: ApiService, private val tokens: TokenManager) {
    suspend fun rememberSession() {
        val current = tokens.session.first() ?: return
        if (!current.refreshToken.isNullOrBlank()) return
        val result = api.rememberSession("Bearer ${current.token}").data()
        tokens.renewSession(current, result.token, result.refreshToken)
    }
    suspend fun requestRecovery(email: String) = api.requestRecovery(RecoveryEmail(email.trim())).data()
    suspend fun verifyRecovery(email: String, code: String) = api.verifyRecovery(RecoveryCode(email.trim(), code)).data().resetToken
    suspend fun resetPassword(email: String, token: String, password: String) = api.resetPassword(RecoveryReset(email.trim(), token, password)).data()
    suspend fun googleLogin(idToken: String, password: String?) {
        val result = api.googleLogin(GoogleLogin(idToken, password)).data()
        val token = result.token
        val profile = api.profile("Bearer $token").data()
        tokens.saveSession(token, profile.email, result.refreshToken, profile.publicId)
    }
    suspend fun login(email: String, password: String) {
        val result = api.login(LoginRequest(email.trim(), password)).data()
        val token = result.token
        val profile = api.profile("Bearer $token").data()
        tokens.saveSession(token, profile.email, result.refreshToken, profile.publicId)
    }
    suspend fun register(username: String, email: String, password: String) {
        val result = api.register(RegisterRequest(username.trim(), email.trim(), password)).data()
        val token = result.token
        val profile = api.profile("Bearer $token").data()
        tokens.saveSession(token, profile.email, result.refreshToken, profile.publicId)
    }
}
class ServerRepository(private val api: ApiService, private val tokens: TokenManager) {
    suspend fun list() = api.servers(tokens.authorization()).data()
    suspend fun create(name: String, work: Boolean = false) = (if (work) api.createTestTeam(tokens.authorization(), ServerRequest(name.trim(), null)) else api.createServer(tokens.authorization(), ServerRequest(name.trim(), null))).data()
    suspend fun join(code: String) = api.join(tokens.authorization(), ServerJoinRequest(code)).checked()
    suspend fun createChannel(id: Long, name: String, type: String) = api.createChannel(tokens.authorization(), id, ChannelRequest(name.trim(), type)).data()
}
class MessageRepository(private val api: ApiService, private val tokens: TokenManager) {
    suspend fun upload(id: Long, file: okhttp3.MultipartBody.Part, content: okhttp3.RequestBody?) =
        api.uploadAttachment(tokens.authorization(), id, file, content).data()
    suspend fun history(id: Long, page: Int) = api.messages(tokens.authorization(), id, page, Constants.PAGE_SIZE).data()
    suspend fun send(id: Long, content: String) = api.send(tokens.authorization(), id, MessageRequest(content)).data()
}
