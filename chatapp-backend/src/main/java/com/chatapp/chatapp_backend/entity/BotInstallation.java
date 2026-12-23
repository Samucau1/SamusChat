package com.chatapp.chatapp_backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.Instant;

@Entity @Table(name = "bot_installations", uniqueConstraints = @UniqueConstraint(columnNames = {"bot_id", "server_id"})) @Data
public class BotInstallation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "bot_id", nullable = false) private BotApplication bot;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "server_id", nullable = false) private Server server;
    @Column(nullable = false) private boolean readMessages;
    @Column(nullable = false) private boolean sendMessages;
    @Column(nullable = false) private Instant createdAt;
}
