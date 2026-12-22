package com.chatapp.chatapp_backend.repository;

import com.chatapp.chatapp_backend.entity.ServerMember;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ServerMemberRepository extends JpaRepository<ServerMember, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select m from ServerMember m where m.server.id = :serverId and m.userEmail = :email")
    Optional<ServerMember> locked(@org.springframework.data.repository.query.Param("serverId") Long serverId, @org.springframework.data.repository.query.Param("email") String email);
    long countByServerId(Long serverId);
    List<ServerMember> findByServerId(Long serverId);
    List<ServerMember> findByUserEmail(String userEmail);
    Optional<ServerMember> findByServerIdAndUserEmail(Long serverId, String userEmail);
    boolean existsByServerIdAndUserEmail(Long serverId, String userEmail);
}
