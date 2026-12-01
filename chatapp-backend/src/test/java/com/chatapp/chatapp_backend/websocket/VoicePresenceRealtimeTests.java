package com.chatapp.chatapp_backend.websocket;

import com.chatapp.chatapp_backend.call.VoicePresenceChangedEvent;
import com.chatapp.chatapp_backend.repository.ChannelRepository;
import com.chatapp.chatapp_backend.security.JwtUtil;
import com.chatapp.chatapp_backend.service.PermissionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.messaging.simp.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.MessageBuilder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class VoicePresenceRealtimeTests {
    @Test void subscriptionAndOutboundDeliveryBothRequireCurrentMembership() {
        var jwt=mock(JwtUtil.class);var channels=mock(ChannelRepository.class);var permissions=mock(PermissionService.class);
        var sessions=new WebSocketSessions(jwt,channels,permissions);
        sessions.connect("s","member@test.local","token");when(jwt.isTokenValid("token")).thenReturn(true);
        var inbound=new WebSocketAuthInterceptor(jwt,channels,permissions,sessions);
        var subscribe=StompHeaderAccessor.create(StompCommand.SUBSCRIBE);subscribe.setSessionId("s");subscribe.setDestination(VoicePresenceBroadcaster.destination(9L));
        subscribe.setUser(()->"member@test.local");
        var request=MessageBuilder.createMessage(new byte[0],subscribe.getMessageHeaders());
        assertThat(inbound.preSend(request,null)).isSameAs(request);
        verify(permissions).requireMember(9L,"member@test.local");
        var headers=SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);headers.setSessionId("s");headers.setDestination(VoicePresenceBroadcaster.destination(9L));
        var event=MessageBuilder.createMessage(new byte[0],headers.getMessageHeaders());
        when(permissions.isMember(9L,"member@test.local")).thenReturn(true);
        assertThat(sessions.preSend(event,null)).isSameAs(event);
        when(permissions.isMember(9L,"member@test.local")).thenReturn(false);
        assertThat(sessions.preSend(event,null)).isNull();
        doThrow(new org.springframework.security.access.AccessDeniedException("removed")).when(permissions).requireMember(9L,"member@test.local");
        assertThatThrownBy(()->inbound.preSend(request,null)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        when(jwt.isTokenValid("token")).thenReturn(false);
        assertThat(sessions.preSend(event,null)).isNull();
    }
    @Test void clientCannotPublishPresenceEvents() {
        var sessions=mock(WebSocketSessions.class);when(sessions.valid("s")).thenReturn(true);
        var interceptor=new WebSocketAuthInterceptor(mock(JwtUtil.class),mock(ChannelRepository.class),mock(PermissionService.class),sessions);
        var send=StompHeaderAccessor.create(StompCommand.SEND);send.setSessionId("s");send.setUser(()->"member");send.setDestination(VoicePresenceBroadcaster.destination(9L));
        assertThatThrownBy(()->interceptor.preSend(MessageBuilder.createMessage(new byte[0],send.getMessageHeaders()),null)).isInstanceOf(SecurityException.class);
    }
    @Test @SuppressWarnings("unchecked") void localAndRedisFallbackDeliverOnlyAnInvalidation() {
        var messaging=mock(SimpMessagingTemplate.class);var provider=(ObjectProvider<StringRedisTemplate>)mock(ObjectProvider.class);
        var broadcaster=new VoicePresenceBroadcaster(messaging,provider);
        broadcaster.changed(new VoicePresenceChangedEvent(9L));
        verify(messaging).convertAndSend(VoicePresenceBroadcaster.destination(9L),Map.of("serverId",9L));
        reset(messaging);
        var redis=mock(StringRedisTemplate.class);when(provider.getIfAvailable()).thenReturn(redis);
        broadcaster.changed(new VoicePresenceChangedEvent(9L));
        verify(redis).convertAndSend(VoicePresenceBroadcaster.REDIS_CHANNEL,"9");verifyNoInteractions(messaging);
        when(redis.convertAndSend(VoicePresenceBroadcaster.REDIS_CHANNEL,"9")).thenThrow(new org.springframework.data.redis.RedisConnectionFailureException("offline"));
        broadcaster.changed(new VoicePresenceChangedEvent(9L));
        verify(messaging).convertAndSend(VoicePresenceBroadcaster.destination(9L),Map.of("serverId",9L));
        reset(messaging);
        new RedisMessageSubscriber(messaging,new ObjectMapper()).onMessage(new DefaultMessage(VoicePresenceBroadcaster.REDIS_CHANNEL.getBytes(StandardCharsets.UTF_8),"9".getBytes(StandardCharsets.UTF_8)),null);
        verify(messaging).convertAndSend(VoicePresenceBroadcaster.destination(9L),Map.of("serverId",9L));
    }
}
