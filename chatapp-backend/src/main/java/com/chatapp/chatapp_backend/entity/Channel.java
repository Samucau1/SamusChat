package com.chatapp.chatapp_backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Entity
@Table(name = "channels")
@Data
public class Channel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    // Tipo do canal: TEXT ou VOICE
    @Column(nullable = false)
    private String type = "TEXT";
    @Column(nullable=false) @org.hibernate.annotations.ColumnDefault("0") private int position;
    @Column(nullable=false) @org.hibernate.annotations.ColumnDefault("false") private boolean archived;
    @Column(nullable=false) @org.hibernate.annotations.ColumnDefault("false") private boolean privateChannel;
    @Column(nullable=false, length=2000) @org.hibernate.annotations.ColumnDefault("''") private String allowedRoles = "";
    @Column(nullable=false) @org.hibernate.annotations.ColumnDefault("0") private int slowModeSeconds;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    // Muitos canais pertencem a um servidor
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "server_id", nullable = false)
    private Server server;
}
