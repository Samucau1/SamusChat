package com.chatapp.chatapp_backend;

import com.chatapp.chatapp_backend.entity.User;
import com.chatapp.chatapp_backend.repository.UserRepository;
import com.chatapp.chatapp_backend.security.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import java.util.UUID;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class DirectMessageTests {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired com.chatapp.chatapp_backend.repository.DirectMessageRepository messages;
    @Autowired JwtUtil jwt;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    @Autowired com.chatapp.chatapp_backend.controller.DirectMessageController controller;
    @org.springframework.boot.test.mock.mockito.SpyBean com.chatapp.chatapp_backend.websocket.DirectMessageBroadcaster broadcaster;

    @Test void rollbackNeverDeliversAndCommitDeliversOnceToEachParticipant() {
        String a = account(), b = account();
        var auth = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(a, null);
        var request = new com.chatapp.chatapp_backend.dto.MessageRequest(); request.setContent("transaction test");
        org.mockito.Mockito.clearInvocations(broadcaster);
        new org.springframework.transaction.support.TransactionTemplate(transactions).execute(status -> {
            controller.send(auth, b, request);
            org.mockito.Mockito.verify(broadcaster, org.mockito.Mockito.never()).deliver(org.mockito.ArgumentMatchers.any());
            status.setRollbackOnly(); return null;
        });
        org.mockito.Mockito.verify(broadcaster, org.mockito.Mockito.never()).deliver(org.mockito.ArgumentMatchers.any());
        controller.send(auth, b, request);
        org.mockito.Mockito.verify(broadcaster, org.mockito.Mockito.times(1)).deliver(org.mockito.ArgumentMatchers.any());
    }
    private String account() {
        var user = new User();
        user.setEmail(UUID.randomUUID()+"@test.com");
        user.setUsername(UUID.randomUUID().toString());
        user.setPassword("test-hash");
        return users.save(user).getEmail();
    }
    @Test void cursorRecoversMoreThanFiftyMessagesWithoutLeakingAnotherConversation() throws Exception {
        String a=account(), b=account(), c=account();
        var ids=new java.util.ArrayList<Long>();
        for(int i=0;i<120;i++) {
            var m=new com.chatapp.chatapp_backend.entity.DirectMessage();
            m.setSenderEmail(a);m.setSenderUsername("sender");m.setRecipientEmail(b);m.setContent("seq-"+i);
            ids.add(messages.save(m).getId());
        }
        var mapper=new com.fasterxml.jackson.databind.ObjectMapper(); long cursor=0;
        var recovered=new java.util.ArrayList<Long>();
        for(int page=0;page<3;page++) {
            var result=mvc.perform(get("/api/direct-messages").param("contact",a).param("afterId",Long.toString(cursor))
                .header("Authorization","Bearer "+jwt.generateToken(b))).andExpect(status().isOk()).andReturn();
            var data=mapper.readTree(result.getResponse().getContentAsString()).get("data");
            for(var row:data) { cursor=row.get("id").asLong(); recovered.add(cursor); }
        }
        org.assertj.core.api.Assertions.assertThat(recovered).containsExactlyElementsOf(ids);
        mvc.perform(get("/api/direct-messages").param("contact",a).param("afterId","0")
            .header("Authorization","Bearer "+jwt.generateToken(c))).andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
    }
    @Test void messagesArePersistedBidirectionalAndPrivate() throws Exception {
        String a = account(), b = account(), outsider = account();
        mvc.perform(post("/api/direct-messages").param("contact", b)
            .header("Authorization", "Bearer "+jwt.generateToken(a))
            .contentType("application/json").content("{\"content\":\"Olá!\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.senderEmail").value(org.hamcrest.Matchers.startsWith("usr_")));
        mvc.perform(get("/api/direct-messages").param("contact", a)
            .header("Authorization", "Bearer "+jwt.generateToken(b)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].content").value("Olá!"));
        mvc.perform(get("/api/direct-messages").param("contact", a)
            .header("Authorization", "Bearer "+jwt.generateToken(outsider)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(get("/api/direct-messages").param("contact", b)).andExpect(status().isUnauthorized());
    }
    @Test void onlyTheAuthorCanEditWithinTheOriginalConversation() throws Exception {
        String a = account(), b = account(), outsider = account();
        var auth = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(a, null);
        var body = new com.chatapp.chatapp_backend.dto.MessageRequest();
        body.setContent("original");
        long id = controller.send(auth, b, body).getData().getId();
        String path = "/api/direct-messages/"+id;
        for (String who : new String[]{b, outsider})
            mvc.perform(put(path).param("contact", a).header("Authorization", "Bearer "+jwt.generateToken(who))
                .contentType("application/json").content("{\"content\":\"update\"}")).andExpect(status().isForbidden());
        mvc.perform(put(path).param("contact", b).header("Authorization", "Bearer "+jwt.generateToken(a))
            .contentType("application/json").content("{\"content\":\"update\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.editedAt").isNotEmpty());
        mvc.perform(get("/api/direct-messages").param("contact", a).header("Authorization", "Bearer "+jwt.generateToken(b)))
            .andExpect(jsonPath("$.data[0].content").value("update")).andExpect(jsonPath("$.data.length()").value(1));
    }
    @Test void invalidMessagesAndMissingContactsAreRejected() throws Exception {
        String a = account(), b = account(), token = "Bearer "+jwt.generateToken(a);
        for (String text : new String[]{"", " ", "x".repeat(2001)}) {
            mvc.perform(post("/api/direct-messages").param("contact", b).header("Authorization", token)
                .contentType("application/json").content("{\"content\":\""+text+"\"}"))
                .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/direct-messages").param("contact", "missing@test.com").header("Authorization", token))
            .andExpect(status().isBadRequest());
    }
}
