package com.chatapp.chatapp_backend;

import com.chatapp.chatapp_backend.repository.*;
import com.chatapp.chatapp_backend.service.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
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
class ServerLinksAndBotsTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ServerInviteRepository invites;
    @Autowired BotApplicationRepository bots;
    @Autowired ServerMemberRepository members;
    @Autowired ServerInviteService inviteService;
    @Autowired com.chatapp.chatapp_backend.config.RateLimitConfig limits;
    @org.junit.jupiter.api.BeforeEach void resetInviteQuota() { limits.resolveInviteBucket("127.0.0.1").addTokens(10); }
    private record Account(String email, String auth) {}
    private Account account() throws Exception {
        String id = UUID.randomUUID().toString().replace("-", ""); String email = id + "@example.test";
        var data = data(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", "u" + id.substring(0,16), "email", email, "password", "IntegrationTest123!")))).andExpect(status().isOk()));
        return new Account(email, "Bearer " + data.path("token").asText());
    }
    private JsonNode data(ResultActions result) throws Exception { return json.readTree(result.andReturn().getResponse().getContentAsString()).path("data"); }
    private JsonNode postJson(String path, String auth, Object body) throws Exception {
        return data(mvc.perform(post(path).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andExpect(status().isOk()));
    }
    private JsonNode server(Account owner) throws Exception { return postJson("/api/servers", owner.auth(), Map.of("name", "Comunidade de teste")); }
    private JsonNode invite(Account owner, long server, int uses) throws Exception { return postJson("/api/servers/" + server + "/invites", owner.auth(), Map.of("hours", 24, "maxUses", uses)); }
    private JsonNode bot(Account owner, long server, boolean read, boolean send) throws Exception { return postJson("/api/servers/" + server + "/bots", owner.auth(), Map.of("name", "Assistente", "readMessages", read, "sendMessages", send)); }

    @Test void linkRequiresLoginPreservesPermissionsAndDoesNotExposeTokenAgain() throws Exception {
        var owner = account(); var visitor = account(); var s = server(owner); long id = s.path("id").asLong();
        var link = invite(owner, id, 2); String token = link.path("token").asText();
        assertThat(token).hasSize(43); assertThat(invites.findById(link.path("id").asText()).orElseThrow().getTokenHash()).isNotEqualTo(token);
        mvc.perform(post("/api/server-invites/preview").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("token", token)))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/server-invites/preview").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("token", token))).header("Authorization", visitor.auth()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.serverName").value("Comunidade de teste")).andExpect(jsonPath("$.data.token").doesNotExist());
        mvc.perform(get("/api/servers/{id}/invites", id).header("Authorization", owner.auth()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].token").doesNotExist());
        postJson("/api/server-invites/join", visitor.auth(), Map.of("token", token));
        postJson("/api/server-invites/join", visitor.auth(), Map.of("token", token));
        assertThat(invites.findById(link.path("id").asText()).orElseThrow().getUses()).isEqualTo(1);
        assertThat(members.findByServerIdAndUserEmail(id, visitor.email()).orElseThrow().getRole()).isEqualTo("USER");
        mvc.perform(post("/api/servers/{id}/invites", id).header("Authorization", visitor.auth()).contentType(MediaType.APPLICATION_JSON).content("{\"hours\":24,\"maxUses\":1}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/servers/{id}/invites/{invite}", id, link.path("id").asText()).header("Authorization", visitor.auth())).andExpect(status().isForbidden());
    }
    @Test void expiredRevokedAndExhaustedLinksCannotJoin() throws Exception {
        var owner = account(); var first = account(); var second = account(); long id = server(owner).path("id").asLong();
        var link = invite(owner, id, 1); String token = link.path("token").asText();
        postJson("/api/server-invites/join", first.auth(), Map.of("token", token));
        mvc.perform(post("/api/server-invites/join").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("token", token))).header("Authorization", second.auth())).andExpect(status().isBadRequest());
        var expired = invite(owner, id, 1); var row = invites.findById(expired.path("id").asText()).orElseThrow(); row.setExpiresAt(Instant.now().minusSeconds(1)); invites.save(row);
        mvc.perform(post("/api/server-invites/preview").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("token", expired.path("token").asText()))).header("Authorization", second.auth())).andExpect(status().isBadRequest());
        var revoked = invite(owner, id, 1);
        mvc.perform(delete("/api/servers/{id}/invites/{invite}", id, revoked.path("id").asText()).header("Authorization", owner.auth())).andExpect(status().isOk());
        mvc.perform(post("/api/server-invites/join").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("token", revoked.path("token").asText()))).header("Authorization", second.auth())).andExpect(status().isBadRequest());
        assertThat(members.existsByServerIdAndUserEmail(id, second.email())).isFalse();
    }
    @Test void concurrentJoinCannotSpendFinalUseTwice() throws Exception {
        var owner = account(); var a = account(); var b = account(); long id = server(owner).path("id").asLong();
        var link = invite(owner, id, 1); String token = link.path("token").asText();
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var barrier = new java.util.concurrent.CyclicBarrier(2);
            var tasks = List.<java.util.concurrent.Callable<Boolean>>of(
                () -> { barrier.await(); try { inviteService.join(a.email(), token); return true; } catch (IllegalArgumentException e) { return false; } },
                () -> { barrier.await(); try { inviteService.join(b.email(), token); return true; } catch (IllegalArgumentException e) { return false; } });
            int joined = 0; for (var result : executor.invokeAll(tasks)) if (result.get()) joined++;
            assertThat(joined).isEqualTo(1);
        }
        assertThat(invites.findById(link.path("id").asText()).orElseThrow().getUses()).isEqualTo(1);
    }
    @Test void botTokenIsSeparateAndCannotReachOtherServersOrPrivateMessages() throws Exception {
        var owner = account(); var s = server(owner); var other = server(owner);
        long id = s.path("id").asLong(), channel = s.path("channels").get(0).path("id").asLong();
        var bot = bot(owner, id, true, true); String token = "Bot " + bot.path("token").asText();
        assertThat(bots.findById(bot.path("id").asText()).orElseThrow().getTokenHash()).doesNotContain("scb_");
        mvc.perform(get("/api/bot-api/channels").header("Authorization", owner.auth())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users/me").header("Authorization", token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/direct-messages").header("Authorization", token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/bot-api/channels").header("Authorization", token)).andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1));
        var response = postJson("/api/bot-api/channels/" + channel + "/messages", token, Map.of("content", "Pong!"));
        assertThat(response.path("senderBot").asBoolean()).isTrue(); assertThat(response.path("senderEmail").asText()).startsWith("bot_");
        mvc.perform(get("/api/channels/{id}/messages", channel).header("Authorization", owner.auth())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].senderBot").value(true)).andExpect(jsonPath("$.data[0].content").value("Pong!"));
        long otherChannel = other.path("channels").get(0).path("id").asLong();
        mvc.perform(get("/api/bot-api/channels/{id}/messages", otherChannel).header("Authorization", token)).andExpect(status().isForbidden());
        mvc.perform(post("/api/bot-api/channels/{id}/messages", otherChannel).header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"blocked\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/servers/{id}/bots", id).header("Authorization", owner.auth())).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].token").doesNotExist());
    }
    @Test void permissionsRotationRevocationAndRemovalApplyImmediately() throws Exception {
        var owner = account(); var s = server(owner); long id = s.path("id").asLong(), channel = s.path("channels").get(0).path("id").asLong();
        var bot = bot(owner, id, false, true); String botId = bot.path("id").asText(), token = "Bot " + bot.path("token").asText();
        mvc.perform(get("/api/bot-api/channels/{id}/messages", channel).header("Authorization", token)).andExpect(status().isForbidden());
        postJson("/api/servers/" + id + "/bots/install", owner.auth(), Map.of("botId", botId, "readMessages", true, "sendMessages", false));
        mvc.perform(get("/api/bot-api/channels/{id}/messages", channel).header("Authorization", token)).andExpect(status().isOk());
        mvc.perform(post("/api/bot-api/channels/{id}/messages", channel).header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"blocked\"}")).andExpect(status().isForbidden());
        String base = "/api/servers/" + id + "/bots/" + botId;
        var rotated = postJson(base + "/token", owner.auth(), Map.of()); String next = "Bot " + rotated.path("token").asText();
        mvc.perform(get("/api/bot-api/channels").header("Authorization", token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/bot-api/channels").header("Authorization", next)).andExpect(status().isOk());
        mvc.perform(delete(base).header("Authorization", owner.auth())).andExpect(status().isOk());
        mvc.perform(get("/api/bot-api/channels/{id}/messages", channel).header("Authorization", next)).andExpect(status().isForbidden());
        postJson("/api/servers/" + id + "/bots/install", owner.auth(), Map.of("botId", botId, "readMessages", true, "sendMessages", true));
        mvc.perform(delete(base + "/token").header("Authorization", owner.auth())).andExpect(status().isOk());
        mvc.perform(get("/api/bot-api/channels").header("Authorization", next)).andExpect(status().isUnauthorized());
    }
    @Test void anotherAdminCanInstallButCannotRotateCreatorsToken() throws Exception {
        var owner = account(); var other = account(); long id = server(owner).path("id").asLong(), second = server(other).path("id").asLong();
        var bot = bot(owner, id, true, true); String botId = bot.path("id").asText();
        postJson("/api/servers/" + second + "/bots/install", other.auth(), Map.of("botId", botId, "readMessages", true, "sendMessages", false));
        mvc.perform(post("/api/servers/{id}/bots/{bot}/token", second, botId).header("Authorization", other.auth())).andExpect(status().isForbidden());
        mvc.perform(post("/api/servers/{id}/bots", id).header("Authorization", other.auth()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"blocked\",\"sendMessages\":true}")).andExpect(status().isForbidden());
    }
}
