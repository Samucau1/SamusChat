package com.chatapp.chatapp_backend.service;
import com.chatapp.chatapp_backend.entity.ServerAudit;
import com.chatapp.chatapp_backend.repository.ServerAuditRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.Instant;
@Service @RequiredArgsConstructor
public class ServerAuditService {
    private final ServerAuditRepository entries;
    public void record(Long serverId,String actor,String action,String target,String detail) {
        var entry=new ServerAudit(); entry.setServerId(serverId); entry.setActorEmail(actor); entry.setAction(action);
        entry.setTarget(target); entry.setDetail(detail); entry.setCreatedAt(Instant.now()); entries.save(entry);
    }
}
