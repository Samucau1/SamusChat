package com.chatapp.chatapp_backend.call;

/** Invalidation only: clients reload a permission-checked snapshot. */
public record VoicePresenceChangedEvent(Long serverId) {}
