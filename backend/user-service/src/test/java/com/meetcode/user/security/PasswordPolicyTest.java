package com.meetcode.user.security;

import com.meetcode.user.service.IdentityRules;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.assertj.core.api.Assertions.*;

class PasswordPolicyTest {
    @Test void boundsUseCodePointsAndUtf8BytesWithoutTrimming() {
        assertThat(PasswordPolicy.valid("a".repeat(12))).isTrue();
        assertThat(PasswordPolicy.valid("a".repeat(72))).isTrue();
        assertThat(PasswordPolicy.valid("a".repeat(73))).isFalse();
        assertThat(PasswordPolicy.valid("😀".repeat(18))).isTrue();
        assertThat(PasswordPolicy.valid("😀".repeat(19))).isFalse();
        assertThat(PasswordPolicy.valid("short")).isFalse();
    }
    @Test void bcryptIsSaltedAndDoesNotNormalizePassword() {
        var encoder = new BCryptPasswordEncoder(10);
        String raw = " synthetic passphrase ";
        String first = encoder.encode(raw), second = encoder.encode(raw);
        assertThat(first).isNotEqualTo(second);
        assertThat(encoder.matches(raw, first)).isTrue();
        assertThat(encoder.matches(raw.strip(), first)).isFalse();
    }
    @Test void canonicalIdentityAndDisplayNames() {
        assertThat(IdentityRules.username("  CODE_User  ")).isEqualTo("code_user");
        assertThat(IdentityRules.identifier(" EMAIL@Example.Test ")).isEqualTo("email@example.test");
        assertThat(IdentityRules.displayName(" New Name ")).isEqualTo("New Name");
        assertThatThrownBy(() -> IdentityRules.username("bad.name")).isInstanceOf(RuntimeException.class);
    }
}
