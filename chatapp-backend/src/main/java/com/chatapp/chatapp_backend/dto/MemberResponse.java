package com.chatapp.chatapp_backend.dto;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class MemberResponse {
    private Long id;
    private String userEmail;
    private String username;
    private String avatarUrl;
    private String role;
    private String customRoleId;
    private java.time.Instant mutedUntil;
    private LocalDateTime joinedAt;
}
