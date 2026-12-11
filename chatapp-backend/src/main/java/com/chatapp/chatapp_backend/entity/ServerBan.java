package com.chatapp.chatapp_backend.entity;
import jakarta.persistence.*;
import lombok.Data;
import java.time.Instant;
@Entity @Table(name="server_bans", uniqueConstraints=@UniqueConstraint(columnNames={"server_id","user_email"})) @Data
public class ServerBan {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false) private Long serverId;
    @Column(nullable=false) private String userEmail;
    @Column(nullable=false, length=500) private String reason;
    @Column(nullable=false) private String actorEmail;
    @Column(nullable=false) private Instant createdAt;
}
