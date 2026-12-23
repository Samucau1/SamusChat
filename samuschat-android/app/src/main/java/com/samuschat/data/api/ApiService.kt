package com.samuschat.data.api

import com.samuschat.data.model.*
import retrofit2.Response
import retrofit2.http.*

interface ApiService {
    @GET("api/servers/{id}/management") suspend fun serverManagement(@Header("Authorization") token: String, @Path("id") id: Long): Response<ApiResponse<ServerManagementData>>
    @PUT("api/servers/{id}/management") suspend fun saveServerSettings(@Header("Authorization") token: String, @Path("id") id: Long, @Body data: ManagementSettings): Response<ApiResponse<Unit>>
    @PUT("api/servers/{id}/management/channels/{channel}") suspend fun saveChannelSettings(@Header("Authorization") token: String, @Path("id") id: Long, @Path("channel") channel: Long, @Body data: ChannelSettings): Response<ApiResponse<Channel>>
    @POST("api/servers/{id}/management/roles") suspend fun createCustomRole(@Header("Authorization") token: String, @Path("id") id: Long, @Body data: CustomRoleSettings): Response<ApiResponse<CustomRole>>
    @PUT("api/servers/{id}/management/roles/{role}") suspend fun saveCustomRole(@Header("Authorization") token: String, @Path("id") id: Long, @Path("role") role: String, @Body data: CustomRoleSettings): Response<ApiResponse<CustomRole>>
    @DELETE("api/servers/{id}/management/roles/{role}") suspend fun deleteCustomRole(@Header("Authorization") token: String, @Path("id") id: Long, @Path("role") role: String): Response<ApiResponse<Unit>>
    @PUT("api/servers/{id}/management/assignment") suspend fun assignCustomRole(@Header("Authorization") token: String, @Path("id") id: Long, @Body data: RoleAssignment): Response<ApiResponse<Unit>>
    @POST("api/servers/{id}/management/moderation") suspend fun moderateMember(@Header("Authorization") token: String, @Path("id") id: Long, @Body data: ModerationRequest): Response<ApiResponse<Unit>>
    @GET("api/servers/{id}/invites") suspend fun serverInvites(@Header("Authorization") token: String, @Path("id") id: Long): Response<ApiResponse<List<ServerInvite>>>
    @POST("api/servers/{id}/invites") suspend fun createServerInvite(@Header("Authorization") token: String, @Path("id") id: Long, @Body options: InviteOptions): Response<ApiResponse<ServerInvite>>
    @DELETE("api/servers/{id}/invites/{invite}") suspend fun revokeServerInvite(@Header("Authorization") token: String, @Path("id") id: Long, @Path("invite") invite: String): Response<ApiResponse<Unit>>
    @POST("api/server-invites/preview") suspend fun previewServerInvite(@Header("Authorization") token: String, @Body request: InviteToken): Response<ApiResponse<ServerInvite>>
    @POST("api/server-invites/join") suspend fun acceptServerInvite(@Header("Authorization") token: String, @Body request: InviteToken): Response<ApiResponse<ServerInvite>>
    @GET("api/servers/{id}/bots") suspend fun serverBots(@Header("Authorization") token: String, @Path("id") id: Long): Response<ApiResponse<List<ServerBot>>>
    @POST("api/servers/{id}/bots") suspend fun createServerBot(@Header("Authorization") token: String, @Path("id") id: Long, @Body options: BotOptions): Response<ApiResponse<ServerBot>>
    @POST("api/servers/{id}/bots/install") suspend fun installServerBot(@Header("Authorization") token: String, @Path("id") id: Long, @Body options: BotInstall): Response<ApiResponse<ServerBot>>
    @POST("api/servers/{id}/bots/{bot}/token") suspend fun rotateBotToken(@Header("Authorization") token: String, @Path("id") id: Long, @Path("bot") bot: String): Response<ApiResponse<ServerBot>>
    @DELETE("api/servers/{id}/bots/{bot}/token") suspend fun revokeBotToken(@Header("Authorization") token: String, @Path("id") id: Long, @Path("bot") bot: String): Response<ApiResponse<ServerBot>>
    @DELETE("api/servers/{id}/bots/{bot}") suspend fun removeServerBot(@Header("Authorization") token: String, @Path("id") id: Long, @Path("bot") bot: String): Response<ApiResponse<Unit>>
    @PUT("api/channels/{id}/messages/{messageId}") suspend fun editMessage(@Header("Authorization") token: String, @Path("id") id: Long, @Path("messageId") messageId: Long, @Body content: MessageRequest): Response<ApiResponse<Message>>
    @PUT("api/direct-messages/{id}") suspend fun editDirectMessage(@Header("Authorization") token: String, @Path("id") id: Long, @Query("contact") contact: String, @Body content: MessageRequest): Response<ApiResponse<DirectMessage>>
    @GET("api/friends/profiles/{id}") suspend fun publicProfile(@Header("Authorization") token: String, @Path("id") id: String): Response<ApiResponse<FriendProfile>>
    @GET("api/servers/{id}/voice-presence") suspend fun voicePresence(@Header("Authorization") token: String, @Path("id") id: Long): Response<ApiResponse<List<com.samuschat.ui.call.VoicePresence>>>
    @PUT("api/channels/{id}/call/media") suspend fun roomMedia(@Header("Authorization") token: String, @Path("id") id: Long, @Body state: com.samuschat.ui.call.VoiceMediaState): Response<ApiResponse<Boolean>>
    @GET("api/friends") suspend fun friends(@Header("Authorization") token: String): Response<ApiResponse<List<FriendProfile>>>
    @GET("api/friends/search") suspend fun searchFriends(@Header("Authorization") token: String, @Query("q") query: String): Response<ApiResponse<List<FriendProfile>>>
    @POST("api/friends/{id}/request") suspend fun requestFriend(@Header("Authorization") token: String, @Path("id") id: String): Response<ApiResponse<FriendProfile>>
    @POST("api/friends/{id}/accept") suspend fun acceptFriend(@Header("Authorization") token: String, @Path("id") id: String): Response<ApiResponse<FriendProfile>>
    @DELETE("api/friends/{id}") suspend fun removeFriend(@Header("Authorization") token: String, @Path("id") id: String): Response<ApiResponse<FriendProfile>>
    @GET("api/devices/web-push/status") suspend fun notificationStatus(@Header("Authorization") token: String): Response<ApiResponse<Map<String, Boolean>>>
    @POST("api/auth/session") suspend fun rememberSession(@Header("Authorization") token: String): Response<ApiResponse<TokenData>>
    @GET("api/direct-messages/unread") suspend fun directUnread(@Header("Authorization") token: String): Response<ApiResponse<List<DirectUnread>>>
    @POST("api/direct-messages/read") suspend fun readDirect(@Header("Authorization") token: String, @Query("contact") contact: String, @Query("throughId") throughId: Long): Response<ApiResponse<Int>>
    @POST("api/auth/logout") suspend fun logout(@Header("Authorization") token: String): Response<ApiResponse<Unit>>
    @PUT("api/users/me/appearance") suspend fun updateAppearance(@Header("Authorization") token: String, @Body request: ProfileAppearance): Response<ApiResponse<User>>
    @Multipart @POST("api/users/me/media/{slot}") suspend fun uploadProfileMedia(@Header("Authorization") token: String, @Path("slot") slot: String, @Part file: okhttp3.MultipartBody.Part): Response<ApiResponse<User>>
    @DELETE("api/users/me/media/{slot}") suspend fun deleteProfileMedia(@Header("Authorization") token: String, @Path("slot") slot: String): Response<ApiResponse<User>>
    @PUT("api/servers/{id}/appearance") suspend fun updateServerAppearance(@Header("Authorization") token: String, @Path("id") id: Long, @Body request: ServerAppearance): Response<ApiResponse<Server>>
    @Multipart @POST("api/servers/{id}/media/{slot}") suspend fun uploadServerMedia(@Header("Authorization") token: String, @Path("id") id: Long, @Path("slot") slot: String, @Part file: okhttp3.MultipartBody.Part): Response<ApiResponse<Server>>
    @DELETE("api/servers/{id}/media/{slot}") suspend fun deleteServerMedia(@Header("Authorization") token: String, @Path("id") id: Long, @Path("slot") slot: String): Response<ApiResponse<Server>>
    @Multipart
    @POST("api/channels/{id}/upload")
    suspend fun uploadAttachment(@Header("Authorization") token: String, @Path("id") id: Long,
        @Part file: okhttp3.MultipartBody.Part, @Part("content") content: okhttp3.RequestBody?): Response<ApiResponse<Message>>
    @GET("api/direct-messages") suspend fun directMessages(@Header("Authorization") token: String, @Query("contact") contact: String, @Query("page") page: Int, @Query("afterId") afterId: Long? = null): Response<ApiResponse<List<DirectMessage>>>
    @POST("api/direct-messages") suspend fun sendDirectMessage(@Header("Authorization") token: String, @Query("contact") contact: String, @Body request: MessageRequest): Response<ApiResponse<DirectMessage>>
    @POST("api/auth/password/request") suspend fun requestRecovery(@Body request: RecoveryEmail): Response<ApiResponse<String>>
    @POST("api/auth/password/verify") suspend fun verifyRecovery(@Body request: RecoveryCode): Response<ApiResponse<ResetAuthorization>>
    @POST("api/auth/password/reset") suspend fun resetPassword(@Body request: RecoveryReset): Response<ApiResponse<String>>
    @POST("api/auth/google") suspend fun googleLogin(@Body request: GoogleLogin): Response<ApiResponse<TokenData>>
    @POST("api/channels/{id}/call/join") suspend fun joinCallRoom(@Header("Authorization") token: String, @Path("id") id: Long): Response<ApiResponse<com.samuschat.ui.call.CallRoom>>
    @POST("api/channels/{id}/call/sessions/{session}/reconnect") suspend fun reconnectRoomPeer(@Header("Authorization") token: String, @Path("id") id: Long, @Path("session") session: String): Response<ApiResponse<Boolean>>
    @GET("api/channels/{id}/call") suspend fun callRoom(@Header("Authorization") token: String, @Path("id") id: Long): Response<ApiResponse<com.samuschat.ui.call.CallRoom>>
    @POST("api/channels/{id}/call/leave") suspend fun leaveCallRoom(@Header("Authorization") token: String, @Path("id") id: Long): Response<ApiResponse<String>>
    @POST("api/servers/{id}/channels") suspend fun createChannel(@Header("Authorization") token: String, @Path("id") id: Long, @Body request: ChannelRequest): Response<ApiResponse<Channel>>
    @GET("api/calls/contacts") suspend fun callContacts(@Header("Authorization") token: String): Response<ApiResponse<List<com.samuschat.ui.call.CallContact>>>
    @GET("api/calls/ice") suspend fun callIce(@Header("Authorization") token: String): Response<ApiResponse<List<com.samuschat.ui.call.IceServerConfig>>>
    @GET("api/calls") suspend fun currentCalls(@Header("Authorization") token: String): Response<ApiResponse<List<com.samuschat.ui.call.CallSession>>>
    @GET("api/calls/{id}") suspend fun call(@Header("Authorization") token: String, @Path("id") id: String): Response<ApiResponse<com.samuschat.ui.call.CallSession>>
    @POST("api/calls") suspend fun inviteCall(@Header("Authorization") token: String, @Body request: com.samuschat.ui.call.CallInvite): Response<ApiResponse<com.samuschat.ui.call.CallSession>>
    @POST("api/calls/{id}") suspend fun callAction(@Header("Authorization") token: String, @Path("id") id: String, @Body request: com.samuschat.ui.call.CallAction): Response<ApiResponse<com.samuschat.ui.call.CallSession>>
    @POST("api/auth/login") suspend fun login(@Body request: LoginRequest): Response<ApiResponse<TokenData>>
    @POST("api/auth/register") suspend fun register(@Body request: RegisterRequest): Response<ApiResponse<TokenData>>
    @GET("api/users/me") suspend fun profile(@Header("Authorization") token: String): Response<ApiResponse<User>>
    @PUT("api/users/me/username") suspend fun updateUsername(@Header("Authorization") token: String, @Query("newUsername") username: String): Response<ApiResponse<User>>
    @GET("api/servers") suspend fun servers(@Header("Authorization") token: String): Response<ApiResponse<List<Server>>>
    @GET("api/servers/{id}") suspend fun server(@Header("Authorization") token: String, @Path("id") id: Long): Response<ApiResponse<Server>>
    @GET("api/work-spaces/capabilities") suspend fun workCapabilities(@Header("Authorization") token: String): Response<ApiResponse<Map<String, Boolean>>>
    @POST("api/work-spaces/test-team") suspend fun createTestTeam(@Header("Authorization") token: String, @Body request: ServerRequest): Response<ApiResponse<Server>>
    @POST("api/servers") suspend fun createServer(@Header("Authorization") token: String, @Body request: ServerRequest): Response<ApiResponse<Server>>
    @POST("api/servers/join") suspend fun join(@Header("Authorization") token: String, @Body request: ServerJoinRequest): Response<ApiResponse<String>>
    @GET("api/servers/{id}/members") suspend fun members(@Header("Authorization") token: String, @Path("id") id: Long): Response<ApiResponse<List<MemberResponse>>>
    @GET("api/channels/{id}/messages") suspend fun messages(@Header("Authorization") token: String, @Path("id") id: Long, @Query("page") page: Int, @Query("size") size: Int, @Query("afterId") afterId: Long? = null): Response<ApiResponse<List<Message>>>
    @POST("api/channels/{id}/messages") suspend fun send(@Header("Authorization") token: String, @Path("id") id: Long, @Body request: MessageRequest): Response<ApiResponse<Message>>
    @DELETE("api/channels/{id}/messages/{messageId}") suspend fun delete(@Header("Authorization") token: String, @Path("id") id: Long, @Path("messageId") messageId: Long): Response<ApiResponse<Unit>>
    @POST("api/devices/register") suspend fun registerDevice(@Header("Authorization") token: String, @Body request: DeviceTokenRequest): Response<ApiResponse<Unit>>
    @DELETE("api/devices/unregister") suspend fun unregisterDevice(@Header("Authorization") token: String, @Query("fcmToken") fcmToken: String): Response<ApiResponse<Unit>>
}
