package com.chatapp.chatapp_backend.controller;

import org.springframework.web.bind.annotation.*;
import com.chatapp.chatapp_backend.dto.ApiResponse;
import java.util.Map;

/** Authenticated deployment identification, with no environment or secret disclosure. */
@RestController
public class BuildVersionController {
    @org.springframework.beans.factory.annotation.Value("${RENDER_GIT_COMMIT:local}")
    private String commit;
    @GetMapping("/api/version") public ApiResponse<Map<String,String>> version() {
        return ApiResponse.success(Map.of("version","1.6.1","recoveryReactionMs","1000","commit",commit,"schemaVersion","17"));
    }
}
