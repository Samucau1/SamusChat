package com.chatapp.chatapp_backend.repository;

import com.chatapp.chatapp_backend.entity.BotInstallation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface BotInstallationRepository extends JpaRepository<BotInstallation, Long> {
    Optional<BotInstallation> findByBotIdAndServerId(String botId, Long serverId);
    List<BotInstallation> findByServerId(Long serverId);
    List<BotInstallation> findByBotId(String botId);
}
