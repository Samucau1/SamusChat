package com.samuschat

import androidx.compose.ui.graphics.Color
import com.google.gson.Gson
import com.samuschat.data.api.ApiService
import com.samuschat.data.model.*
import com.samuschat.data.repository.data
import com.samuschat.ui.call.*
import com.samuschat.ui.home.mergeDirectMessages
import com.samuschat.ui.theme.AppTheme
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class Beta150ContractsTest {
    @Test fun themesHaveStableWebKeysAndBlackRemainsOpaque() {
        assertEquals(13, AppTheme.values().size)
        for (theme in AppTheme.values()) assertEquals(theme, AppTheme.fromKey(theme.key))
        assertEquals(AppTheme.BLUE, AppTheme.fromKey("obsolete"))
        assertEquals(Color.Black, AppTheme.BLACK.chat)
        assertEquals(1f, AppTheme.BLACK.chat.alpha)
    }
    @Test fun pushToTalkNeverTransmitsAfterReleaseBackgroundOrCallEnd() {
        for (held in listOf(false,true)) for (foreground in listOf(false,true)) for (active in listOf(false,true)) {
            assertEquals(held && foreground && active, CallPolicy.mayTransmitPushToTalk(true,held,foreground,active))
            assertFalse(CallPolicy.mayTransmitPushToTalk(false,held,foreground,active))
        }
    }
    @Test fun dualVideoSeparatesCameraAndScreenWhileLegacyKeepsOneSlot() {
        val dual = roomVideoPlan(true,true,true)
        assertTrue(dual.secondaryCamera); assertTrue(dual.announceCamera); assertTrue(dual.announceScreen); assertFalse(dual.primaryCamera)
        val legacy = roomVideoPlan(false,true,true)
        assertFalse(legacy.secondaryCamera); assertFalse(legacy.announceCamera); assertTrue(legacy.announceScreen); assertFalse(legacy.primaryCamera)
        assertTrue(roomVideoPlan(false,true,false).primaryCamera)
        assertTrue(roomVideoPlan(false,true,false).announceScreen)
        assertFalse(roomVideoPlan(true,true,false).announceScreen)
    }
    @Test fun delayedHistoryCannotOverwriteEditedChannelOrDirectMessages() {
        val original = Message(1,"before","usr_a","A",2,null,null,"2026-12-01T12:00:00")
        val edited = original.copy(content="after",editedAt="2026-12-01T12:01:00")
        assertEquals(listOf(edited),mergeMessages(listOf(edited),listOf(original)))
        assertEquals(listOf(edited),mergeMessages(listOf(original),listOf(edited)))
        assertTrue(mergeMessages(listOf(edited),listOf(edited.copy(type="DELETE"))).isEmpty())
        val direct = DirectMessage(1,"before","usr_a","A","usr_b","2026-12-01T12:00:00")
        val changed = direct.copy(content="after",editedAt="2026-12-01T12:01:00")
        assertEquals(listOf(changed),mergeDirectMessages(listOf(changed),listOf(direct)))
    }
    @Test fun legacyParticipantsKeepUnknownMediaState() {
        val person = Gson().fromJson("""{"email":"usr_a","username":"A"}""",CallContact::class.java)
        assertNull(person.muted); assertNull(person.cameraEnabled); assertNull(person.sharing)
    }
    @Test fun presenceMediaAndEditsUseAuthorizedAdditiveContracts() = runTest {
        val server = MockWebServer()
        try {
            val api = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
            server.enqueue(MockResponse().setBody("""{"success":true,"data":[{"channelId":9,"participants":[{"email":"usr_a","username":"A","muted":true}]}]}"""))
            assertEquals(true,api.voicePresence("Bearer jwt",7).data().single().participants.single().muted)
            assertEquals("/api/servers/7/voice-presence",server.takeRequest().path)
            server.enqueue(MockResponse().setBody("""{"success":true,"data":true}"""))
            assertTrue(api.roomMedia("Bearer jwt",9,VoiceMediaState(true,true,false)).data())
            val request = server.takeRequest(); assertEquals("PUT",request.method);assertEquals("/api/channels/9/call/media",request.path)
            assertEquals("Bearer jwt",request.getHeader("Authorization"))
            assertEquals("""{"muted":true,"cameraEnabled":true,"sharing":false}""",request.body.readUtf8())
            server.enqueue(MockResponse().setBody("""{"success":true,"data":{"id":1,"content":"edited","senderEmail":"usr_a","senderUsername":"A","channelId":9,"createdAt":"2026-12-01T12:00:00","editedAt":"2026-12-01T12:01:00"}}"""))
            assertNotNull(api.editMessage("Bearer jwt",9,1,MessageRequest("edited")).data().editedAt)
            assertEquals("/api/channels/9/messages/1",server.takeRequest().path)
            server.enqueue(MockResponse().setBody("""{"success":true,"data":{"id":1,"content":"edited","senderEmail":"usr_a","senderUsername":"A","recipientEmail":"usr_b","createdAt":"2026-12-01T12:00:00"}}"""))
            api.editDirectMessage("Bearer jwt",1,"usr_b",MessageRequest("edited")).data()
            assertEquals("/api/direct-messages/1?contact=usr_b",server.takeRequest().path)
        } finally { server.shutdown() }
    }
}
