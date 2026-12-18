package com.meetcode.user.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.user.domain.*;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserMapperTest {
    @Test void responseMappingExcludesCredentialsAndPrivateFields() throws Exception {
        Role role = mock(Role.class); when(role.getName()).thenReturn("USER");
        User user = User.register("synthetic", "synthetic@example.test", "not-a-real-password-hash",
                "Synthetic", role, Instant.EPOCH);
        var mapper = new ObjectMapper().findAndRegisterModules();
        var publicTree = mapper.valueToTree(UserMapper.publicProfile(user));
        assertThat(publicTree.has("email")).isFalse();
        assertThat(publicTree.has("roles")).isFalse();
        assertThat(publicTree.has("passwordHash")).isFalse();
        var ownTree = mapper.valueToTree(UserMapper.ownProfile(user));
        assertThat(ownTree.has("email")).isTrue();
        assertThat(ownTree.has("passwordHash")).isFalse();
        assertThat(user.getRating()).isEqualTo(1200);
    }
}
