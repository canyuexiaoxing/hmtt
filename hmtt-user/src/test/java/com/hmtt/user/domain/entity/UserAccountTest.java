package com.hmtt.user.domain.entity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserAccountTest {

    @Test
    void shouldStoreUserRole() {
        UserAccount account = new UserAccount();

        account.setRole("AUDITOR");

        assertThat(account.getRole()).isEqualTo("AUDITOR");
    }
}
