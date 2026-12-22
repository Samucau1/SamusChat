package com.chatapp.chatapp_backend.config;
import com.chatapp.chatapp_backend.service.WorkSpaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Only an explicitly configured existing owner receives a pilot. Never creates login accounts. */
@Component @Profile("!local-pilot") @ConditionalOnProperty(name="app.work.test-teams-enabled",havingValue="true")
@RequiredArgsConstructor
public class PilotTeamSeed implements CommandLineRunner {
    private final WorkSpaceService work;
    public void run(String... args) { work.seedConfiguredOwners(); }
}
