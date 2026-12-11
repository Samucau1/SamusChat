package com.chatapp.chatapp_backend.service;

import com.chatapp.chatapp_backend.entity.*;
import com.chatapp.chatapp_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class PermissionService {
    public static final Set<String> ALL = Set.of("READ_CHANNEL", "SEND_MESSAGES", "JOIN_VOICE", "STREAM", "INVITE_MEMBERS", "MANAGE_CHANNELS", "MANAGE_ROLES", "MODERATE_MEMBERS", "MANAGE_SERVER", "MANAGE_BOTS", "VIEW_AUDIT");
    private final ServerMemberRepository serverMemberRepository;
    private final ServerRepository servers;
    private final ServerRoleRepository roles;
    private final ServerBanRepository bans;
    private final ChannelRepository channels;
    private final MessageRepository messages;
    public String getRole(Long id,String email) { return serverMemberRepository.findByServerIdAndUserEmail(id,email).map(ServerMember::getRole).orElse(null); }
    public boolean isMember(Long id,String email) { return serverMemberRepository.existsByServerIdAndUserEmail(id,email) && !bans.existsByServerIdAndUserEmail(id,email); }
    public boolean isAdmin(Long id,String email) { return isMember(id,email) && "ADMIN".equals(getRole(id,email)); }
    public boolean owner(Long id,String email) { return servers.findById(id).map(s->s.getOwnerEmail().equals(email)).orElse(false); }
    public Set<String> effective(Long id,String email) {
        if (!isMember(id,email)) return Set.of();
        var member = serverMemberRepository.findByServerIdAndUserEmail(id,email).orElseThrow();
        if ("ADMIN".equals(member.getRole()) || owner(id,email)) return ALL;
        var result = new HashSet<>(Set.of("READ_CHANNEL","SEND_MESSAGES","JOIN_VOICE","STREAM"));
        if ("MOD".equals(member.getRole())) result.addAll(Set.of("MODERATE_MEMBERS","VIEW_AUDIT"));
        // A custom role replaces defaults, making read-only and no-stream roles possible.
        if (member.getCustomRoleId()!=null) roles.findById(member.getCustomRoleId()).filter(r->r.getServerId().equals(id)).ifPresent(r->{ result.clear(); result.addAll(csv(r.getPermissions())); });
        return result;
    }
    public static Set<String> csv(String value) { return value == null || value.isBlank() ? Set.of() : Set.copyOf(Arrays.asList(value.split(","))); }
    public boolean has(Long id,String email,String permission) { return effective(id,email).contains(permission); }
    public boolean isModOrAdmin(Long id,String email) { return has(id,email,"MODERATE_MEMBERS"); }
    public void require(Long id,String email,String permission) { if (!has(id,email,permission)) throw new AccessDeniedException("Permissão insuficiente: " + permission); }
    public void requireMember(Long id,String email) { if (!isMember(id,email)) throw new AccessDeniedException("Acesso negado"); }
    public void requireAdmin(Long id,String email) { if (!isAdmin(id,email)) throw new AccessDeniedException("Acesso negado"); }
    public void requireModOrAdmin(Long id,String email) { require(id,email,"MODERATE_MEMBERS"); }
    public void requireNotBanned(Long id,String email) { if (bans.existsByServerIdAndUserEmail(id,email)) throw new AccessDeniedException("Você foi banido deste servidor."); }
    public boolean canRead(Channel channel,String email) {
        Long id=channel.getServer().getId();
        if (!has(id,email,"READ_CHANNEL")) return false;
        if (!channel.isPrivateChannel() || isAdmin(id,email) || owner(id,email)) return true;
        var member=serverMemberRepository.findByServerIdAndUserEmail(id,email).orElseThrow(); var allowed=csv(channel.getAllowedRoles());
        return allowed.contains(member.getRole()) || member.getCustomRoleId()!=null && allowed.contains(member.getCustomRoleId());
    }
    public Channel read(Long channelId,String email) {
        var channel=channels.findById(channelId).orElseThrow(()->new AccessDeniedException("Canal indisponível"));
        if (!canRead(channel,email)) throw new AccessDeniedException("Canal indisponível"); return channel;
    }
    public void requireActive(Long serverId,String email) {
        requireMember(serverId,email);
        if (serverMemberRepository.findByServerIdAndUserEmail(serverId,email).map(ServerMember::getMutedUntil).filter(t->t.isAfter(Instant.now())).isPresent())
            throw new AccessDeniedException("Você está silenciado temporariamente neste servidor.");
    }
    public void write(Long channelId,String email,boolean consume) {
        var channel=read(channelId,email); Long id=channel.getServer().getId(); require(id,email,"SEND_MESSAGES"); requireActive(id,email);
        if (channel.isArchived() || !"TEXT".equals(channel.getType())) throw new AccessDeniedException("Este canal não aceita mensagens.");
        if (!consume) return;
        var member=serverMemberRepository.locked(id,email).orElseThrow(); Instant now=Instant.now();
        if (channel.getSlowModeSeconds()>0 && !isModOrAdmin(id,email) && !isAdmin(id,email)) {
            var previous=messages.findFirstByChannelIdAndSenderEmailOrderByIdDesc(channelId,email);
            if (previous.isPresent() && previous.get().getCreatedAt().plusSeconds(channel.getSlowModeSeconds()).isAfter(LocalDateTime.now()))
                throw new IllegalArgumentException("Modo lento ativo. Aguarde antes de enviar outra mensagem.");
        }
        if (channel.getServer().isAntiSpam() && !isModOrAdmin(id,email) && !isAdmin(id,email)) {
            if (member.getMessageWindowAt()==null || member.getMessageWindowAt().plusSeconds(10).isBefore(now)) { member.setMessageWindowAt(now); member.setMessageWindowCount(0); }
            if (member.getMessageWindowCount()>=5) throw new IllegalArgumentException("Proteção contra spam: aguarde alguns segundos.");
            member.setMessageWindowCount(member.getMessageWindowCount()+1);
        }
    }
    public void voice(Long channelId,String email) {
        var channel=read(channelId,email); require(channel.getServer().getId(),email,"JOIN_VOICE"); requireActive(channel.getServer().getId(),email);
        if (channel.isArchived()) throw new AccessDeniedException("Canal arquivado");
    }
    public int rank(Long serverId,String email) {
        if (owner(serverId,email)) return 2000;
        var member=serverMemberRepository.findByServerIdAndUserEmail(serverId,email).orElseThrow(()->new AccessDeniedException("Membro indisponível"));
        if ("ADMIN".equals(member.getRole())) return 1000;
        if ("MOD".equals(member.getRole())) return 100;
        return member.getCustomRoleId()==null ? 0 : roles.findById(member.getCustomRoleId()).filter(r->r.getServerId().equals(serverId)).map(ServerRole::getPosition).orElse(0);
    }
    public void manageTarget(Long id,String actor,String target) {
        if (actor.equals(target) || owner(id,target) || rank(id,actor)<=rank(id,target)) throw new AccessDeniedException("Você não pode gerenciar este membro.");
    }
}
