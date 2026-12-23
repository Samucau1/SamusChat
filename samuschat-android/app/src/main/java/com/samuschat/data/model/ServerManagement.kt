package com.samuschat.data.model

data class CustomRole(val id: String, val name: String, val color: String, val position: Int, val permissions: Set<String>)
data class CustomRoleSettings(val name: String, val color: String, val position: Int, val permissions: Set<String>)
data class ManagementSettings(val name: String, val description: String, val welcomeChannelId: Long?, val antiSpam: Boolean)
data class ChannelSettings(val name: String, val position: Int, val archived: Boolean, val privateChannel: Boolean, val allowedRoles: List<String>, val slowModeSeconds: Int)
data class RoleAssignment(val userEmail: String, val roleId: String?)
data class ModerationRequest(val action: String, val userEmail: String, val reason: String, val minutes: Int = 0)
data class ServerBan(val id: Long, val userEmail: String, val reason: String, val actorEmail: String, val createdAt: String)
data class ServerAudit(val id: Long, val actorEmail: String, val action: String, val target: String?, val detail: String, val createdAt: String)
data class ServerManagementData(val channels: List<Channel>, val roles: List<CustomRole>, val members: List<MemberResponse>, val bans: List<ServerBan>, val audit: List<ServerAudit>, val myPermissions: Set<String>)
val serverPermissions = linkedMapOf(
    "READ_CHANNEL" to "Ver canais e histórico", "SEND_MESSAGES" to "Enviar mensagens", "JOIN_VOICE" to "Entrar em chamadas", "STREAM" to "Usar câmera e transmitir",
    "INVITE_MEMBERS" to "Gerenciar convites", "MANAGE_CHANNELS" to "Gerenciar canais", "MANAGE_ROLES" to "Gerenciar cargos", "MODERATE_MEMBERS" to "Moderar membros",
    "MANAGE_SERVER" to "Editar servidor", "MANAGE_BOTS" to "Gerenciar bots", "VIEW_AUDIT" to "Consultar histórico administrativo"
)
fun serverCan(server: Server, permission: String, self: String): Boolean = server.myPermissions?.contains(permission)
    ?: (server.myRole == "ADMIN" || server.ownerEmail == self || server.myRole == "MOD" && permission in setOf("MODERATE_MEMBERS","VIEW_AUDIT") || permission in setOf("READ_CHANNEL","SEND_MESSAGES","JOIN_VOICE","STREAM"))
