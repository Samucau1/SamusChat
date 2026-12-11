package com.chatapp.chatapp_backend.service;

import com.chatapp.chatapp_backend.dto.MemberResponse;
import com.chatapp.chatapp_backend.dto.UpdateRoleRequest;
import com.chatapp.chatapp_backend.entity.ServerMember;
import com.chatapp.chatapp_backend.entity.User;
import com.chatapp.chatapp_backend.repository.ServerMemberRepository;
import com.chatapp.chatapp_backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@org.springframework.transaction.annotation.Transactional
public class MemberService {

    private final ServerMemberRepository serverMemberRepository;
    private final UserRepository userRepository;
    private final PermissionService permissionService;
    private final com.chatapp.chatapp_backend.repository.ServerRepository servers;
    private final ServerAuditService audit;
    private final ServerAccessCleanup cleanup;

    // Lista todos os membros de um servidor
    public List<MemberResponse> getMembers(Long serverId, String requesterEmail) {
        permissionService.requireMember(serverId, requesterEmail);

        return serverMemberRepository.findByServerId(serverId)
                .stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    // Atualiza o cargo de um membro (apenas ADMIN pode)
    public MemberResponse updateRole(Long serverId, String requesterEmail,
                                     UpdateRoleRequest request) {
        permissionService.requireAdmin(serverId, requesterEmail);
        servers.locked(serverId).orElseThrow();
        permissionService.manageTarget(serverId,requesterEmail,request.getUserEmail());
        if("ADMIN".equals(request.getRole()) && !permissionService.owner(serverId,requesterEmail)) throw new org.springframework.security.access.AccessDeniedException("Somente o dono pode conceder administração.");

        // Valida o cargo informado
        if (!List.of("ADMIN", "MOD", "USER").contains(request.getRole())) {
            throw new RuntimeException("Cargo inválido. Use: ADMIN, MOD ou USER");
        }

        ServerMember member = serverMemberRepository
                .findByServerIdAndUserEmail(serverId, request.getUserEmail())
                .orElseThrow(() -> new RuntimeException("Membro não encontrado"));

        member.setRole(request.getRole());
        member.setCustomRoleId(null);
        serverMemberRepository.save(member);
        cleanup.member(serverId,request.getUserEmail());
        audit.record(serverId,requesterEmail,"BASE_ROLE",request.getUserEmail(),request.getRole());

        return toResponse(member);
    }

    // Remove um membro do servidor (ADMIN pode remover qualquer um, USER pode sair)
    public void removeMember(Long serverId, String requesterEmail, String targetEmail) {
        servers.locked(serverId).orElseThrow();
        if(permissionService.owner(serverId,targetEmail)) throw new IllegalArgumentException("O dono não pode sair ou ser removido do servidor.");

        // Usuário pode sair por conta própria
        if (requesterEmail.equals(targetEmail)) {
            ServerMember member = serverMemberRepository
                    .findByServerIdAndUserEmail(serverId, requesterEmail)
                    .orElseThrow(() -> new RuntimeException("Você não é membro"));
            serverMemberRepository.delete(member);
            cleanup.member(serverId,targetEmail);
            audit.record(serverId,requesterEmail,"MEMBER_LEFT",targetEmail,"Saída do servidor");
            return;
        }

        // Para remover outro usuário, precisa ser ADMIN
        permissionService.requireModOrAdmin(serverId, requesterEmail);
        permissionService.manageTarget(serverId,requesterEmail,targetEmail);

        ServerMember member = serverMemberRepository
                .findByServerIdAndUserEmail(serverId, targetEmail)
                .orElseThrow(() -> new RuntimeException("Membro não encontrado"));

        serverMemberRepository.delete(member);
        cleanup.member(serverId,targetEmail);
        audit.record(serverId,requesterEmail,"KICK",targetEmail,"Membro removido");
    }

    private MemberResponse toResponse(ServerMember member) {
        MemberResponse response = new MemberResponse();
        response.setId(member.getId());
        response.setUserEmail(member.getUserEmail());
        response.setRole(member.getRole());
        response.setCustomRoleId(member.getCustomRoleId());
        response.setMutedUntil(member.getMutedUntil());
        response.setJoinedAt(member.getJoinedAt());

        // Busca o username do usuário
        userRepository.findByEmail(member.getUserEmail())
                .ifPresent(u -> { response.setUsername(u.getUsername()); response.setAvatarUrl(u.getAvatarUrl()); });

        return response;
    }
}
