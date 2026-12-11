package com.chatapp.chatapp_backend.entity;
import jakarta.persistence.*;
import lombok.Data;
@Entity @Table(name="server_roles") @Data
public class ServerRole {
    @Id private String id;
    @Column(nullable=false) private Long serverId;
    @Column(nullable=false, length=64) private String name;
    @Column(nullable=false, length=7) private String color = "#a969cf";
    @Column(nullable=false) private int position;
    @Column(nullable=false, length=512) private String permissions = "";
}
