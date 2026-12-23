package com.chatapp.chatapp_backend.websocket;

import com.chatapp.chatapp_backend.call.VoicePresenceChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import java.util.Map;

@Component @RequiredArgsConstructor @Slf4j
public class VoicePresenceBroadcaster {
    public static final String REDIS_CHANNEL="chat:voice-presence";
    public static String destination(Long id) { return "/topic/server/"+id+"/voice-presence"; }
    private final SimpMessagingTemplate messaging;
    private final ObjectProvider<StringRedisTemplate> redis;
    @TransactionalEventListener
    public void changed(VoicePresenceChangedEvent event) {
        var publisher=redis.getIfAvailable();
        if(publisher!=null) try {
            publisher.convertAndSend(REDIS_CHANNEL,event.serverId().toString());return;
        } catch(org.springframework.dao.DataAccessException failure) { log.warn("Voice presence: Redis unavailable; local delivery"); }
        messaging.convertAndSend(destination(event.serverId()),Map.of("serverId",event.serverId()));
    }
}
