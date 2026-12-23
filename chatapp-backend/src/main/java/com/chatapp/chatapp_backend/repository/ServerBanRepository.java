package com.chatapp.chatapp_backend.repository;
import com.chatapp.chatapp_backend.entity.ServerBan;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface ServerBanRepository extends JpaRepository<ServerBan,Long> {
    boolean existsByServerIdAndUserEmail(Long serverId,String userEmail);
    Optional<ServerBan> findByServerIdAndUserEmail(Long serverId,String userEmail);
    List<ServerBan> findByServerIdOrderByCreatedAtDesc(Long serverId);
}
