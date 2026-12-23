package com.chatapp.chatapp_backend.dto;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

import java.time.LocalDateTime;

@Data
@Builder
@Jacksonized
public class MessageResponse {
    @Builder.Default
    private String type = "CHAT";
    private Long id;
    private LocalDateTime editedAt;
    private String content;
    private String senderEmail;
    private String senderUsername;
    private boolean senderBot;
    private String senderAvatarUrl;
    private Long channelId;
    private String attachmentUrl;
    private String attachmentType;
    private LocalDateTime createdAt;
}
