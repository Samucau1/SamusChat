package com.chatapp.chatapp_backend.call;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;

class IceConfigurationTest {
    private IceConfiguration configuration(String turn, String secret) {
        var config = new IceConfiguration();
        ReflectionTestUtils.setField(config,"stun",""); ReflectionTestUtils.setField(config,"turn",turn); ReflectionTestUtils.setField(config,"secret",secret);
        return config;
    }
    @Test void exposesTransportCoverageWithoutCredentialsAndRejectsIncompleteConfiguration() {
        var config=configuration("turn:relay.example:3478?transport=udp,turn:relay.example:3478?transport=tcp,turns:relay.example:443?transport=tcp","test-secret");
        assertThat(config.status()).isEqualTo(new IceConfiguration.Status(false,true,true,true,true,3600));
        assertThatThrownBy(() -> configuration("turn:relay.example:3478","").validate()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> configuration("turns:relay.example:443?transport=udp","secret").validate()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> configuration("https://relay.example","secret").validate()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> configuration("turn:relay.example:99999","secret").validate()).isInstanceOf(IllegalStateException.class);
        assertThat(configuration("","").status().turnConfigured()).isFalse();
    }
    @Test void supportsStaticProviderCredentialsAndMultipleStunUrls() {
        var config=configuration("turns:relay.example:443?transport=tcp","");
        ReflectionTestUtils.setField(config,"stun","stun:first.example:3478,stun:second.example:3478");
        ReflectionTestUtils.setField(config,"username","provider-user"); ReflectionTestUtils.setField(config,"credential","provider-password");
        assertThat(config.servers("account@example.test")).hasSize(2);
        assertThat(config.servers("account@example.test").get(0).urls()).hasSize(2);
        assertThat(config.servers("account@example.test").get(1).username()).isEqualTo("provider-user");
    }
    @Test void credentialsAreExpiringAndDoNotExposeSharedSecret() {
        var config=new IceConfiguration();
        ReflectionTestUtils.setField(config,"stun","");
        ReflectionTestUtils.setField(config,"turn","turn:example.test:3478, turns:example.test:443?transport=tcp");
        ReflectionTestUtils.setField(config,"secret","test-secret");
        var first=config.servers("first@example.test").getFirst();
        var second=config.servers("second@example.test").getFirst();
        assertThat(first.urls()).containsExactly("turn:example.test:3478","turns:example.test:443?transport=tcp");
        assertThat(first.credential()).isNotEqualTo("test-secret").isNotEqualTo(second.credential());
        assertThat(first.username()).doesNotContain("first@example.test");
        long expiry=Long.parseLong(first.username().split(":")[0]);
        assertThat(expiry).isBetween(java.time.Instant.now().getEpochSecond()+3590,java.time.Instant.now().getEpochSecond()+3600);
    }
}
