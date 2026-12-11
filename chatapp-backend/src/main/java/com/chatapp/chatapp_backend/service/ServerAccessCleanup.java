package com.chatapp.chatapp_backend.service;
import com.chatapp.chatapp_backend.call.*;
import com.chatapp.chatapp_backend.repository.ChannelRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
@Service @RequiredArgsConstructor
public class ServerAccessCleanup {
    private final CallRepository calls;
    private final VoicePresenceRepository presences;
    private final ChannelRepository channels;
    private final ApplicationEventPublisher events;
    public void member(Long serverId,String email) {
        var ids=channels.findByServerId(serverId).stream().map(c->c.getId()).toList();
        for (var entry:calls.active(email)) if (ids.contains(entry.getChannelId())) {
            var call=calls.locked(entry.getId()).orElseThrow(); call.setState("ENDED"); call.setOffer(null); call.setAnswer(null);
        }
        presences.findById(email).filter(p->ids.contains(p.getChannelId())).ifPresent(p->{presences.delete(p);events.publishEvent(new VoicePresenceChangedEvent(serverId));});
    }
    public void channel(Long serverId,Long channelId) {
        for (var p:presences.findByChannelIdOrderByEmail(channelId)) member(serverId,p.getEmail());
    }
}
