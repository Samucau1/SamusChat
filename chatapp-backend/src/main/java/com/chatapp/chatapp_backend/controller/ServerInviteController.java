package com.chatapp.chatapp_backend.controller;

import com.chatapp.chatapp_backend.dto.ApiResponse;
import com.chatapp.chatapp_backend.service.ServerInviteService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequiredArgsConstructor
public class ServerInviteController {
    private final ServerInviteService invites;
    @PostMapping("/api/servers/{serverId}/invites")
    public ApiResponse<ServerInviteService.View> create(Authentication auth, @PathVariable Long serverId, @RequestBody ServerInviteService.Options options) {
        return ApiResponse.success(invites.create(auth.getName(), serverId, options));
    }
    @GetMapping("/api/servers/{serverId}/invites")
    public ApiResponse<List<ServerInviteService.View>> list(Authentication auth, @PathVariable Long serverId) {
        return ApiResponse.success(invites.list(auth.getName(), serverId));
    }
    @DeleteMapping("/api/servers/{serverId}/invites/{id}")
    public ApiResponse<Void> revoke(Authentication auth, @PathVariable Long serverId, @PathVariable String id) {
        invites.revoke(auth.getName(), serverId, id); return ApiResponse.success(null);
    }
    public record Token(String token) {}
    @PostMapping("/api/server-invites/preview")
    public ApiResponse<ServerInviteService.View> preview(Authentication auth, @RequestBody Token request) {
        return ApiResponse.success(invites.preview(auth.getName(), request.token()));
    }
    @PostMapping("/api/server-invites/join")
    public ApiResponse<ServerInviteService.View> join(Authentication auth, @RequestBody Token request) {
        return ApiResponse.success(invites.join(auth.getName(), request.token()));
    }
}
