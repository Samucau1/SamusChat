package com.chatapp.chatapp_backend.call;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

@Component
public class IceConfiguration {
    @Value("${app.calls.stun-url:}") private String stun;
    @Value("${app.calls.turn-url:}") private String turn;
    @Value("${app.calls.turn-secret:}") private String secret;
    @Value("${app.calls.turn-username:}") private String username = "";
    @Value("${app.calls.turn-credential:}") private String credential = "";
    public record Server(List<String> urls,String username,String credential) {}
    public record Status(boolean stunConfigured, boolean turnConfigured, boolean udp, boolean tcp, boolean tls, int credentialTtlSeconds) {}
    private List<String> urls(String value, boolean relay) {
        var result = Arrays.stream(value.split(",")).map(String::trim).filter(s -> !s.isEmpty()).distinct().toList();
        for (String url : result) {
            var pattern = java.util.regex.Pattern.compile("(?i)^(" + (relay ? "turns?" : "stuns?") + "):(\\[[0-9a-f:]+\\]|[a-z0-9.-]+)(?::([0-9]{1,5}))?(?:\\?transport=(udp|tcp))?$");
            var matcher = pattern.matcher(url);
            if (!matcher.matches()) throw new IllegalStateException("URL ICE invalida: confira esquema, host, porta e transporte");
            if (matcher.group(3) != null && (Integer.parseInt(matcher.group(3)) < 1 || Integer.parseInt(matcher.group(3)) > 65535)) throw new IllegalStateException("Porta ICE invalida");
            if (matcher.group(1).toLowerCase(Locale.ROOT).endsWith("s") && "udp".equalsIgnoreCase(matcher.group(4))) throw new IllegalStateException("ICE sobre TLS exige TCP");
        }
        return result;
    }
    @jakarta.annotation.PostConstruct
    public void validate() {
        urls(stun, false); urls(turn, true);
        boolean rest = !secret.isBlank(), fixed = !username.isBlank() && !credential.isBlank();
        if (username.isBlank() != credential.isBlank() || rest && fixed || !turn.isBlank() != (rest || fixed))
            throw new IllegalStateException("Configure TURN com URLs e segredo Coturn OU usuario e credencial do provedor");
    }
    public Status status() {
        validate(); var relay = urls(turn, true);
        return new Status(!stun.isBlank(), !relay.isEmpty(),
            relay.stream().anyMatch(u -> u.startsWith("turn:") && !u.contains("transport=tcp")),
            relay.stream().anyMatch(u -> u.startsWith("turn:") && u.contains("transport=tcp")),
            relay.stream().anyMatch(u -> u.startsWith("turns:")), secret.isBlank() ? 0 : 3600);
    }
    public List<Server> servers(String email) {
        validate();
        var result=new ArrayList<Server>();
        if(!stun.isBlank())result.add(new Server(urls(stun,false),"",""));
        if(!turn.isBlank() && !username.isBlank()) result.add(new Server(urls(turn,true),username,credential));
        if(!turn.isBlank()&&!secret.isBlank())try {
            // Coturn REST credentials: short-lived and account-specific, never expose the shared secret.
            String user=(Instant.now().getEpochSecond()+3600)+":"+UUID.nameUUIDFromBytes(email.getBytes(StandardCharsets.UTF_8));
            var mac=Mac.getInstance("HmacSHA1");mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA1"));
            result.add(new Server(urls(turn,true),user,Base64.getEncoder().encodeToString(mac.doFinal(user.getBytes(StandardCharsets.UTF_8)))));
        }catch(Exception e){throw new IllegalStateException("Configuracao TURN invalida",e);}
        return result;
    }
}
