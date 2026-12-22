package com.chatapp.chatapp_backend.controller;
import com.chatapp.chatapp_backend.dto.*;
import com.chatapp.chatapp_backend.service.WorkSpaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequestMapping("/api/work-spaces") @RequiredArgsConstructor
public class WorkSpaceController {
    private final WorkSpaceService service;
    @GetMapping("/capabilities") public ApiResponse<Map<String,Boolean>> capabilities(Authentication auth) {
        return ApiResponse.success(Map.of("testTeamsEnabled",service.enabledFor(auth.getName())));
    }
    @PostMapping("/test-team") public ApiResponse<ServerResponse> create(Authentication auth, @RequestBody ServerRequest request) {
        return ApiResponse.success(service.createTestTeam(auth.getName(), request), "Equipe de teste criada; nenhuma cobrança foi ativada.");
    }
}
