package com.samuschat

import com.samuschat.util.*
import org.junit.Assert.*
import org.junit.Test

class ServerInviteLinkTest {
    private val token = "a".repeat(43)
    private val origin = "https://chat.example/"
    @Test fun sharesAndParsesSameOriginLinks() {
        val link = serverInviteLink(token, origin)
        assertEquals(origin + "#invite=" + token, link)
        assertEquals(token, serverInviteToken(link, origin))
        assertEquals(token, messageServerInvite("Venha participar!\n$link", origin))
    }
    @Test fun rejectsOtherOriginsAndMalformedInvites() {
        for (link in listOf("https://other.example/#invite=$token", "http://chat.example/#invite=$token", "https://chat.example:444/#invite=$token", "https://user@chat.example/#invite=$token", "https://chat.example/api/#invite=$token", origin + "#invite=abc", "javascript:alert(1)")) {
            assertNull(link, serverInviteToken(link, origin))
        }
    }
}
