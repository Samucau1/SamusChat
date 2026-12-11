package com.chatapp.chatapp_backend.service;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Only hashes are persisted; raw credentials are returned when created or rotated. */
public final class IntegrationTokens {
    private static final SecureRandom RANDOM = new SecureRandom();
    private IntegrationTokens() {}
    public static String create() {
        byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    public static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
