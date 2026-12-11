package com.chatapp.chatapp_backend.controller;

import com.chatapp.chatapp_backend.dto.*;
import com.chatapp.chatapp_backend.service.BotService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequiredArgsConstructor
public class BotController {
    private final BotService bots;
    @GetMapping("/api/servers/{serverId}/bots")
    public ApiResponse<List<BotService.View>> list(Authentication auth, @PathVariable Long serverId) { return ApiResponse.success(bots.list(auth.getName(), serverId)); }
    @PostMapping("/api/servers/{serverId}/bots")
    public ApiResponse<BotService.View> create(Authentication auth, @PathVariable Long serverId, @RequestBody BotService.Options options) { return ApiResponse.success(bots.create(auth.getName(), serverId, options)); }
    @PostMapping("/api/servers/{serverId}/bots/install")
    public ApiResponse<BotService.View> install(Authentication auth, @PathVariable Long serverId, @RequestBody BotService.Install options) { return ApiResponse.success(bots.install(auth.getName(), serverId, options)); }
    @PostMapping("/api/servers/{serverId}/bots/{id}/token")
    public ApiResponse<BotService.View> rotate(Authentication auth, @PathVariable Long serverId, @PathVariable String id) { return ApiResponse.success(bots.credential(auth.getName(), serverId, id, false)); }
    @DeleteMapping("/api/servers/{serverId}/bots/{id}/token")
    public ApiResponse<BotService.View> revoke(Authentication auth, @PathVariable Long serverId, @PathVariable String id) { return ApiResponse.success(bots.credential(auth.getName(), serverId, id, true)); }
    @DeleteMapping("/api/servers/{serverId}/bots/{id}")
    public ApiResponse<Void> uninstall(Authentication auth, @PathVariable Long serverId, @PathVariable String id) { bots.uninstall(auth.getName(), serverId, id); return ApiResponse.success(null); }
    @GetMapping("/api/bot-api/channels")
    public ApiResponse<List<BotService.ChannelView>> channels(@RequestHeader(value = "Authorization", required = false) String token) { return ApiResponse.success(bots.channels(token)); }
    @GetMapping("/api/bot-api/channels/{id}/messages")
    public ApiResponse<List<MessageResponse>> messages(@RequestHeader(value = "Authorization", required = false) String token, @PathVariable Long id, @RequestParam(defaultValue = "0") long afterId) { return ApiResponse.success(bots.messages(token, id, afterId)); }
    @PostMapping("/api/bot-api/channels/{id}/messages")
    public ApiResponse<MessageResponse> send(@RequestHeader(value = "Authorization", required = false) String token, @PathVariable Long id, @RequestBody MessageRequest request) { return ApiResponse.success(bots.send(token, id, request.getContent())); }
}
