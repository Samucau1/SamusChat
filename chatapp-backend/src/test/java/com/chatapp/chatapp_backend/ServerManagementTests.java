package com.chatapp.chatapp_backend;

import com.chatapp.chatapp_backend.repository.*;
import com.chatapp.chatapp_backend.service.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.*;
import java.time.Instant;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class ServerManagementTests {
    @Autowired MockMvc mvc; @Autowired ObjectMapper json;
    @Autowired ServerMemberRepository members; @Autowired ChannelRepository channels; @Autowired MessageRepository messages;
    @Autowired ServerAuditRepository audit; @Autowired PermissionService permissions;
    @Autowired com.chatapp.chatapp_backend.security.JwtUtil jwt;
    @Autowired com.chatapp.chatapp_backend.config.RateLimitConfig limits;
    @BeforeEach void resetInviteQuota(){limits.resolveInviteBucket("127.0.0.1").addTokens(10);}
    record Account(String email,String auth,String publicId) {}
    record Fixture(Account owner,Account user,long server,long channel,String code) {}
    private JsonNode result(ResultActions result)throws Exception{return json.readTree(result.andReturn().getResponse().getContentAsString()).path("data");}
    private JsonNode postJson(String path,Account a,Object body)throws Exception{return result(mvc.perform(post(path).header("Authorization",a.auth()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andExpect(status().isOk()));}
    private JsonNode putJson(String path,Account a,Object body)throws Exception{return result(mvc.perform(put(path).header("Authorization",a.auth()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andExpect(status().isOk()));}
    private Account account()throws Exception {
        String id=UUID.randomUUID().toString().replace("-","");String email=id+"@example.test";
        var result=result(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("username","u"+id.substring(0,16),"email",email,"password","IntegrationTest123!")))).andExpect(status().isOk()));
        String auth="Bearer "+result.path("token").asText();
        var profile=result(mvc.perform(get("/api/users/me").header("Authorization",auth)).andExpect(status().isOk()));return new Account(email,auth,profile.path("publicId").asText());
    }
    private Fixture fixture()throws Exception {
        var owner=account();var user=account();var s=postJson("/api/servers",owner,Map.of("name","Managed community"));
        postJson("/api/servers/join",user,Map.of("code",s.path("inviteCode").asText()));
        return new Fixture(owner,user,s.path("id").asLong(),s.path("channels").get(0).path("id").asLong(),s.path("inviteCode").asText());
    }
    private String base(Fixture f){return "/api/servers/"+f.server()+"/management";}
    private Map<String,Object> config(String name,boolean archived,boolean privateChannel,List<String> roles,int slow){return Map.of("name",name,"position",7,"archived",archived,"privateChannel",privateChannel,"allowedRoles",roles,"slowModeSeconds",slow);}
    private JsonNode role(Fixture f,String name,int position,String...perms)throws Exception{return postJson(base(f)+"/roles",f.owner(),Map.of("name",name,"color","#a969cf","position",position,"permissions",List.of(perms)));}
    private void assign(Fixture f,Account target,String role)throws Exception{putJson(base(f)+"/assignment",f.owner(),Map.of("userEmail",target.publicId(),"roleId",role));}
    private void moderate(Fixture f,Account actor,Account target,String action,int minutes)throws Exception{postJson(base(f)+"/moderation",actor,Map.of("action",action,"userEmail",target.publicId(),"reason","Integration test moderation","minutes",minutes));}
    private void deniedSend(Fixture f,Account user)throws Exception{mvc.perform(post("/api/channels/{id}/messages",f.channel()).header("Authorization",user.auth()).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"blocked\"}")).andExpect(status().isForbidden());}

    @Test void settingsChannelsAndArchivePreserveHistory()throws Exception {
        var f=fixture();postJson("/api/channels/"+f.channel()+"/messages",f.user(),Map.of("content","Preserved history"));
        putJson(base(f),f.owner(),Map.of("name","Renamed community","description","Description","welcomeChannelId",f.channel(),"antiSpam",true));
        putJson(base(f)+"/channels/"+f.channel(),f.owner(),config("announcements",true,false,List.of(),0));
        mvc.perform(get("/api/servers/{id}",f.server()).header("Authorization",f.user().auth())).andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("Renamed community")).andExpect(jsonPath("$.data.channels[0].archived").value(true)).andExpect(jsonPath("$.data.welcomeChannelId").doesNotExist());
        mvc.perform(get("/api/channels/{id}/messages",f.channel()).header("Authorization",f.user().auth())).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].content").value("Preserved history"));deniedSend(f,f.user());
        assertThat(audit.findByServerIdOrderByIdDesc(f.server(),org.springframework.data.domain.PageRequest.of(0,100))).hasSize(2);
        putJson(base(f)+"/channels/"+f.channel(),f.owner(),config("announcements",false,false,List.of(),0));postJson("/api/channels/"+f.channel()+"/messages",f.user(),Map.of("content","Restored"));
    }
    @Test void privateChannelsAreFilteredAndProtectedAcrossHistoryAttachmentsAndBots()throws Exception {
        var f=fixture();var bot=postJson("/api/servers/"+f.server()+"/bots",f.owner(),Map.of("name","Integration bot","readMessages",true,"sendMessages",true));
        putJson(base(f)+"/channels/"+f.channel(),f.owner(),config("staff",false,true,List.of(),0));
        mvc.perform(get("/api/servers/{id}",f.server()).header("Authorization",f.user().auth())).andExpect(status().isOk()).andExpect(jsonPath("$.data.channels.length()").value(0));
        mvc.perform(get("/api/channels/{id}/messages",f.channel()).header("Authorization",f.user().auth())).andExpect(status().isForbidden());deniedSend(f,f.user());
        mvc.perform(get("/api/bot-api/channels/{id}/messages",f.channel()).header("Authorization","Bot "+bot.path("token").asText())).andExpect(status().isForbidden());
        var r=role(f,"Staff",20,"READ_CHANNEL","SEND_MESSAGES");String id=r.path("id").asText();assign(f,f.user(),id);
        putJson(base(f)+"/channels/"+f.channel(),f.owner(),config("staff",false,true,List.of(id),0));
        postJson("/api/channels/"+f.channel()+"/messages",f.user(),Map.of("content","Allowed staff"));
        mvc.perform(put(base(f)).header("Authorization",f.owner().auth()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("name","Community","welcomeChannelId",f.channel(),"antiSpam",false)))).andExpect(status().isBadRequest());
    }
    @Test void customReadOnlyRoleCannotWriteJoinVoiceOrEscalate()throws Exception {
        var f=fixture();String role=role(f,"Readers",10,"READ_CHANNEL").path("id").asText();assign(f,f.user(),role);deniedSend(f,f.user());
        long voice=postJson("/api/servers/"+f.server()+"/channels",f.owner(),Map.of("name","Meeting","type","VOICE")).path("id").asLong();
        mvc.perform(post("/api/channels/{id}/call/join",voice).header("Authorization",f.user().auth())).andExpect(status().isForbidden());
        mvc.perform(get(base(f)).header("Authorization",f.user().auth())).andExpect(status().isForbidden());
        mvc.perform(post(base(f)+"/roles").header("Authorization",f.user().auth()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Escalation\",\"color\":\"#ffffff\",\"position\":99,\"permissions\":[\"MANAGE_SERVER\"]}")).andExpect(status().isForbidden());
    }
    @Test void delegatedRoleManagerCannotGrantPermissionsOrRankTheyDoNotOwn()throws Exception {
        var f=fixture();String role=role(f,"Delegated",10,"READ_CHANNEL","MANAGE_ROLES").path("id").asText();assign(f,f.user(),role);
        mvc.perform(post(base(f)+"/roles").header("Authorization",f.user().auth()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Escalation\",\"color\":\"#ffffff\",\"position\":9,\"permissions\":[\"MANAGE_SERVER\"]}")).andExpect(status().isForbidden());
        mvc.perform(post(base(f)+"/roles").header("Authorization",f.user().auth()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Escalation\",\"color\":\"#ffffff\",\"position\":11,\"permissions\":[\"READ_CHANNEL\"]}")).andExpect(status().isForbidden());
        mvc.perform(put(base(f)+"/assignment").header("Authorization",f.user().auth()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("userEmail",f.user().publicId(),"roleId",role)))).andExpect(status().isForbidden());
    }
    @Test void banBlocksEveryJoinRouteAndUnbanDoesNotRestoreMembership()throws Exception {
        var f=fixture();var invite=postJson("/api/servers/"+f.server()+"/invites",f.owner(),Map.of("hours",24,"maxUses",10));moderate(f,f.owner(),f.user(),"ban",0);
        mvc.perform(post("/api/servers/join").header("Authorization",f.user().auth()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("code",f.code())))).andExpect(status().isForbidden());
        mvc.perform(post("/api/servers/{id}/join",f.server()).header("Authorization",f.user().auth())).andExpect(status().isForbidden());
        mvc.perform(post("/api/server-invites/join").header("Authorization",f.user().auth()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("token",invite.path("token").asText())))).andExpect(status().isForbidden());
        moderate(f,f.owner(),f.user(),"unban",0);assertThat(members.existsByServerIdAndUserEmail(f.server(),f.user().email())).isFalse();postJson("/api/servers/join",f.user(),Map.of("code",f.code()));
    }
    @Test void timeoutBlocksMessagesAndVoiceAndExpires()throws Exception {
        var f=fixture();moderate(f,f.owner(),f.user(),"timeout",10);deniedSend(f,f.user());
        long voice=postJson("/api/servers/"+f.server()+"/channels",f.owner(),Map.of("name","Meeting","type","VOICE")).path("id").asLong();
        mvc.perform(post("/api/channels/{id}/call/join",voice).header("Authorization",f.user().auth())).andExpect(status().isForbidden());
        var member=members.findByServerIdAndUserEmail(f.server(),f.user().email()).orElseThrow();member.setMutedUntil(Instant.now().minusSeconds(1));members.save(member);postJson("/api/channels/"+f.channel()+"/messages",f.user(),Map.of("content","Timeout expired"));
    }
    @Test void ownershipAndModerationHierarchyAreEnforcedOnLegacyRoutes()throws Exception {
        var f=fixture();putJson("/api/servers/"+f.server()+"/members/role",f.owner(),Map.of("userEmail",f.user().publicId(),"role","MOD"));
        mvc.perform(post(base(f)+"/moderation").header("Authorization",f.user().auth()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("action","ban","userEmail",f.owner().publicId(),"reason","Blocked","minutes",0)))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/servers/{id}/members/{email}",f.server(),f.owner().publicId()).header("Authorization",f.user().auth())).andExpect(status().isBadRequest());
        mvc.perform(put("/api/servers/{id}/members/role",f.server()).header("Authorization",f.owner().auth()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("userEmail",f.owner().publicId(),"role","USER")))).andExpect(status().isForbidden());
    }
    @Test void slowModeAndSpamLimitsCannotBeBypassedByNormalSends()throws Exception {
        var f=fixture();putJson(base(f)+"/channels/"+f.channel(),f.owner(),config("slow",false,false,List.of(),30));postJson("/api/channels/"+f.channel()+"/messages",f.user(),Map.of("content","First"));
        mvc.perform(post("/api/channels/{id}/messages",f.channel()).header("Authorization",f.user().auth()).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Second\"}")).andExpect(status().isBadRequest());
        putJson(base(f)+"/channels/"+f.channel(),f.owner(),config("slow",false,false,List.of(),0));
        putJson(base(f),f.owner(),Map.of("name","Protected","antiSpam",true));for(int n=0;n<5;n++)postJson("/api/channels/"+f.channel()+"/messages",f.user(),Map.of("content","Spam test "+n));
        mvc.perform(post("/api/channels/{id}/messages",f.channel()).header("Authorization",f.user().auth()).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Blocked spam\"}")).andExpect(status().isBadRequest());
    }
    @Test void roleCannotBeDeletedWhileAssignedAndAuditIsRestricted()throws Exception {
        var f=fixture();String role=role(f,"Readers",10,"READ_CHANNEL").path("id").asText();assign(f,f.user(),role);
        mvc.perform(delete(base(f)+"/roles/{role}",role).header("Authorization",f.owner().auth())).andExpect(status().isBadRequest());
        mvc.perform(get(base(f)).header("Authorization",f.user().auth())).andExpect(status().isForbidden());
        var overview=result(mvc.perform(get(base(f)).header("Authorization",f.owner().auth())).andExpect(status().isOk()));assertThat(overview.path("audit").size()).isEqualTo(2);
        assertThat(overview.toString()).doesNotContain(f.owner().email(),f.user().email());
    }
    @Test void existingWebsocketSubscriptionStopsReceivingWhenChannelBecomesPrivate()throws Exception {
        var f=fixture();var sessions=new com.chatapp.chatapp_backend.websocket.WebSocketSessions(jwt,channels,permissions);
        sessions.connect("access-test",f.user().email(),f.user().auth().substring(7));
        var headers=org.springframework.messaging.simp.SimpMessageHeaderAccessor.create(org.springframework.messaging.simp.SimpMessageType.MESSAGE);
        headers.setSessionId("access-test");headers.setDestination("/topic/channel/"+f.channel());
        var message=org.springframework.messaging.support.MessageBuilder.createMessage(new byte[]{1},headers.getMessageHeaders());
        assertThat(sessions.preSend(message,null)).isSameAs(message);
        putJson(base(f)+"/channels/"+f.channel(),f.owner(),config("private",false,true,List.of(),0));
        assertThat(sessions.preSend(message,null)).isNull();
    }
    @Test void noStreamRoleCanJoinAudioButCannotEnableVideoAndTimeoutDisconnectsPresence()throws Exception {
        var f=fixture();long voice=postJson("/api/servers/"+f.server()+"/channels",f.owner(),Map.of("name","Meeting","type","VOICE")).path("id").asLong();
        String role=role(f,"Audio only",10,"READ_CHANNEL","JOIN_VOICE").path("id").asText();assign(f,f.user(),role);
        var joined=postJson("/api/channels/"+voice+"/call/join",f.user(),Map.of());assertThat(joined.path("canStream").asBoolean()).isFalse();
        mvc.perform(put("/api/channels/{id}/call/media",voice).header("Authorization",f.user().auth()).contentType(MediaType.APPLICATION_JSON).content("{\"muted\":false,\"cameraEnabled\":true,\"sharing\":false}")).andExpect(status().isForbidden());
        moderate(f,f.owner(),f.user(),"timeout",1);
        mvc.perform(get("/api/channels/{id}/call",voice).header("Authorization",f.user().auth())).andExpect(status().isForbidden());
    }
    @Test void protectedAttachmentDownloadsFollowChannelAccessChanges()throws Exception {
        var f=fixture();var file=new org.springframework.mock.web.MockMultipartFile("file","permission.txt","text/plain","Private attachment".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var upload=result(mvc.perform(multipart("/api/channels/{id}/upload",f.channel()).file(file).header("Authorization",f.owner().auth())).andExpect(status().isOk()));
        String path=java.net.URI.create(upload.path("attachmentUrl").asText()).getPath();
        mvc.perform(get(path).header("Authorization",f.user().auth())).andExpect(status().isOk());
        putJson(base(f)+"/channels/"+f.channel(),f.owner(),config("private",false,true,List.of(),0));
        mvc.perform(get(path).header("Authorization",f.user().auth())).andExpect(status().isForbidden());
    }
}
