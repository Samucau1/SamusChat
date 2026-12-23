package com.chatapp.chatapp_backend.mapper;

import com.chatapp.chatapp_backend.dto.ChannelResponse;
import com.chatapp.chatapp_backend.dto.ServerResponse;
import com.chatapp.chatapp_backend.entity.Channel;
import com.chatapp.chatapp_backend.entity.Server;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

@Component
public class ServerMapper {

    public ServerResponse toResponse(Server server, List<Channel> channels) {
        if (server == null) {
            return null;
        }

        return ServerResponse.builder()
                .id(server.getId())
                .spaceType(server.getSpaceType()).premiumPlan(server.getPremiumPlan()).premiumSeatLimit(server.getPremiumSeatLimit())
                .iconUrl(server.getIconUrl())
                .bannerUrl(server.getBannerUrl())
                .backgroundUrl(server.getBackgroundUrl())
                .accentColor(server.getAccentColor())
                .name(server.getName())
                .welcomeChannelId(server.getWelcomeChannelId())
                .antiSpam(server.isAntiSpam())
                .description(server.getDescription())
                .ownerEmail(server.getOwnerEmail())
                .createdAt(server.getCreatedAt())
                .channels(channels.stream()
                        .map(this::toChannelResponse)
                        .collect(Collectors.toList()))
                .build();
    }

    public ChannelResponse toChannelResponse(Channel channel) {
        if (channel == null) {
            return null;
        }

        return ChannelResponse.builder()
                .id(channel.getId())
                .name(channel.getName())
                .type(channel.getType())
                .position(channel.getPosition()).archived(channel.isArchived()).privateChannel(channel.isPrivateChannel())
                .allowedRoles(com.chatapp.chatapp_backend.service.PermissionService.csv(channel.getAllowedRoles())).slowModeSeconds(channel.getSlowModeSeconds())
                .createdAt(channel.getCreatedAt())
                .build();
    }
}
