package com.chatapp.chatapp_backend.repository;

import com.chatapp.chatapp_backend.entity.ServerInvite;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.*;

public interface ServerInviteRepository extends JpaRepository<ServerInvite, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ServerInvite i where i.tokenHash = :hash")
    Optional<ServerInvite> lockedByHash(@Param("hash") String hash);
    Optional<ServerInvite> findByTokenHash(String hash);
    List<ServerInvite> findByServerIdOrderByCreatedAtDesc(Long serverId);
}
