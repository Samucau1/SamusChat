package com.chatapp.chatapp_backend;

import com.chatapp.chatapp_backend.dto.ServerRequest;
import com.chatapp.chatapp_backend.entity.*;
import com.chatapp.chatapp_backend.repository.*;
import com.chatapp.chatapp_backend.service.*;
import com.chatapp.chatapp_backend.security.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.work.test-teams-enabled=true","app.work.test-team-owners=*"}) @AutoConfigureMockMvc
class WorkSpacesTests {
    @Autowired WorkSpaceService work;
    @Autowired ServerService servers;
    @Autowired ServerInviteService invites;
    @Autowired MemberService members;
    @Autowired PermissionService permissions;
    @Autowired ServerMemberRepository memberships;
    @Autowired UserRepository users;
    @Autowired JwtUtil jwt;
    @Autowired MockMvc mvc;
    @Autowired DirectMessageRepository directMessages;

    String account() { var u=new User();u.setUsername("pilot"+UUID.randomUUID());u.setEmail(UUID.randomUUID()+"@example.test");u.setPassword("test-only-hash");return users.save(u).getEmail(); }
    ServerRequest request(String name) { var r=new ServerRequest();r.setName(name);return r; }

    @Test void workIsScopedAndRemovalPreservesPersonalIdentityAndOtherSpaces() throws Exception {
        String owner=account(), member=account(), outsider=account();
        var personal=new DirectMessage();personal.setSenderEmail(member);personal.setSenderUsername("Pessoal");personal.setRecipientEmail(owner);personal.setContent("Histórico pessoal preservado");
        long personalId=directMessages.save(personal).getId();
        var a=work.createTestTeam(owner,request("Equipe A"));
        var b=work.createTestTeam(outsider,request("Equipe B"));
        var community=servers.createServer(member,request("Comunidade existente"));
        assertThat(community.getSpaceType()).isEqualTo("COMMUNITY");
        assertThat(community.isPremiumInThisSpace()).isFalse();
        assertThat(a.getPremiumSeatLimit()).isEqualTo(10);
        assertThat(a.getPremiumSeatsUsed()).isEqualTo(1);
        assertThat(a.isPremiumInThisSpace()).isTrue();
        servers.joinServerByLegacyId(member,a.getId());
        long channel=a.getChannels().getFirst().getId();
        assertThat(permissions.canRead(permissions.read(channel,member),member)).isTrue();
        assertThatThrownBy(()->permissions.read(b.getChannels().getFirst().getId(),member)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        mvc.perform(get("/api/servers/"+a.getId()).header("Authorization","Bearer "+jwt.generateToken(outsider))).andExpect(status().isForbidden());
        mvc.perform(get("/api/channels/"+channel+"/messages").header("Authorization","Bearer "+jwt.generateToken(outsider))).andExpect(status().isForbidden());
        members.removeMember(a.getId(),owner,member);
        assertThatThrownBy(()->permissions.read(channel,member)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(users.findByEmail(member)).isPresent();
        assertThat(directMessages.findById(personalId)).isPresent();
        // A fresh login still sees the personal conversation; removed work channels remain forbidden.
        mvc.perform(get("/api/direct-messages").param("contact",owner).header("Authorization","Bearer "+jwt.generateToken(member)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].content").value("Histórico pessoal preservado"));
        mvc.perform(get("/api/channels/"+channel+"/messages").header("Authorization","Bearer "+jwt.generateToken(member))).andExpect(status().isForbidden());
        assertThat(servers.getServer(member,community.getId()).isPremiumInThisSpace()).isFalse();
        assertThat(servers.getServer(owner,a.getId()).getPremiumSeatsUsed()).isEqualTo(1);
        mvc.perform(get("/api/servers").header("Authorization","Bearer "+jwt.generateToken(member))).andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test void allInvitePathsShareTenSeatLimitAndReleasedSeatCanBeReused() throws Exception {
        String owner=account();var team=work.createTestTeam(owner,request("Dez licenças"));
        var link=invites.create(owner,team.getId(),new ServerInviteService.Options(24,100));
        String first=null;
        for(int i=0;i<9;i++) { String user=account();if(first==null)first=user;if(i%2==0)servers.joinServer(user,team.getInviteCode());else invites.join(user,link.token()); }
        String eleventh=account();
        assertThatThrownBy(()->servers.joinServerByLegacyId(eleventh,team.getId())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->servers.joinServer(eleventh,team.getInviteCode())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->invites.join(eleventh,link.token())).isInstanceOf(IllegalArgumentException.class);
        assertThat(memberships.countByServerId(team.getId())).isEqualTo(10);
        members.removeMember(team.getId(),owner,first);invites.join(eleventh,link.token());
        assertThat(memberships.countByServerId(team.getId())).isEqualTo(10);
        assertThatThrownBy(()->members.removeMember(team.getId(),owner,owner)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void concurrentLinksAndLegacyJoinCannotOversellLastSeat() throws Exception {
        String owner=account();var team=work.createTestTeam(owner,request("Concorrência"));
        for(int i=0;i<8;i++)servers.joinServerByLegacyId(account(),team.getId());
        var link=invites.create(owner,team.getId(),new ServerInviteService.Options(24,100));
        var ready=new CountDownLatch(2);var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        String a=account(),b=account();
        try {
            var one=pool.submit(()->attempt(ready,start,()->servers.joinServerByLegacyId(a,team.getId())));
            var two=pool.submit(()->attempt(ready,start,()->invites.join(b,link.token())));
            assertThat(ready.await(5,TimeUnit.SECONDS)).isTrue();start.countDown();
            assertThat((one.get(15,TimeUnit.SECONDS)?1:0)+(two.get(15,TimeUnit.SECONDS)?1:0)).isEqualTo(1);
            assertThat(memberships.countByServerId(team.getId())).isEqualTo(10);
        } finally { start.countDown();pool.shutdownNow(); }
    }
    boolean attempt(CountDownLatch ready,CountDownLatch start,Runnable action) throws Exception {
        ready.countDown();start.await();try{action.run();return true;}catch(IllegalArgumentException full){return false;}
    }
    @Test void endpointRequiresLoginAndReturnsExplicitTestEntitlement() throws Exception {
        mvc.perform(post("/api/work-spaces/test-team").contentType("application/json").content("{\"name\":\"Teste\"}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/work-spaces/test-team").header("Authorization","Bearer "+jwt.generateToken(account())).contentType("application/json").content("{\"name\":\"Equipe API\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.spaceType").value("WORK"))
            .andExpect(jsonPath("$.data.premiumPlan").value("TEST")).andExpect(jsonPath("$.data.premiumSeatLimit").value(10));
    }
    @Test void creatingPilotAgainKeepsTheExistingTeamAndDoesNotConsumeAnotherSeat() {
        String owner=account();var first=work.createTestTeam(owner,request("Equipe única"));
        var second=work.createTestTeam(owner,request("Tentativa repetida"));
        assertThat(second.getId()).isEqualTo(first.getId());assertThat(second.getPremiumSeatsUsed()).isEqualTo(1);
    }
}
