package com.hmtt.user.controller;

import com.hmtt.user.domain.vo.AccessTokenVO;
import com.hmtt.user.domain.vo.LoginResultVO;
import com.hmtt.user.domain.vo.LoginUserVO;
import com.hmtt.user.exception.AuthException;
import com.hmtt.user.exception.RegistrationException;
import com.hmtt.user.exception.SmsCodeRateLimitException;
import com.hmtt.user.service.AuthService;
import com.hmtt.user.service.SmsVerificationService;
import com.hmtt.user.service.UserRegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.containsString;

/**
 * 登录接口集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private SmsVerificationService smsVerificationService;

    @MockitoBean
    private UserRegistrationService userRegistrationService;

    @DynamicPropertySource
    static void configureAuthenticationKey(DynamicPropertyRegistry registry) {
        registry.add("hmtt.auth.jwt.private-key-path", () -> Path.of(
                "E:", "workp", "hmsc", "hmtt-user", ".local-secrets", "hmtt-user-rs256-private.der"
        ).toString());
    }

    @Test
    void shouldReturnLoginUserWhenCredentialsAreValid() throws Exception {
        LoginUserVO loginUser = new LoginUserVO();
        loginUser.setId(1001L);
        loginUser.setPhone("13900001001");
        loginUser.setNickname("测试用户");

        LoginResultVO loginResult = new LoginResultVO();
        loginResult.setAccessToken("access-token");
        loginResult.setExpiresIn(1800L);
        loginResult.setRefreshToken("current-refresh-token");
        loginResult.setUser(loginUser);
        when(authService.passwordLogin(any())).thenReturn(loginResult);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "phone": "13900001001",
                                  "password": "hmtt123456"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.data.accessToken").value("access-token"))
                .andExpect(jsonPath("$.data.expiresIn").value(1800))
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.data.user.id").value(1001))
                .andExpect(jsonPath("$.data.user.phone").value("13900001001"))
                .andExpect(jsonPath("$.data.user.nickname").value("测试用户"))
                .andExpect(header().string("Set-Cookie", containsString("hmtt_refresh_token=current-refresh-token")))
                .andExpect(header().string("Set-Cookie", containsString("HttpOnly")));
    }

    @Test
    void shouldAcceptRegistrationCodeRequestForValidPhone() throws Exception {
        mockMvc.perform(post("/api/v1/auth/registration-codes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "phone": "13900003001"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("success"));

        verify(smsVerificationService).sendRegistrationCode("13900003001");
    }

    @Test
    void shouldRegisterUserWhenRequestIsValid() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "phone": "13900003001",
                                  "code": "123456",
                                  "password": "hmtt123456"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("success"));

        verify(userRegistrationService).register(org.mockito.ArgumentMatchers.argThat(command ->
                command.getPhone().equals("13900003001")
                        && command.getCode().equals("123456")
                        && command.getPassword().equals("hmtt123456")
        ));
    }

    @Test
    void shouldReturnTooManyRequestsWhenSendingCodeTooFrequently() throws Exception {
        doThrow(new SmsCodeRateLimitException("验证码发送过于频繁，请稍后再试"))
                .when(smsVerificationService)
                .sendRegistrationCode("13900003001");

        mockMvc.perform(post("/api/v1/auth/registration-codes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "phone": "13900003001"
                                }
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(429))
                .andExpect(jsonPath("$.message").value("验证码发送过于频繁，请稍后再试"));
    }

    @Test
    void shouldReturnConflictWhenPhoneHasAlreadyBeenRegistered() throws Exception {
        doThrow(new RegistrationException("手机号已注册"))
                .when(userRegistrationService)
                .register(any());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "phone": "13900003001",
                                  "code": "123456",
                                  "password": "hmtt123456"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("手机号已注册"));
    }

    @Test
    void shouldRefreshAccessTokenWithRefreshCookie() throws Exception {
        AccessTokenVO refreshResult = new AccessTokenVO();
        refreshResult.setAccessToken("new-access-token");
        refreshResult.setExpiresIn(1800L);
        refreshResult.setRefreshToken("new-refresh-token");
        when(authService.refresh("current-refresh-token")).thenReturn(refreshResult);

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new jakarta.servlet.http.Cookie("hmtt_refresh_token", "current-refresh-token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.accessToken").value("new-access-token"))
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
                .andExpect(header().string("Set-Cookie", containsString("hmtt_refresh_token=new-refresh-token")));
    }

    @Test
    void shouldClearCookieWhenLoggingOut() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer access-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));

        verify(authService).logout(eq("access-token"));
    }

    @Test
    void shouldReturnUnauthorizedResultWhenAuthenticationFails() throws Exception {
        doThrow(new AuthException("账号或密码错误"))
                .when(authService)
                .passwordLogin(any());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "phone": "13900001001",
                                  "password": "wrong-password"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("账号或密码错误"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void shouldRejectInvalidLoginRequest() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "phone": "123",
                                  "password": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void shouldHideInternalDetailsWhenUnexpectedErrorOccurs() throws Exception {
        doThrow(new IllegalStateException("database connection details"))
                .when(authService)
                .passwordLogin(any());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "phone": "13900001001",
                                  "password": "hmtt123456"
                                }
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("系统繁忙，请稍后重试"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }
}
