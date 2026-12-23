package com.chatapp.chatapp_backend.config;
import com.chatapp.chatapp_backend.entity.User;
import com.chatapp.chatapp_backend.dto.ServerRequest;
import com.chatapp.chatapp_backend.repository.*;
import com.chatapp.chatapp_backend.service.WorkSpaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Explicitly activated local environment; never runs on Render/prod. Idempotent seed. */
@Component @Profile("local-pilot") @RequiredArgsConstructor
public class LocalPilotSeed implements CommandLineRunner {
    private final UserRepository users;
    private final ServerRepository servers;
    private final PasswordEncoder passwords;
    private final WorkSpaceService work;
    @Value("${app.pilot.password}") private String password;
    @Override @Transactional public void run(String... args) {
        String email="pilot@samuschat.test";
        if (password.length()<15) throw new IllegalArgumentException("A senha local deve ter pelo menos 15 caracteres.");
        if (!users.existsByEmail(email)) {
            var user=new User();user.setEmail(email);user.setUsername("SamusPilot");user.setPassword(passwords.encode(password));users.saveAndFlush(user);
        }
        if (servers.findByOwnerEmail(email).stream().noneMatch(s->"WORK".equals(s.getSpaceType()))) {
            var request=new ServerRequest();request.setName("Equipe de teste SamusChat");request.setDescription("Piloto local — 10 licenças Premium de teste, incluindo o dono.");work.createTestTeam(email,request);
        }
    }
}
