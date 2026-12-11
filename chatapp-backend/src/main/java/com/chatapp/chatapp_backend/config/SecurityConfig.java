package com.chatapp.chatapp_backend.config;

import com.chatapp.chatapp_backend.security.JwtFilter;
import com.chatapp.chatapp_backend.security.RateLimitFilter;
import com.chatapp.chatapp_backend.exception.ApiErrorWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtFilter jwtFilter;
    private final RateLimitFilter rateLimitFilter;
    private final com.chatapp.chatapp_backend.security.AuthenticatedTrafficFilter authenticatedTrafficFilter;
    private final ApiErrorWriter apiErrorWriter;
    private final com.chatapp.chatapp_backend.security.TransportSecurityFilter transportSecurityFilter;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                )
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, authException) ->
                                apiErrorWriter.write(response, 401, "Nao autorizado"))
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                apiErrorWriter.write(response, 403, "Acesso negado"))
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/logout", "/api/auth/session").authenticated()
                        .requestMatchers("/api/auth/**").permitAll()
                        // These endpoints authenticate a separate, scoped Bot credential in BotService.
                        .requestMatchers("/api/bot-api/**").permitAll()
                        .requestMatchers("/ws/**").permitAll()
                        .requestMatchers("/uploads/appearance/**").permitAll()
                        .requestMatchers("/actuator/info", "/actuator/metrics/**").denyAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .anyRequest().authenticated()
                )
                .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(transportSecurityFilter, RateLimitFilter.class)
                .addFilterAfter(jwtFilter, RateLimitFilter.class)
                .addFilterAfter(authenticatedTrafficFilter, JwtFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
