package com.chatapp.chatapp_backend.call;

import com.chatapp.chatapp_backend.repository.*;
import com.chatapp.chatapp_backend.entity.Channel;
import com.chatapp.chatapp_backend.service.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.*;

@Service @RequiredArgsConstructor
public class VoiceRoomService {
    private final VoicePresenceRepository presences;
    private final CallRepository calls;
    private final ChannelRepository channels;
    private final UserRepository users;
    private final PermissionService permissions;
    private final EntityManager entityManager;
    private final org.springframework.context.ApplicationEventPublisher events;
    public record Participant(String email,String username,String avatarUrl,Boolean muted,Boolean cameraEnabled,Boolean sharing) {}
    public record Room(Long channelId,List<Participant> participants,List<CallService.View> sessions,int capacity,boolean canStream) {}
    public record Presence(Long channelId,List<Participant> participants) {}
    public record MediaState(@jakarta.validation.constraints.NotNull Boolean muted,
                            @jakarta.validation.constraints.NotNull Boolean cameraEnabled,
                            @jakarta.validation.constraints.NotNull Boolean sharing) {}

    private Participant participant(VoicePresence p,com.chatapp.chatapp_backend.entity.User u) {
        return new Participant(u.getEmail(),u.getUsername(),u.getAvatarUrl(),p.getMuted(),p.getCameraEnabled(),p.getSharing());
    }
    private void changed(Long channelId) {
        channels.findById(channelId).ifPresent(c->events.publishEvent(new VoicePresenceChangedEvent(c.getServer().getId())));
    }
    @Transactional
    public void media(Long id,String email,MediaState state) {
        channel(id,email);
        if(Boolean.TRUE.equals(state.sharing()) || Boolean.TRUE.equals(state.cameraEnabled())) permissions.require(channels.findById(id).orElseThrow().getServer().getId(),email,"STREAM");
        var own=presences.findById(email).filter(p->p.getChannelId().equals(id) && !p.getSeenAt().isBefore(Instant.now().minusSeconds(45)))
            .orElseThrow(()->new SecurityException("Entre no canal primeiro"));
        if(Objects.equals(own.getMuted(),state.muted()) && Objects.equals(own.getCameraEnabled(),state.cameraEnabled()) && Objects.equals(own.getSharing(),state.sharing())) return;
        own.setMuted(state.muted());own.setCameraEnabled(state.cameraEnabled());own.setSharing(state.sharing());
        changed(id);
    }

    @org.springframework.scheduling.annotation.Scheduled(initialDelay=15000,fixedDelay=15000)
    @Transactional
    public void expirePresences() {
        var ids=presences.findBySeenAtBefore(Instant.now().minusSeconds(45)).stream().map(VoicePresence::getChannelId).distinct().sorted().toList();
        for(var id:ids) channels.findById(id).ifPresent(c->{entityManager.lock(c,LockModeType.PESSIMISTIC_WRITE);live(id);});
    }

    /** Viewing a room must never join it, renew a heartbeat or expose media signaling. */
    @Transactional(readOnly=true)
    public List<Presence> presence(Long serverId,String email) {
        permissions.requireMember(serverId,email);
        var voiceChannels=channels.findByServerId(serverId).stream().filter(c->"VOICE".equals(c.getType()) && permissions.canRead(c,email)).toList();
        if(voiceChannels.isEmpty()) return List.of();
        var active=presences.findByChannelIdInAndSeenAtAfterOrderByEmail(
            voiceChannels.stream().map(Channel::getId).toList(),Instant.now().minusSeconds(45));
        var people=new HashMap<String,com.chatapp.chatapp_backend.entity.User>();
        if(!active.isEmpty()) for(var u:users.findByEmailIn(active.stream().map(VoicePresence::getEmail).toList()))
            people.put(u.getEmail(),u);
        var byChannel=new HashMap<Long,List<Participant>>();
        for(var p:active) {
            var person=people.get(p.getEmail());
            if(person!=null) byChannel.computeIfAbsent(p.getChannelId(),ignored->new ArrayList<>()).add(participant(p,person));
        }
        return voiceChannels.stream().map(c->new Presence(c.getId(),byChannel.getOrDefault(c.getId(),List.of()))).toList();
    }

    private Channel channel(Long id,String email) {
        var channel=channels.findById(id).orElseThrow(()->new IllegalArgumentException("Canal inexistente"));
        permissions.voice(id,email);
        if(!"VOICE".equals(channel.getType())) throw new IllegalArgumentException("Selecione um canal de chamada");
        entityManager.lock(channel,LockModeType.PESSIMISTIC_WRITE);
        return channel;
    }
    private void remove(VoicePresence presence) {
        for(var entry:calls.active(presence.getEmail())) if(presence.getChannelId().equals(entry.getChannelId())) {
            var call=calls.locked(entry.getId()).orElseThrow();
            call.setState("ENDED");call.setOffer(null);call.setAnswer(null);
        }
        presences.delete(presence);
        changed(presence.getChannelId());
    }
    private List<VoicePresence> live(Long id) {
        var result=new ArrayList<VoicePresence>();
        for(var p:presences.findByChannelIdOrderByEmail(id)) {
            if(p.getSeenAt().isBefore(Instant.now().minusSeconds(45))) remove(p); else result.add(p);
        }
        return result;
    }
    @Transactional
    public Room join(Long id,String email) {
        users.lockedByEmail(email).orElseThrow();
        channel(id,email);
        var previous=presences.findById(email);
        if(previous.isPresent() && previous.get().getSeenAt().isBefore(Instant.now().minusSeconds(45))) {
            remove(previous.get());presences.flush();previous=Optional.empty();
        }
        if(previous.isPresent() && !previous.get().getChannelId().equals(id)) throw new IllegalArgumentException("Saia do outro canal primeiro");
        var participants=live(id);
        if(previous.isEmpty()) {
            if(participants.size()>=6) throw new IllegalArgumentException("Canal cheio: limite de 6 participantes");
            if(calls.active(email).stream().anyMatch(c->!CallRules.expired(c,Instant.now()))) throw new IllegalArgumentException("Encerre a chamada atual primeiro");
            var presence=new VoicePresence();presence.setEmail(email);presence.setChannelId(id);presence.setSeenAt(Instant.now());presences.save(presence);
            for(var other:participants) createLink(id,email,other.getEmail());
            changed(id);
        }
        return snapshot(id,email);
    }
    private void createLink(Long id,String caller,String callee) {
        var call=new CallSession();
        call.setId(UUID.randomUUID().toString());call.setCaller(caller);call.setCallee(callee);
        call.setChannelId(id);call.setState("CONNECTING");call.setCreatedAt(Instant.now());
        call.setCallerSeen(call.getCreatedAt());call.setCalleeSeen(call.getCreatedAt());calls.save(call);
    }
    @Transactional
    public void reconnect(Long id,String sessionId,String email) {
        channel(id,email);
        var call=calls.locked(sessionId).orElseThrow(()->new IllegalArgumentException("Chamada inexistente"));
        if(!id.equals(call.getChannelId())) throw new SecurityException("Chamada de outro canal");
        CallRules.participant(call,email);
        // Both ends may observe failure. Only the first request replaces this link.
        if(call.terminal()) return;
        var present=live(id).stream().map(VoicePresence::getEmail).toList();
        if(!present.contains(call.getCaller()) || !present.contains(call.getCallee())) return;
        call.setState("ENDED");call.setOffer(null);call.setAnswer(null);
        createLink(id,call.getCaller(),call.getCallee());
    }
    @Transactional
    public Room snapshot(Long id,String email) {
        channel(id,email);
        var participants=live(id);
        var own=presences.findById(email).filter(p->p.getChannelId().equals(id)).orElseThrow(()->new SecurityException("Entre no canal primeiro"));
        own.setSeenAt(Instant.now());
        var sessions=calls.active(email).stream().filter(c->id.equals(c.getChannelId())).toList();
        for(var call:sessions) {if(call.getCaller().equals(email))call.setCallerSeen(Instant.now());else call.setCalleeSeen(Instant.now());}
        var people = new HashMap<String,com.chatapp.chatapp_backend.entity.User>();
        users.findByEmailIn(participants.stream().map(VoicePresence::getEmail).toList()).forEach(u -> people.put(u.getEmail(),u));
        var contacts=participants.stream().map(p->participant(p,Objects.requireNonNull(people.get(p.getEmail())))).toList();
        return new Room(id,contacts,sessions.stream().map(CallService::view).toList(),6,permissions.has(channels.findById(id).orElseThrow().getServer().getId(),email,"STREAM"));
    }
    @Transactional
    public void leave(Long id,String email) {
        users.lockedByEmail(email).orElseThrow();
        channel(id,email);
        presences.findById(email).filter(p->p.getChannelId().equals(id)).ifPresent(this::remove);
    }
}
