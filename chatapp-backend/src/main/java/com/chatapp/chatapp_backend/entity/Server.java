package com.chatapp.chatapp_backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "servers")
@Data
public class Server {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable=false) @org.hibernate.annotations.ColumnDefault("'COMMUNITY'")
    private String spaceType = "COMMUNITY";
    @Column(nullable=false) @org.hibernate.annotations.ColumnDefault("0")
    private int premiumSeatLimit;
    private String premiumPlan;
    @Column(name = "invite_code", length = 3, unique = true)
    private String inviteCode;
    private String iconUrl;
    private String bannerUrl;
    private String backgroundUrl;
    private String accentColor;
    private Long welcomeChannelId;
    @Column(nullable=false) @org.hibernate.annotations.ColumnDefault("false") private boolean antiSpam;

    @Column(nullable = false)
    private String name;

    @Column
    private String description;

    // Dono do servidor — referencia o email do usuário
    @Column(nullable = false)
    private String ownerEmail;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    // Um servidor tem muitos canais
    @OneToMany(mappedBy = "server", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<Channel> channels;
}
