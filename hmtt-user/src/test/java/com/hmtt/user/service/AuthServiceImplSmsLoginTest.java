package com.hmtt.user.service;

import com.hmtt.user.domain.dto.SmsLoginCommand;
import com.hmtt.user.domain.entity.UserAccount;
import com.hmtt.user.domain.vo.LoginResultVO;
import com.hmtt.user.exception.AuthException;
import com.hmtt.user.mapper.UserAccountMapper;
import com.hmtt.user.security.JwtTokenService;
import com.hmtt.user.security.LoginSession;
import com.hmtt.user.security.LoginSessionRepository;
import com.hmtt.user.security.PasswordService;
import com.hmtt.user.security.RefreshTokenService;
import com.hmtt.user.service.impl.AuthServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 短信验证码登录的认证服务单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplSmsLoginTest {

    private static final String PHONE = "13900003001";

    @Mock
    private UserAccountMapper userAccountMapper;

    @Mock
    private PasswordService passwordService;

    @Mock
    private JwtTokenService jwtTokenService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private LoginSessionRepository loginSessionRepository;

    @Mock
    private SmsVerificationService smsVerificationService;

    @Test
    void shouldCreateSessionAndIssueTokensForAvailableUser() {
        UserAccount user = availableUser();
        when(userAccountMapper.selectByPhoneForUpdate(PHONE)).thenReturn(user);
        when(refreshTokenService.create(any(UUID.class))).thenReturn("refresh-token");
        when(refreshTokenService.hash("refresh-token")).thenReturn("refresh-token-hash");
        when(jwtTokenService.issue(eq(user.getId()), any(UUID.class))).thenReturn("access-token");
        AuthService authService = authService();

        LoginResultVO result = authService.smsLogin(new SmsLoginCommand(PHONE, "123456"));

        ArgumentCaptor<LoginSession> sessionCaptor = ArgumentCaptor.forClass(LoginSession.class);
        verify(smsVerificationService).verifyAndConsumeLoginCode(PHONE, "123456");
        verify(userAccountMapper).selectByPhoneForUpdate(PHONE);
        verify(loginSessionRepository).create(sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().userId()).isEqualTo(user.getId());
        assertThat(sessionCaptor.getValue().refreshTokenHash()).isEqualTo("refresh-token-hash");
        assertThat(result.getAccessToken()).isEqualTo("access-token");
        assertThat(result.getRefreshToken()).isEqualTo("refresh-token");
        assertThat(result.getUser().getPhone()).isEqualTo(PHONE);
    }

    @Test
    void shouldNotRevealWhetherUserExistsAfterConsumingLoginCode() {
        when(userAccountMapper.selectByPhoneForUpdate(PHONE)).thenReturn(null);
        AuthService authService = authService();

        assertThatThrownBy(() -> authService.smsLogin(new SmsLoginCommand(PHONE, "123456")))
                .isInstanceOf(AuthException.class)
                .hasMessage("账号或验证码错误");

        verify(smsVerificationService).verifyAndConsumeLoginCode(PHONE, "123456");
    }

    private AuthService authService() {
        return new AuthServiceImpl(
                userAccountMapper,
                passwordService,
                jwtTokenService,
                refreshTokenService,
                loginSessionRepository,
                smsVerificationService
        );
    }

    private UserAccount availableUser() {
        UserAccount user = new UserAccount();
        user.setId(1001L);
        user.setPhone(PHONE);
        user.setNickname("测试用户");
        user.setStatus(1);
        user.setDeleted(0);
        return user;
    }
}
