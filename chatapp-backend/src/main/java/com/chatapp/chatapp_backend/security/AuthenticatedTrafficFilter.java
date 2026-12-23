package com.chatapp.chatapp_backend.security;

import com.chatapp.chatapp_backend.config.RateLimitConfig;
import com.chatapp.chatapp_backend.exception.ApiErrorWriter;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;

/** Account quotas run only after JWT verification; the perimeter IP quota remains. */
@Component @RequiredArgsConstructor
public class AuthenticatedTrafficFilter extends OncePerRequestFilter {
    private final RateLimitConfig limits;
    private final ApiErrorWriter errors;
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        String path = request.getRequestURI();
        if (auth == null || !auth.isAuthenticated() || path.startsWith("/actuator/") || path.startsWith("/api/auth")) { chain.doFilter(request,response); return; }
        String key = "account:" + auth.getName();
        var bucket = path.startsWith("/api/calls") ? limits.resolveCallBucket(key)
            : path.matches("/api/channels/[0-9]+/call(?:/.*)?") ? limits.resolveRoomBucket(key) : limits.resolveBucket(key);
        var probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) { response.setHeader("X-Rate-Limit-Remaining", String.valueOf(probe.getRemainingTokens())); chain.doFilter(request,response); return; }
        long seconds = Math.max(1, (probe.getNanosToWaitForRefill()+999_999_999)/1_000_000_000);
        response.setHeader("Retry-After", String.valueOf(seconds));
        response.setHeader("X-Rate-Limit-Retry-After", String.valueOf(seconds));
        errors.write(response,429,"Muitas requisicoes. Tente novamente em " + seconds + " segundos.");
    }
}
