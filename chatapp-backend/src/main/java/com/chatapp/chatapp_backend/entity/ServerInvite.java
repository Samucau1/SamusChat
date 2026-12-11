package com.chatapp.chatapp_backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.Instant;

@Entity @Table(name = "server_invites") @Data
public class ServerInvite {
    @Id private String id;
    @Column(nullable = false, unique = true, length = 64) private String tokenHash;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "server_id", nullable = false) private Server server;
    @Column(nullable = false) private String createdBy;
    @Column(nullable = false) private Instant createdAt;
    @Column(nullable = false) private Instant expiresAt;
    @Column(nullable = false) private int maxUses;
    @Column(nullable = false) private int uses;
    @Column(nullable = false) private boolean revoked;
}
