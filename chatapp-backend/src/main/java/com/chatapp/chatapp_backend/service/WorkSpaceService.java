package com.chatapp.chatapp_backend.service;
import com.chatapp.chatapp_backend.dto.*;
import com.chatapp.chatapp_backend.entity.Server;
import com.chatapp.chatapp_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;

/** Work uses the existing channel/member authorization, attachments and realtime boundaries.
 * Every work member occupies one named seat, including the owner. No global Premium flag. */
@Service @RequiredArgsConstructor
public class WorkSpaceService {
    private final ServerService service;
    private final ServerRepository servers;
    private final UserRepository users;
    private final com.chatapp.chatapp_backend.security.PublicIdentityService identities;
    @Value("${app.work.test-teams-enabled:false}") private boolean testTeamsEnabled;
    @Value("${app.work.test-team-owners:}") private String testTeamOwners;
    public boolean enabled() { return testTeamsEnabled; }
    public boolean enabledFor(String email) {
        if (!testTeamsEnabled) return false;
        return java.util.Arrays.stream(testTeamOwners.split(",")).map(String::trim).filter(s->!s.isEmpty())
            .anyMatch(owner->owner.equals("*") || owner.equals(email) || owner.equals(identities.publicId(email)));
    }
    @Transactional
    public ServerResponse createTestTeam(String email, ServerRequest request) {
        if (!enabledFor(email)) throw new AccessDeniedException("A criação de equipes piloto não está habilitada para esta conta.");
        users.lockedByEmail(email).orElseThrow();
        // One pilot per owner, also when requests or application startups race.
        var existing=servers.findByOwnerEmail(email).stream().filter(s->"WORK".equals(s.getSpaceType()) && "TEST".equals(s.getPremiumPlan())).findFirst();
        if(existing.isPresent()) return service.getServer(email,existing.get().getId());
        var result = service.createServer(email, request);
        var server = servers.findById(result.getId()).orElseThrow();
        server.setSpaceType("WORK"); server.setPremiumPlan("TEST"); server.setPremiumSeatLimit(10);
        servers.saveAndFlush(server);
        return service.getServer(email, server.getId());
    }
    @Transactional public void seedConfiguredOwners() {
        if(!testTeamsEnabled) return;
        for(String owner:testTeamOwners.split(",")) {
            owner=owner.trim(); if(owner.isEmpty() || owner.equals("*")) continue;
            String email=owner.startsWith("usr_") ? identities.resolve(owner) : owner;
            if(users.findByEmail(email).isEmpty()) throw new IllegalArgumentException("Conta dona do piloto não encontrada.");
            var request=new ServerRequest(); request.setName("Equipe de teste SamusChat");
            request.setDescription("10 licenças Premium de teste, incluindo o dono. Sem cobrança.");
            createTestTeam(email,request);
        }
    }
    // Caller must hold the server row lock until membership has been committed.
    public static void requireSeat(Server server, ServerMemberRepository members) {
        if ("WORK".equals(server.getSpaceType()) && members.countByServerId(server.getId()) >= server.getPremiumSeatLimit())
            throw new IllegalArgumentException("As 10 licenças Premium de teste estão ocupadas. Remova um membro antes de convidar outro.");
    }
}
