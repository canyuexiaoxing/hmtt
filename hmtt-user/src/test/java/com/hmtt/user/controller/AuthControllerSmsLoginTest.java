package com.hmtt.user.controller;

import com.hmtt.common.web.Result;
import com.hmtt.user.config.AuthTokenProperties;
import com.hmtt.user.controller.request.LoginCodeRequest;
import com.hmtt.user.controller.request.SmsLoginRequest;
import com.hmtt.user.domain.vo.LoginResultVO;
import com.hmtt.user.domain.vo.LoginUserVO;
import com.hmtt.user.service.AuthService;
import com.hmtt.user.service.SmsVerificationService;
import com.hmtt.user.service.UserPasswordResetService;
import com.hmtt.user.service.UserRegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 短信验证码登录控制器单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AuthControllerSmsLoginTest {

    private static final String PHONE = "13900003001";

    @Mock
    private AuthService authService;

    @Mock
    private SmsVerificationService smsVerificationService;

    @Mock
    private UserRegistrationService userRegistrationService;

    @Mock
    private UserPasswordResetService userPasswordResetService;

    private AuthController authController;

    @BeforeEach
    void setUp() {
        AuthTokenProperties properties = new AuthTokenProperties();
        properties.setRefreshTokenTtl(Duration.ofDays(7));
        authController = new AuthController(
                authService, properties, smsVerificationService, userRegistrationService, userPasswordResetService
        );
    }

    @Test
    void shouldSendLoginCodeForValidPhone() {
        LoginCodeRequest request = new LoginCodeRequest();
        request.setPhone(PHONE);

        Result<Void> result = authController.sendLoginCode(request);

        verify(smsVerificationService).sendLoginCode(PHONE);
        assertThat(result.getCode()).isZero();
    }

    @Test
    void shouldWriteRefreshCookieWhenSmsLoginSucceeds() {
        LoginResultVO loginResult = loginResult();
        when(authService.smsLogin(any())).thenReturn(loginResult);
        SmsLoginRequest request = new SmsLoginRequest();
        request.setPhone(PHONE);
        request.setCode("123456");
        MockHttpServletResponse response = new MockHttpServletResponse();

        Result<LoginResultVO> result = authController.smsLogin(request, response);

        ArgumentCaptor<com.hmtt.user.domain.dto.SmsLoginCommand> commandCaptor = ArgumentCaptor.forClass(
                com.hmtt.user.domain.dto.SmsLoginCommand.class
        );
        verify(authService).smsLogin(commandCaptor.capture());
        assertThat(commandCaptor.getValue().getPhone()).isEqualTo(PHONE);
        assertThat(commandCaptor.getValue().getCode()).isEqualTo("123456");
        assertThat(result.getData().getAccessToken()).isEqualTo("access-token");
        assertThat(response.getHeader("Set-Cookie")).contains("hmtt_refresh_token=refresh-token");
        assertThat(response.getHeader("Set-Cookie")).contains("HttpOnly");
    }

    private LoginResultVO loginResult() {
        LoginUserVO user = new LoginUserVO();
        user.setId(1001L);
        user.setPhone(PHONE);
        user.setNickname("测试用户");

        LoginResultVO result = new LoginResultVO();
        result.setAccessToken("access-token");
        result.setRefreshToken("refresh-token");
        result.setExpiresIn(1800L);
        result.setUser(user);
        return result;
    }
}
