package com.chatapp.chatapp_backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.Instant;

@Entity @Table(name = "bot_applications") @Data
public class BotApplication {
    @Id private String id;
    @Column(nullable = false, length = 64) private String name;
    @Column(nullable = false) private String ownerEmail;
    @Column(unique = true, length = 64) private String tokenHash;
    @Column(nullable = false) private Instant createdAt;
}
