package com.chatapp.chatapp_backend.controller;
import com.chatapp.chatapp_backend.service.ServerManagementService;
import com.chatapp.chatapp_backend.dto.*;
import com.chatapp.chatapp_backend.security.PublicIdentityService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/servers/{id}/management") @RequiredArgsConstructor
public class ServerManagementController {
    private final ServerManagementService management;
    private final PublicIdentityService identities;
    public record Assignment(String userEmail,String roleId) {}
    @GetMapping public ApiResponse<ServerManagementService.Overview> overview(Authentication a,@PathVariable Long id) { return ApiResponse.success(management.overview(id,a.getName())); }
    @PutMapping public ApiResponse<Void> settings(Authentication a,@PathVariable Long id,@RequestBody ServerManagementService.Settings body) { management.settings(id,a.getName(),body); return ApiResponse.success(null); }
    @PutMapping("/channels/{channelId}") public ApiResponse<ChannelResponse> channel(Authentication a,@PathVariable Long id,@PathVariable Long channelId,@RequestBody ServerManagementService.ChannelSettings body) { return ApiResponse.success(management.updateChannel(id,channelId,a.getName(),body)); }
    @PostMapping("/roles") public ApiResponse<ServerManagementService.RoleView> createRole(Authentication a,@PathVariable Long id,@RequestBody ServerManagementService.RoleSettings body) { return ApiResponse.success(management.saveRole(id,null,a.getName(),body)); }
    @PutMapping("/roles/{roleId}") public ApiResponse<ServerManagementService.RoleView> role(Authentication a,@PathVariable Long id,@PathVariable String roleId,@RequestBody ServerManagementService.RoleSettings body) { return ApiResponse.success(management.saveRole(id,roleId,a.getName(),body)); }
    @DeleteMapping("/roles/{roleId}") public ApiResponse<Void> deleteRole(Authentication a,@PathVariable Long id,@PathVariable String roleId) { management.deleteRole(id,roleId,a.getName()); return ApiResponse.success(null); }
    @PutMapping("/assignment") public ApiResponse<Void> assign(Authentication a,@PathVariable Long id,@RequestBody Assignment body) { management.assign(id,a.getName(),identities.resolve(body.userEmail()),body.roleId()); return ApiResponse.success(null); }
    @PostMapping("/moderation") public ApiResponse<Void> moderate(Authentication a,@PathVariable Long id,@RequestBody ServerManagementService.Moderation body) { management.moderate(id,a.getName(),new ServerManagementService.Moderation(body.action(),identities.resolve(body.userEmail()),body.reason(),body.minutes())); return ApiResponse.success(null); }
}
