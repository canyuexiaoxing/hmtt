package com.hmtt.user.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordServiceTest {

    private final PasswordService passwordService = new PasswordService();

    @Test
    void shouldMatchPasswordWithGeneratedHash() {
        String hash = passwordService.encode("hmtt123456");

        assertThat(passwordService.matches("hmtt123456", hash)).isTrue();
    }

    @Test
    void shouldRejectWrongPassword() {
        String hash = passwordService.encode("hmtt123456");

        assertThat(passwordService.matches("wrong-password", hash)).isFalse();
    }

    @Test
    void shouldGenerateDifferentHashesForSamePassword() {
        String first = passwordService.encode("hmtt123456");
        String second = passwordService.encode("hmtt123456");

        assertThat(first).isNotEqualTo(second);
        assertThat(first).matches("^\\$2[aby]\\$.*");
        assertThat(second).matches("^\\$2[aby]\\$.*");
    }
}
