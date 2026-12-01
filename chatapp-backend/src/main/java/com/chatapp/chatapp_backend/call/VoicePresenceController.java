package com.chatapp.chatapp_backend.call;

import com.chatapp.chatapp_backend.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/servers/{id}/voice-presence")
@RequiredArgsConstructor
public class VoicePresenceController {
    private final VoiceRoomService rooms;

    @GetMapping
    public ApiResponse<List<VoiceRoomService.Presence>> current(@PathVariable Long id,Authentication auth) {
        return ApiResponse.success(rooms.presence(id,auth.getName()));
    }
}
