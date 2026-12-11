package com.chatapp.chatapp_backend.service;

import com.chatapp.chatapp_backend.entity.*;
import com.chatapp.chatapp_backend.repository.*;
import com.chatapp.chatapp_backend.mapper.MessageMapper;
import com.chatapp.chatapp_backend.dto.MessageResponse;
import com.chatapp.chatapp_backend.config.RateLimitConfig;
import com.chatapp.chatapp_backend.websocket.MessageCreatedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import java.time.Instant;
import java.util.*;

@Service @RequiredArgsConstructor
public class BotService {
    private final BotApplicationRepository bots;
    private final BotInstallationRepository installations;
    private final ServerRepository servers;
    private final UserRepository users;
    private final ChannelRepository channels;
    private final MessageRepository messages;
    private final MessageMapper mapper;
    private final PermissionService permissions;
    private final RateLimitConfig limits;
    private final ApplicationEventPublisher events;
    public record Options(String name, boolean readMessages, boolean sendMessages) {}
    public record Install(String botId, boolean readMessages, boolean sendMessages) {}
    public record View(String id, String name, boolean owner, boolean enabled, boolean readMessages, boolean sendMessages, String token) {}
    public record ChannelView(Long id, Long serverId, String name) {}
    private View view(BotInstallation install, String email, String token) {
        var bot = install.getBot();
        return new View(bot.getId(), bot.getName(), bot.getOwnerEmail().equals(email), bot.getTokenHash() != null,
                install.isReadMessages(), install.isSendMessages(), token);
    }
    private void scopes(boolean read, boolean send) {
        if (!read && !send) throw new IllegalArgumentException("Escolha ao menos uma permissão para o bot.");
    }
    @Transactional
    public View create(String email, Long serverId, Options options) {
        permissions.require(serverId,email,"MANAGE_BOTS"); scopes(options.readMessages(), options.sendMessages());
        if (options.name() == null || options.name().isBlank() || options.name().strip().length() > 64)
            throw new IllegalArgumentException("Use um nome de 1 a 64 caracteres.");
        users.lockedByEmail(email).orElseThrow();
        var bot = new BotApplication(); bot.setId(UUID.randomUUID().toString()); bot.setName(options.name().strip());
        bot.setOwnerEmail(email); bot.setCreatedAt(Instant.now());
        String token = "scb_" + IntegrationTokens.create(); bot.setTokenHash(IntegrationTokens.hash(token)); bots.save(bot);
        return installLocked(email, serverId, bot, options.readMessages(), options.sendMessages(), token);
    }
    @Transactional
    public View install(String email, Long serverId, Install options) {
        permissions.require(serverId,email,"MANAGE_BOTS"); scopes(options.readMessages(), options.sendMessages());
        var bot = bots.locked(options.botId()).orElseThrow(() -> new IllegalArgumentException("Bot não encontrado."));
        return installLocked(email, serverId, bot, options.readMessages(), options.sendMessages(), null);
    }
    private View installLocked(String email, Long serverId, BotApplication bot, boolean read, boolean send, String token) {
        var server = servers.locked(serverId).orElseThrow();
        var install = installations.findByBotIdAndServerId(bot.getId(), serverId).orElseGet(BotInstallation::new);
        if (install.getId() == null) {
            if (installations.findByServerId(serverId).size() >= 10) throw new IllegalArgumentException("Limite de 10 bots por servidor.");
            install.setBot(bot); install.setServer(server); install.setCreatedAt(Instant.now());
        }
        install.setReadMessages(read); install.setSendMessages(send); installations.save(install);
        return view(install, email, token);
    }
    @Transactional(readOnly = true)
    public List<View> list(String email, Long serverId) {
        permissions.require(serverId,email,"MANAGE_BOTS");
        return installations.findByServerId(serverId).stream().map(i -> view(i, email, null)).toList();
    }
    @Transactional
    public View credential(String email, Long serverId, String botId, boolean revoke) {
        permissions.require(serverId,email,"MANAGE_BOTS");
        var bot = bots.locked(botId).orElseThrow(() -> new IllegalArgumentException("Bot não encontrado."));
        if (!bot.getOwnerEmail().equals(email)) throw new AccessDeniedException("Somente o criador pode gerenciar o token.");
        var install = installations.findByBotIdAndServerId(botId, serverId).orElseThrow(() -> new IllegalArgumentException("Bot não instalado."));
        String token = revoke ? null : "scb_" + IntegrationTokens.create();
        bot.setTokenHash(token == null ? null : IntegrationTokens.hash(token));
        return view(install, email, token);
    }
    @Transactional
    public void uninstall(String email, Long serverId, String botId) {
        permissions.require(serverId,email,"MANAGE_BOTS"); bots.locked(botId).orElseThrow(() -> new IllegalArgumentException("Bot não encontrado."));
        installations.findByBotIdAndServerId(botId, serverId).ifPresent(installations::delete);
    }
    private BotApplication authenticate(String authorization, boolean write) {
        if (authorization == null || !authorization.matches("Bot scb_[A-Za-z0-9_-]{43}")) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var bot = bots.lockedByHash(IntegrationTokens.hash(authorization.substring(4)))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!limits.resolveBotBucket(bot.getId(), write).tryConsume(1)) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        return bot;
    }
    private Channel channel(BotApplication bot, Long channelId, boolean write) {
        var channel = channels.findById(channelId).orElseThrow(() -> new AccessDeniedException("Canal indisponível."));
        var install = installations.findByBotIdAndServerId(bot.getId(), channel.getServer().getId())
                .orElseThrow(() -> new AccessDeniedException("Bot não instalado neste servidor."));
        if (!"TEXT".equals(channel.getType()) || channel.isPrivateChannel() || write && channel.isArchived() || (write ? !install.isSendMessages() : !install.isReadMessages()))
            throw new AccessDeniedException("Permissão do bot insuficiente.");
        return channel;
    }
    @Transactional
    public List<ChannelView> channels(String authorization) {
        var bot = authenticate(authorization, false);
        return installations.findByBotId(bot.getId()).stream().flatMap(i -> channels.findByServerId(i.getServer().getId()).stream())
                .filter(c -> "TEXT".equals(c.getType()) && !c.isPrivateChannel()).map(c -> new ChannelView(c.getId(), c.getServer().getId(), c.getName())).toList();
    }
    @Transactional
    public List<MessageResponse> messages(String authorization, Long channelId, long afterId) {
        var bot = authenticate(authorization, false); channel(bot, channelId, false);
        if (afterId < 0) throw new IllegalArgumentException("Cursor inválido.");
        // Use consistent ID ordering for the first page and subsequent cursor pages.
        return mapper.toResponses(messages.findByChannelIdAndIdGreaterThanOrderByIdAsc(channelId, afterId, PageRequest.of(0, 100)));
    }
    @Transactional
    public MessageResponse send(String authorization, Long channelId, String content) {
        var bot = authenticate(authorization, true); var channel = channel(bot, channelId, true);
        if (content == null || content.isBlank() || content.length() > 2000) throw new IllegalArgumentException("Use uma mensagem de 1 a 2000 caracteres.");
        var message = new Message(); message.setChannel(channel); message.setContent(content.strip());
        message.setSenderEmail("bot_" + bot.getId()); message.setSenderUsername(bot.getName()); message.setSenderBot(true);
        messages.save(message); var response = mapper.toResponse(message);
        events.publishEvent(new MessageCreatedEvent(response)); return response;
    }
}
