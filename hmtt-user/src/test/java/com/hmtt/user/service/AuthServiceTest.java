package com.hmtt.user.service;

import com.hmtt.user.domain.dto.PasswordLoginCommand;
import com.hmtt.user.domain.entity.UserAccount;
import com.hmtt.user.domain.vo.AccessTokenVO;
import com.hmtt.user.domain.vo.LoginResultVO;
import com.hmtt.user.domain.vo.LoginUserVO;
import com.hmtt.user.exception.AuthException;
import com.hmtt.user.mapper.UserAccountMapper;
import com.hmtt.user.security.LoginSessionRepository;
import com.hmtt.user.security.PasswordService;
import com.hmtt.user.security.RefreshTokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class AuthServiceTest {

    private static final Long BASE_ID = 1000000000000000100L;
    private static final String PHONE_SUCCESS = "13900001001";
    private static final String PHONE_WRONG_PASSWORD = "13900001002";
    private static final String PHONE_EMPTY_HASH = "13900001003";
    private static final String PHONE_DISABLED = "13900001004";
    private static final String PHONE_DELETED = "13900001005";
    private static final String PHONE_MISSING = "13900001999";

    @Autowired
    private AuthService authService;

    @Autowired
    private UserAccountMapper userAccountMapper;

    @Autowired
    private PasswordService passwordService;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Autowired
    private LoginSessionRepository loginSessionRepository;

    private final List<UUID> sessionIds = new ArrayList<>();

    @DynamicPropertySource
    static void configureAuthenticationKey(DynamicPropertyRegistry registry) {
        registry.add("hmtt.auth.jwt.private-key-path", () -> Path.of(
                "E:", "workp", "hmsc", "hmtt-user", ".local-secrets", "hmtt-user-rs256-private.der"
        ).toString());
    }

    @AfterEach
    void cleanUp() {
        userAccountMapper.deleteById(BASE_ID + 1);
        userAccountMapper.deleteById(BASE_ID + 2);
        userAccountMapper.deleteById(BASE_ID + 3);
        userAccountMapper.deleteById(BASE_ID + 4);
        userAccountMapper.deleteById(BASE_ID + 5);
        sessionIds.forEach(loginSessionRepository::delete);
    }

    @Test
    void shouldLoginWithCorrectPassword() {
        saveUser(BASE_ID + 1, PHONE_SUCCESS, passwordService.encode("hmtt123456"), 1, 0);

        LoginResultVO result = authService.passwordLogin(new PasswordLoginCommand(PHONE_SUCCESS, "hmtt123456"));
        LoginUserVO user = result.getUser();
        UUID sessionId = refreshTokenService.parse(result.getRefreshToken()).sessionId();
        sessionIds.add(sessionId);

        assertThat(user.getId()).isEqualTo(BASE_ID + 1);
        assertThat(user.getPhone()).isEqualTo(PHONE_SUCCESS);
        assertThat(user.getNickname()).isEqualTo("测试用户");
        assertThat(user.getAvatarUrl()).isNull();
        assertThat(result.getAccessToken()).isNotBlank();
        assertThat(result.getExpiresIn()).isEqualTo(1800L);
        assertThat(loginSessionRepository.find(sessionId)).isPresent();
    }

    @Test
    void shouldRotateRefreshTokenAndRejectTheOldToken() {
        saveUser(BASE_ID + 1, PHONE_SUCCESS, passwordService.encode("hmtt123456"), 1, 0);
        LoginResultVO loginResult = authService.passwordLogin(new PasswordLoginCommand(PHONE_SUCCESS, "hmtt123456"));
        sessionIds.add(refreshTokenService.parse(loginResult.getRefreshToken()).sessionId());

        AccessTokenVO refreshed = authService.refresh(loginResult.getRefreshToken());

        assertThat(refreshed.getAccessToken()).isNotBlank();
        assertThat(refreshed.getRefreshToken()).isNotEqualTo(loginResult.getRefreshToken());
        assertThatThrownBy(() -> authService.refresh(loginResult.getRefreshToken()))
                .isInstanceOf(AuthException.class)
                .hasMessage("登录已失效，请重新登录");
    }

    @Test
    void shouldDeleteCurrentSessionWhenLoggingOut() {
        saveUser(BASE_ID + 1, PHONE_SUCCESS, passwordService.encode("hmtt123456"), 1, 0);
        LoginResultVO loginResult = authService.passwordLogin(new PasswordLoginCommand(PHONE_SUCCESS, "hmtt123456"));
        UUID sessionId = refreshTokenService.parse(loginResult.getRefreshToken()).sessionId();
        sessionIds.add(sessionId);

        authService.logout(loginResult.getAccessToken());

        assertThat(loginSessionRepository.find(sessionId)).isEmpty();
        assertThatThrownBy(() -> authService.refresh(loginResult.getRefreshToken()))
                .isInstanceOf(AuthException.class)
                .hasMessage("登录已失效，请重新登录");
    }

    @Test
    void shouldRejectWrongPassword() {
        saveUser(BASE_ID + 2, PHONE_WRONG_PASSWORD, passwordService.encode("hmtt123456"), 1, 0);

        assertThatThrownBy(() -> authService.passwordLogin(new PasswordLoginCommand(PHONE_WRONG_PASSWORD, "wrong")))
                .isInstanceOf(AuthException.class)
                .hasMessage("账号或密码错误");
    }

    @Test
    void shouldRejectMissingUser() {
        assertThatThrownBy(() -> authService.passwordLogin(new PasswordLoginCommand(PHONE_MISSING, "hmtt123456")))
                .isInstanceOf(AuthException.class)
                .hasMessage("账号或密码错误");
    }

    @Test
    void shouldRejectUserWithoutPasswordHash() {
        saveUser(BASE_ID + 3, PHONE_EMPTY_HASH, null, 1, 0);

        assertThatThrownBy(() -> authService.passwordLogin(new PasswordLoginCommand(PHONE_EMPTY_HASH, "hmtt123456")))
                .isInstanceOf(AuthException.class)
                .hasMessage("账号或密码错误");
    }

    @Test
    void shouldRejectDisabledUser() {
        saveUser(BASE_ID + 4, PHONE_DISABLED, passwordService.encode("hmtt123456"), 0, 0);

        assertThatThrownBy(() -> authService.passwordLogin(new PasswordLoginCommand(PHONE_DISABLED, "hmtt123456")))
                .isInstanceOf(AuthException.class)
                .hasMessage("账号已禁用");
    }

    @Test
    void shouldRejectDeletedUser() {
        saveUser(BASE_ID + 5, PHONE_DELETED, passwordService.encode("hmtt123456"), 1, 1);

        assertThatThrownBy(() -> authService.passwordLogin(new PasswordLoginCommand(PHONE_DELETED, "hmtt123456")))
                .isInstanceOf(AuthException.class)
                .hasMessage("账号或密码错误");
    }

    private void saveUser(Long id, String phone, String passwordHash, Integer status, Integer deleted) {
        userAccountMapper.deleteById(id);

        UserAccount account = new UserAccount();
        account.setId(id);
        account.setPhone(phone);
        account.setPasswordHash(passwordHash);
        account.setNickname("测试用户");
        account.setStatus(status);
        account.setDeleted(deleted);

        userAccountMapper.insert(account);
    }
}
