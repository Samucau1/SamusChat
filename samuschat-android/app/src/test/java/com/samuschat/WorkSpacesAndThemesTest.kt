package com.samuschat
import com.google.gson.Gson
import com.samuschat.data.model.Server
import com.samuschat.ui.theme.AppTheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class WorkSpacesAndThemesTest {
    @Test fun oldServerPayloadDoesNotBecomeAWorkSpace() {
        val server=Gson().fromJson("""{"id":9,"name":"Comunidade","ownerEmail":"public-id","channels":[],"createdAt":"now"}""",Server::class.java)
        assertFalse(server.spaceType=="WORK")
        assertFalse(server.premiumInThisSpace)
    }
    @Test fun workContractKeepsTheTeamScopedSeatCounters() {
        val server=Gson().fromJson("""{"id":10,"name":"Equipe","ownerEmail":"public-id","channels":[],"createdAt":"now","spaceType":"WORK","premiumPlan":"TEST","premiumSeatLimit":10,"premiumSeatsUsed":1,"premiumInThisSpace":true}""",Server::class.java)
        assertEquals("WORK",server.spaceType);assertEquals("TEST",server.premiumPlan)
        assertEquals(10,server.premiumSeatLimit);assertEquals(1,server.premiumSeatsUsed);assertTrue(server.premiumInThisSpace)
    }
    @Test fun allFiveNewThemesCanBeRestoredByTheirPersistedKeys() {
        for(key in listOf("aurora","ocean","forest","amber","graphite")) assertEquals(key,AppTheme.fromKey(key).key)
        assertEquals(13,AppTheme.values().map { it.key }.distinct().size)
    }
    @Test fun newThemesHaveReadableBodySecondaryAndButtonText() {
        val keys=setOf("aurora","ocean","forest","amber","graphite")
        for(theme in AppTheme.values().filter {it.key in keys}) {
            assertTrue("${theme.key}: body",contrast(theme.text,theme.chat)>=4.5)
            assertTrue("${theme.key}: secondary",contrast(theme.muted,theme.panel)>=4.5)
            assertTrue("${theme.key}: button",contrast(theme.onAccent,theme.accent)>=4.5)
        }
    }
    private fun luminance(c:Color):Double {
        fun linear(v:Float):Double = if(v<=0.04045) v/12.92 else ((v+0.055)/1.055).pow(2.4)
        return 0.2126*linear(c.red)+0.7152*linear(c.green)+0.0722*linear(c.blue)
    }
    private fun contrast(a:Color,b:Color):Double { val x=luminance(a);val y=luminance(b);return (maxOf(x,y)+0.05)/(minOf(x,y)+0.05) }
}
