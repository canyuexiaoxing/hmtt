package com.hmtt.user.controller;

import com.hmtt.user.domain.entity.UserAccount;
import com.hmtt.user.mapper.UserAccountMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 网关内部用户角色查询接口测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
class InternalUserRoleControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserAccountMapper userAccountMapper;

    @DynamicPropertySource
    static void configureAuthenticationKey(DynamicPropertyRegistry registry) {
        registry.add("hmtt.auth.jwt.private-key-path", () -> Path.of(
                "E:", "workp", "hmsc", "hmtt-user", ".local-secrets", "hmtt-user-rs256-private.der"
        ).toString());
    }

    @Test
    void shouldReturnCurrentRoleForActiveUser() throws Exception {
        UserAccount user = activeUser(2001L, "AUDITOR");
        when(userAccountMapper.selectById(2001L)).thenReturn(user);

        mockMvc.perform(get("/internal/users/{userId}/role", 2001L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.userId").value(2001))
                .andExpect(jsonPath("$.data.role").value("AUDITOR"));
    }

    @Test
    void shouldReturnNotFoundForDisabledUser() throws Exception {
        UserAccount user = activeUser(2001L, "USER");
        user.setStatus(0);
        when(userAccountMapper.selectById(2001L)).thenReturn(user);

        mockMvc.perform(get("/internal/users/{userId}/role", 2001L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    void shouldReturnNotFoundForDeletedUser() throws Exception {
        UserAccount user = activeUser(2001L, "USER");
        user.setDeleted(1);
        when(userAccountMapper.selectById(2001L)).thenReturn(user);

        mockMvc.perform(get("/internal/users/{userId}/role", 2001L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    void shouldReturnNotFoundWhenUserDoesNotExist() throws Exception {
        when(userAccountMapper.selectById(2001L)).thenReturn(null);

        mockMvc.perform(get("/internal/users/{userId}/role", 2001L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    private UserAccount activeUser(Long userId, String role) {
        UserAccount user = new UserAccount();
        user.setId(userId);
        user.setStatus(1);
        user.setDeleted(0);
        user.setRole(role);
        return user;
    }
}
