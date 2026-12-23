package com.chatapp.chatapp_backend.repository;
import com.chatapp.chatapp_backend.entity.ServerAudit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import java.util.List;
public interface ServerAuditRepository extends JpaRepository<ServerAudit,Long> {
    List<ServerAudit> findByServerIdOrderByIdDesc(Long serverId,Pageable page);
}
