package com.chatapp.chatapp_backend.dto;

import lombok.Builder;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class ServerResponse {
    private Long id;
    private String spaceType;
    private String premiumPlan;
    private int premiumSeatLimit;
    private int premiumSeatsUsed;
    private boolean premiumInThisSpace;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private String inviteCode;
    private String myRole;
    private java.util.Set<String> myPermissions;
    private java.time.Instant myMutedUntil;
    private Long welcomeChannelId;
    private boolean antiSpam;
    private String iconUrl;
    private String bannerUrl;
    private String backgroundUrl;
    private String accentColor;
    private String name;
    private String description;
    private String ownerEmail;
    private LocalDateTime createdAt;
    private List<ChannelResponse> channels;
}
