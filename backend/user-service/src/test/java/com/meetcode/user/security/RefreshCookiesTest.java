package com.meetcode.user.security;

import com.meetcode.user.config.AuthSettings;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class RefreshCookiesTest {
    @Test void secureHostOnlyCookieAndClearHaveMatchingPolicy() {
        var settings = new AuthSettings("unused", 604800, 12, true, List.of("https://app.test"), 60, 30, 10, 100);
        var cookies = new RefreshCookies(settings, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        var issued = cookies.issue("synthetic", Instant.EPOCH.plusSeconds(120));
        var cleared = cookies.clear();
        assertThat(issued.isHttpOnly()).isTrue(); assertThat(issued.isSecure()).isTrue();
        assertThat(issued.getDomain()).isNull(); assertThat(issued.getSameSite()).isEqualTo("Lax");
        assertThat(issued.getPath()).isEqualTo("/api/v1/auth");
        assertThat(issued.getMaxAge().getSeconds()).isEqualTo(120);
        assertThat(cleared.getPath()).isEqualTo(issued.getPath());
        assertThat(cleared.isSecure()).isTrue(); assertThat(cleared.getMaxAge()).isEqualTo(Duration.ZERO);
    }
    @Test void secretsAreRandomAndDigestsHaveFixedSize() {
        String a = RefreshSecrets.generate(), b = RefreshSecrets.generate();
        assertThat(RefreshSecrets.wellFormed(a)).isTrue(); assertThat(a).isNotEqualTo(b);
        assertThat(RefreshSecrets.digest(a)).hasSize(64).isNotEqualTo(a);
    }
}
