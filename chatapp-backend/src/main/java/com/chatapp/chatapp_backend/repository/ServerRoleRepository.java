package com.chatapp.chatapp_backend.repository;
import com.chatapp.chatapp_backend.entity.ServerRole;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface ServerRoleRepository extends JpaRepository<ServerRole,String> {
    List<ServerRole> findByServerIdOrderByPositionDescNameAsc(Long serverId);
}
