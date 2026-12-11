package com.chatapp.chatapp_backend.entity;
import jakarta.persistence.*;
import lombok.Data;
import java.time.Instant;
@Entity @Table(name="server_audit") @Data
public class ServerAudit {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false) private Long serverId;
    @Column(nullable=false) private String actorEmail;
    @Column(nullable=false, length=40) private String action;
    @Column(length=255) private String target;
    @Column(nullable=false, length=1000) private String detail;
    @Column(nullable=false) private Instant createdAt;
}
