package com.chatapp.chatapp_backend.service;

import com.chatapp.chatapp_backend.entity.*;
import com.chatapp.chatapp_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class ServerInviteService {
    private final ServerInviteRepository invites;
    private final ServerRepository servers;
    private final ServerMemberRepository members;
    private final UserRepository users;
    private final PermissionService permissions;
    public record Options(int hours, int maxUses) {}
    public record View(String id, Long serverId, String serverName, String description, String iconUrl,
                       Instant expiresAt, int maxUses, int uses, boolean revoked, boolean member, String token) {}
    private View view(ServerInvite invite, String email, String token) {
        var server = invite.getServer();
        return new View(invite.getId(), server.getId(), server.getName(), server.getDescription(), server.getIconUrl(),
                invite.getExpiresAt(), invite.getMaxUses(), invite.getUses(), invite.isRevoked(),
                members.existsByServerIdAndUserEmail(server.getId(), email), token);
    }
    private String hash(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) throw unavailable();
        return IntegrationTokens.hash(token);
    }
    private IllegalArgumentException unavailable() { return new IllegalArgumentException("Convite inválido, expirado ou esgotado. Peça um novo link."); }
    private void active(ServerInvite invite) {
        if (invite.isRevoked() || !invite.getExpiresAt().isAfter(Instant.now()) || invite.getUses() >= invite.getMaxUses()) throw unavailable();
    }
    @Transactional
    public View create(String email, Long serverId, Options options) {
        permissions.require(serverId, email, "INVITE_MEMBERS");
        if (options.hours() < 1 || options.hours() > 168 || options.maxUses() < 1 || options.maxUses() > 100)
            throw new IllegalArgumentException("Use validade de 1 a 168 horas e limite de 1 a 100 entradas.");
        var server = servers.locked(serverId).orElseThrow();
        // Serialize creation for this server and bound active links, including concurrent requests.
        long active = invites.findByServerIdOrderByCreatedAtDesc(serverId).stream()
                .filter(i -> !i.isRevoked() && i.getExpiresAt().isAfter(Instant.now()) && i.getUses() < i.getMaxUses()).count();
        if (active >= 20) throw new IllegalArgumentException("Revogue um dos 20 convites ativos antes de criar outro.");
        String token = IntegrationTokens.create(); var invite = new ServerInvite();
        invite.setId(UUID.randomUUID().toString()); invite.setTokenHash(IntegrationTokens.hash(token));
        invite.setServer(server); invite.setCreatedBy(email); invite.setCreatedAt(Instant.now());
        invite.setExpiresAt(Instant.now().plus(Duration.ofHours(options.hours()))); invite.setMaxUses(options.maxUses());
        invites.save(invite); return view(invite, email, token);
    }
    @Transactional(readOnly = true)
    public List<View> list(String email, Long serverId) {
        permissions.require(serverId,email,"INVITE_MEMBERS");
        return invites.findByServerIdOrderByCreatedAtDesc(serverId).stream().map(i -> view(i, email, null)).toList();
    }
    @Transactional(readOnly = true)
    public View preview(String email, String token) {
        var invite = invites.findByTokenHash(hash(token)).orElseThrow(this::unavailable);
        permissions.requireNotBanned(invite.getServer().getId(),email);
        active(invite); return view(invite, email, null);
    }
    @Transactional
    public View join(String email, String token) {
        // Account lock prevents duplicate membership through different links in parallel.
        users.lockedByEmail(email).orElseThrow();
        var invite = invites.lockedByHash(hash(token)).orElseThrow(this::unavailable);
        permissions.requireNotBanned(invite.getServer().getId(),email);
        active(invite);
        if (!members.existsByServerIdAndUserEmail(invite.getServer().getId(), email)) {
            var lockedServer = servers.locked(invite.getServer().getId()).orElseThrow();
            WorkSpaceService.requireSeat(lockedServer, members);
            var member = new ServerMember(); member.setUserEmail(email); member.setServer(invite.getServer()); member.setRole("USER");
            members.saveAndFlush(member); invite.setUses(invite.getUses() + 1);
        }
        return view(invite, email, null);
    }
    @Transactional
    public void revoke(String email, Long serverId, String id) {
        permissions.require(serverId,email,"INVITE_MEMBERS");
        var invite = invites.findById(id).filter(i -> i.getServer().getId().equals(serverId)).orElseThrow(this::unavailable);
        // Lock the same row as join, so revocation is effective when this transaction completes.
        invite = invites.lockedByHash(invite.getTokenHash()).orElseThrow(this::unavailable);
        invite.setRevoked(true);
    }
}
