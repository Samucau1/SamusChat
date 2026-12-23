package com.samuschat.data.model

data class ServerInvite(val id: String, val serverId: Long, val serverName: String, val description: String?, val expiresAt: String, val maxUses: Int, val uses: Int, val revoked: Boolean, val member: Boolean, val token: String? = null)
data class InviteOptions(val hours: Int, val maxUses: Int)
data class InviteToken(val token: String)
data class ServerBot(val id: String, val name: String, val owner: Boolean, val enabled: Boolean, val readMessages: Boolean, val sendMessages: Boolean, val token: String? = null)
data class BotOptions(val name: String, val readMessages: Boolean, val sendMessages: Boolean)
data class BotInstall(val botId: String, val readMessages: Boolean, val sendMessages: Boolean)
