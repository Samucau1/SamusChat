package com.samuschat.data.model

data class ApiResponse<T>(val success: Boolean, val message: String?, val data: T?, val error: String?)
data class LoginRequest(val email: String, val password: String)
data class RegisterRequest(val username: String, val email: String, val password: String)
data class TokenData(val token: String, val refreshToken: String? = null)
data class User(val id: Long, val username: String, val email: String, val avatarUrl: String? = null, val bannerUrl: String? = null, val backgroundUrl: String? = null, val accentColor: String? = null, val bio: String? = null, val publicId: String? = null)
data class Server(val id: Long, val name: String, val description: String?, val ownerEmail: String, val channels: List<Channel>, val createdAt: String, val iconUrl: String? = null, val bannerUrl: String? = null, val backgroundUrl: String? = null, val accentColor: String? = null, val inviteCode: String? = null, val myRole: String? = null, val myPermissions: Set<String>? = null, val myMutedUntil: String? = null, val welcomeChannelId: Long? = null, val antiSpam: Boolean = false, val spaceType: String? = "COMMUNITY", val premiumPlan: String? = null, val premiumSeatLimit: Int = 0, val premiumSeatsUsed: Int = 0, val premiumInThisSpace: Boolean = false)
data class Channel(val id: Long, val name: String, val type: String, val createdAt: String, val position: Int = 0, val archived: Boolean = false, val privateChannel: Boolean = false, val allowedRoles: List<String> = emptyList(), val slowModeSeconds: Int = 0)
data class ServerJoinRequest(val code: String)
data class ServerRequest(val name: String, val description: String?)
data class ChannelRequest(val name: String, val type: String)
data class Message(val id: Long, val content: String?, val senderEmail: String, val senderUsername: String, val channelId: Long, val attachmentUrl: String?, val attachmentType: String?, val createdAt: String, val type: String? = null, val senderAvatarUrl: String? = null, val attachmentName: String? = null, val editedAt: String? = null, val senderBot: Boolean = false)
data class MessageRequest(val content: String)
data class DirectUnread(val senderEmail: String, val count: Long, val lastId: Long)

data class DirectMessage(val id: Long, val content: String, val senderEmail: String, val senderUsername: String, val recipientEmail: String, val createdAt: String, val senderAvatarUrl: String? = null, val editedAt: String? = null)
data class MemberResponse(val id: Long, val userEmail: String, val username: String, val role: String, val customRoleId: String? = null, val mutedUntil: String? = null)
data class DeviceTokenRequest(val fcmToken: String, val deviceModel: String?)

fun mergeMessages(current: List<Message>, incoming: List<Message>): List<Message> {
    val result = current.associateBy { it.id }.toMutableMap()
    for (message in incoming) {
        if (message.type == "DELETE") { result.remove(message.id); continue }
        val previous = result[message.id]
        if (previous?.editedAt == null || message.editedAt != null && message.editedAt >= previous.editedAt) result[message.id] = message
    }
    return result.values.sortedWith(compareBy<Message> { it.createdAt }.thenBy { it.id })
}

data class RecoveryEmail(val email: String)
data class RecoveryCode(val email: String, val code: String)
data class RecoveryReset(val email: String, val resetToken: String, val password: String)
data class ResetAuthorization(val resetToken: String)
data class GoogleLogin(val idToken: String, val password: String?)

data class ProfileAppearance(val bio: String, val accentColor: String?)
data class ServerAppearance(val accentColor: String?)
