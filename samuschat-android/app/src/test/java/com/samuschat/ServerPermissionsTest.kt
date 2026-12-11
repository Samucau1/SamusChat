package com.samuschat
import com.samuschat.data.model.*
import org.junit.Assert.*
import org.junit.Test
class ServerPermissionsTest {
    private fun server(perms:Set<String>?,role:String="USER")=Server(1,"Server",null,"owner",emptyList(),"",myRole=role,myPermissions=perms)
    @Test fun explicitPermissionsControlDelegatedActions() {
        val delegated=server(setOf("READ_CHANNEL","INVITE_MEMBERS","MANAGE_ROLES"))
        assertTrue(serverCan(delegated,"INVITE_MEMBERS","member"));assertTrue(serverCan(delegated,"MANAGE_ROLES","member"))
        assertFalse(serverCan(delegated,"MANAGE_BOTS","member"));assertFalse(serverCan(delegated,"SEND_MESSAGES","member"))
    }
    @Test fun fallbackKeepsOldAdminAndMemberClientsCompatible() {
        assertTrue(serverCan(server(null,"ADMIN"),"MANAGE_SERVER","member"))
        assertFalse(serverCan(server(null),"MANAGE_SERVER","member"))
        assertTrue(serverCan(server(null),"SEND_MESSAGES","member"))
    }
}
