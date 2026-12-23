package com.chatapp.chatapp_backend.service;

import com.chatapp.chatapp_backend.entity.*;
import com.chatapp.chatapp_backend.repository.*;
import com.chatapp.chatapp_backend.dto.*;
import com.chatapp.chatapp_backend.mapper.ServerMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.data.domain.PageRequest;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class ServerManagementService {
    private final ServerRepository servers;
    private final ChannelRepository channels;
    private final ServerRoleRepository roles;
    private final ServerMemberRepository members;
    private final ServerBanRepository bans;
    private final ServerAuditRepository audit;
    private final PermissionService permissions;
    private final ServerAuditService history;
    private final ServerAccessCleanup cleanup;
    private final ServerMapper mapper;
    private final MemberService memberService;
    public record Settings(String name,String description,Long welcomeChannelId,boolean antiSpam) {}
    public record ChannelSettings(String name,int position,boolean archived,boolean privateChannel,List<String> allowedRoles,int slowModeSeconds) {}
    public record RoleSettings(String name,String color,int position,Set<String> permissions) {}
    public record RoleView(String id,String name,String color,int position,Set<String> permissions) {}
    public record Moderation(String action,String userEmail,String reason,int minutes) {}
    public record Overview(List<ChannelResponse> channels,List<RoleView> roles,List<MemberResponse> members,List<ServerBan> bans,List<ServerAudit> audit,Set<String> myPermissions) {}
    private Server lock(Long id) { return servers.locked(id).orElseThrow(()->new IllegalArgumentException("Servidor indisponível")); }
    private Channel channel(Long serverId,Long channelId) { return channels.findById(channelId).filter(c->c.getServer().getId().equals(serverId)).orElseThrow(()->new IllegalArgumentException("Canal indisponível")); }
    public RoleView roleView(ServerRole role) { return new RoleView(role.getId(),role.getName(),role.getColor(),role.getPosition(),PermissionService.csv(role.getPermissions())); }
    @Transactional(readOnly=true)
    public Overview overview(Long id,String email) {
        permissions.requireMember(id,email); var own=permissions.effective(id,email);
        if (Collections.disjoint(own,Set.of("MANAGE_SERVER","MANAGE_CHANNELS","MANAGE_ROLES","MODERATE_MEMBERS","VIEW_AUDIT"))) throw new AccessDeniedException("Acesso negado");
        var available=channels.findByServerId(id).stream().filter(c->own.contains("MANAGE_CHANNELS") || permissions.canRead(c,email))
            .sorted(Comparator.comparingInt(Channel::getPosition).thenComparing(Channel::getId)).map(mapper::toChannelResponse).toList();
        return new Overview(available,roles.findByServerIdOrderByPositionDescNameAsc(id).stream().map(this::roleView).toList(),memberService.getMembers(id,email),
            own.contains("MODERATE_MEMBERS")?bans.findByServerIdOrderByCreatedAtDesc(id):List.of(),own.contains("VIEW_AUDIT")?audit.findByServerIdOrderByIdDesc(id,PageRequest.of(0,100)):List.of(),own);
    }
    @Transactional
    public void settings(Long id,String email,Settings request) {
        var server=lock(id); permissions.require(id,email,"MANAGE_SERVER");
        if(request.name()==null || request.name().isBlank() || request.name().strip().length()>100 || request.description()!=null && request.description().length()>500)
            throw new IllegalArgumentException("Use nome de até 100 e descrição de até 500 caracteres.");
        if(request.welcomeChannelId()!=null) { var c=channel(id,request.welcomeChannelId()); if(c.isArchived() || c.isPrivateChannel() || !"TEXT".equals(c.getType())) throw new IllegalArgumentException("Escolha um canal de texto público e ativo para boas-vindas."); }
        server.setName(request.name().strip()); server.setDescription(request.description()); server.setWelcomeChannelId(request.welcomeChannelId()); server.setAntiSpam(request.antiSpam());
        history.record(id,email,"SERVER_UPDATED",id.toString(),"Configurações do servidor atualizadas");
    }
    @Transactional
    public ChannelResponse updateChannel(Long id,Long channelId,String email,ChannelSettings request) {
        var server=lock(id); permissions.require(id,email,"MANAGE_CHANNELS"); var c=channel(id,channelId);
        if(request.name()==null || request.name().isBlank() || request.name().strip().length()>100 || request.position()<0 || request.position()>10000 || request.slowModeSeconds()<0 || request.slowModeSeconds()>300)
            throw new IllegalArgumentException("Nome, posição ou modo lento inválido.");
        var allowed=new TreeSet<>(request.allowedRoles()==null?List.<String>of():request.allowedRoles());
        if(allowed.size()>30) throw new IllegalArgumentException("Limite de 30 cargos por canal");
        for(var role:allowed) if(!Set.of("ADMIN","MOD","USER").contains(role) && roles.findById(role).filter(r->r.getServerId().equals(id)).isEmpty()) throw new IllegalArgumentException("Cargo de outro servidor ou indisponível");
        boolean accessChanged=c.isArchived()!=request.archived() || c.isPrivateChannel()!=request.privateChannel() || !PermissionService.csv(c.getAllowedRoles()).equals(allowed);
        c.setName(request.name().strip()); c.setPosition(request.position()); c.setArchived(request.archived()); c.setPrivateChannel(request.privateChannel()); c.setAllowedRoles(String.join(",",allowed)); c.setSlowModeSeconds(request.slowModeSeconds());
        if(Objects.equals(server.getWelcomeChannelId(),channelId) && (c.isArchived() || c.isPrivateChannel())) server.setWelcomeChannelId(null);
        if(accessChanged) cleanup.channel(id,channelId);
        history.record(id,email,"CHANNEL_UPDATED",channelId.toString(),"Canal "+c.getName()+": "+(c.isArchived()?"arquivado":"ativo")+(c.isPrivateChannel()?", privado":", público"));
        return mapper.toChannelResponse(c);
    }
    @Transactional
    public RoleView saveRole(Long id,String roleId,String email,RoleSettings request) {
        lock(id); permissions.require(id,email,"MANAGE_ROLES");
        if(request.name()==null || request.name().isBlank() || request.name().strip().length()>64 || request.color()==null || !request.color().matches("#[0-9a-fA-F]{6}") || request.position()<1 || request.position()>99 || request.permissions()==null || !PermissionService.ALL.containsAll(request.permissions())) throw new IllegalArgumentException("Cargo inválido");
        if(request.position()>=permissions.rank(id,email) || !permissions.effective(id,email).containsAll(request.permissions())) throw new AccessDeniedException("Não é permitido conceder permissões ou hierarquia superiores às suas.");
        var role=roleId==null?new ServerRole():roles.findById(roleId).filter(r->r.getServerId().equals(id)).orElseThrow(()->new IllegalArgumentException("Cargo indisponível"));
        if(roleId!=null && role.getPosition()>=permissions.rank(id,email)) throw new AccessDeniedException("Hierarquia insuficiente");
        if(roleId==null) { if(roles.findByServerIdOrderByPositionDescNameAsc(id).size()>=30) throw new IllegalArgumentException("Limite de 30 cargos personalizados"); role.setId(UUID.randomUUID().toString()); role.setServerId(id); }
        role.setName(request.name().strip()); role.setColor(request.color()); role.setPosition(request.position()); role.setPermissions(String.join(",",new TreeSet<>(request.permissions()))); roles.save(role);
        for(var member:members.findByServerId(id)) if(role.getId().equals(member.getCustomRoleId())) cleanup.member(id,member.getUserEmail());
        history.record(id,email,"ROLE_SAVED",role.getId(),role.getName()); return roleView(role);
    }
    @Transactional
    public void deleteRole(Long id,String roleId,String email) {
        lock(id); permissions.require(id,email,"MANAGE_ROLES"); var role=roles.findById(roleId).filter(r->r.getServerId().equals(id)).orElseThrow();
        if(role.getPosition()>=permissions.rank(id,email)) throw new AccessDeniedException("Hierarquia insuficiente");
        if(members.findByServerId(id).stream().anyMatch(m->roleId.equals(m.getCustomRoleId())) || channels.findByServerId(id).stream().anyMatch(c->PermissionService.csv(c.getAllowedRoles()).contains(roleId))) throw new IllegalArgumentException("Remova este cargo dos membros e canais antes de excluí-lo.");
        roles.delete(role); history.record(id,email,"ROLE_DELETED",roleId,role.getName());
    }
    @Transactional
    public void assign(Long id,String email,String target,String roleId) {
        lock(id); permissions.require(id,email,"MANAGE_ROLES"); permissions.manageTarget(id,email,target);
        var member=members.locked(id,target).orElseThrow();
        if(roleId!=null && !roleId.isBlank()) { var role=roles.findById(roleId).filter(r->r.getServerId().equals(id)).orElseThrow(()->new IllegalArgumentException("Cargo indisponível")); if(role.getPosition()>=permissions.rank(id,email) || !permissions.effective(id,email).containsAll(PermissionService.csv(role.getPermissions()))) throw new AccessDeniedException("Hierarquia insuficiente"); member.setCustomRoleId(roleId); }
        else member.setCustomRoleId(null);
        cleanup.member(id,target); history.record(id,email,"MEMBER_ROLE",target,"Cargo personalizado atualizado");
    }
    @Transactional
    public void moderate(Long id,String email,Moderation request) {
        lock(id); permissions.require(id,email,"MODERATE_MEMBERS");
        if(request.reason()==null || request.reason().isBlank() || request.reason().length()>500) throw new IllegalArgumentException("Informe um motivo de até 500 caracteres");
        String target=request.userEmail();
        if("unban".equals(request.action())) { bans.findByServerIdAndUserEmail(id,target).ifPresent(bans::delete); history.record(id,email,"UNBAN",target,request.reason()); return; }
        permissions.manageTarget(id,email,target); var member=members.locked(id,target).orElseThrow(()->new IllegalArgumentException("Membro indisponível"));
        switch(request.action()) {
            case "kick" -> { cleanup.member(id,target); members.delete(member); }
            case "ban" -> { var ban=bans.findByServerIdAndUserEmail(id,target).orElseGet(ServerBan::new); ban.setServerId(id); ban.setUserEmail(target); ban.setActorEmail(email); ban.setReason(request.reason()); ban.setCreatedAt(Instant.now()); bans.save(ban); cleanup.member(id,target); members.delete(member); }
            case "timeout" -> { if(request.minutes()<1 || request.minutes()>40320) throw new IllegalArgumentException("Use de 1 minuto a 28 dias"); member.setMutedUntil(Instant.now().plusSeconds(request.minutes()*60L)); cleanup.member(id,target); }
            case "untimeout" -> member.setMutedUntil(null);
            default -> throw new IllegalArgumentException("Ação inválida");
        }
        history.record(id,email,request.action().toUpperCase(Locale.ROOT),target,request.reason());
    }
}
