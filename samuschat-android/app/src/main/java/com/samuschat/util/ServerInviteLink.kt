package com.samuschat.util

import java.net.URI

fun serverInviteToken(value: String, baseUrl: String): String? = runCatching {
    val url = URI(value.trim())
    val base = URI(baseUrl)
    if (!url.scheme.equals(base.scheme, true) || !url.host.equals(base.host, true) || url.port != base.port || url.rawUserInfo != null || url.path != "/") return null
    val fragment = url.rawFragment ?: return null
    if (!fragment.matches(Regex("invite=[A-Za-z0-9_-]{43}"))) return null
    fragment.substringAfter("invite=")
}.getOrNull()

fun serverInviteLink(token: String, baseUrl: String): String {
    require(token.matches(Regex("[A-Za-z0-9_-]{43}")))
    val base = URI(baseUrl)
    return URI(base.scheme, null, base.host, base.port, "/", null, "invite=$token").toASCIIString()
}

fun messageServerInvite(content: String?, baseUrl: String): String? = Regex("https?://[^\\s<>]+")
    .findAll(content.orEmpty()).mapNotNull { serverInviteToken(it.value, baseUrl) }.firstOrNull()
