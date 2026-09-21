package com.hmtt.user.controller;

import com.hmtt.common.web.Result;
import com.hmtt.user.config.AuthTokenProperties;
import com.hmtt.user.controller.request.PasswordLoginRequest;
import com.hmtt.user.controller.request.LoginCodeRequest;
import com.hmtt.user.controller.request.PasswordResetCodeRequest;
import com.hmtt.user.controller.request.PasswordResetRequest;
import com.hmtt.user.controller.request.RegistrationCodeRequest;
import com.hmtt.user.controller.request.RegistrationRequest;
import com.hmtt.user.controller.request.SmsLoginRequest;
import com.hmtt.user.domain.dto.PasswordLoginCommand;
import com.hmtt.user.domain.dto.PasswordResetCommand;
import com.hmtt.user.domain.dto.RegistrationCommand;
import com.hmtt.user.domain.dto.SmsLoginCommand;
import com.hmtt.user.domain.vo.AccessTokenVO;
import com.hmtt.user.domain.vo.LoginResultVO;
import com.hmtt.user.exception.AuthException;
import com.hmtt.user.service.AuthService;
import com.hmtt.user.service.SmsVerificationService;
import com.hmtt.user.service.UserPasswordResetService;
import com.hmtt.user.service.UserRegistrationService;
import jakarta.validation.Valid;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户认证接口。
 *
 * <p>负责接收认证请求、转换业务参数并返回统一响应，不在 Controller 中实现认证规则。</p>
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    private final AuthTokenProperties authTokenProperties;

    private final SmsVerificationService smsVerificationService;

    private final UserRegistrationService userRegistrationService;

    private final UserPasswordResetService userPasswordResetService;

    public AuthController(AuthService authService, AuthTokenProperties authTokenProperties,
                          SmsVerificationService smsVerificationService,
                          UserRegistrationService userRegistrationService,
                          UserPasswordResetService userPasswordResetService) {
        this.authService = authService;
        this.authTokenProperties = authTokenProperties;
        this.smsVerificationService = smsVerificationService;
        this.userRegistrationService = userRegistrationService;
        this.userPasswordResetService = userPasswordResetService;
    }

    /**
     * 手机号密码登录。
     *
     * @param request 登录请求
     * @return Access Token 和登录用户公开信息
     */
    @PostMapping("/login")
    public Result<LoginResultVO> passwordLogin(@Valid @RequestBody PasswordLoginRequest request,
                                               HttpServletResponse response) {
        PasswordLoginCommand command = new PasswordLoginCommand(request.getPhone(), request.getPassword());
        LoginResultVO result = authService.passwordLogin(command);
        writeRefreshCookie(response, result.getRefreshToken());
        return Result.success(result);
    }

    /**
     * 发送短信验证码登录所需的验证码；验证码本身不会返回给调用方。
     */
    @PostMapping("/login-codes")
    public Result<Void> sendLoginCode(@Valid @RequestBody LoginCodeRequest request) {
        smsVerificationService.sendLoginCode(request.getPhone());
        return Result.success(null);
    }

    /**
     * 使用手机号和短信验证码登录，并将 Refresh Token 写入 HttpOnly Cookie。
     */
    @PostMapping("/login/sms")
    public Result<LoginResultVO> smsLogin(@Valid @RequestBody SmsLoginRequest request,
                                          HttpServletResponse response) {
        LoginResultVO result = authService.smsLogin(new SmsLoginCommand(request.getPhone(), request.getCode()));
        writeRefreshCookie(response, result.getRefreshToken());
        return Result.success(result);
    }

    /**
     * 发送注册短信验证码；验证码本身不会返回给调用方。
     */
    @PostMapping("/registration-codes")
    public Result<Void> sendRegistrationCode(@Valid @RequestBody RegistrationCodeRequest request) {
        smsVerificationService.sendRegistrationCode(request.getPhone());
        return Result.success(null);
    }

    /**
     * 根据已验证的短信验证码创建普通用户账号；注册成功后仍需使用密码登录。
     */
    @PostMapping("/register")
    public Result<Void> register(@Valid @RequestBody RegistrationRequest request) {
        userRegistrationService.register(new RegistrationCommand(
                request.getPhone(), request.getCode(), request.getPassword()
        ));
        return Result.success(null);
    }

    /**
     * 发送重置密码验证码；不根据手机号是否已注册返回不同结果。
     */
    @PostMapping("/password-reset-codes")
    public Result<Void> sendPasswordResetCode(@Valid @RequestBody PasswordResetCodeRequest request) {
        smsVerificationService.sendPasswordResetCode(request.getPhone());
        return Result.success(null);
    }

    /**
     * 校验短信验证码后更新密码，并注销该用户所有设备会话。
     */
    @PostMapping("/password/reset")
    public Result<Void> resetPassword(@Valid @RequestBody PasswordResetRequest request) {
        userPasswordResetService.reset(new PasswordResetCommand(
                request.getPhone(), request.getCode(), request.getNewPassword()
        ));
        return Result.success(null);
    }

    /**
     * 使用 HttpOnly Cookie 中的 Refresh Token 轮换登录凭证。
     */
    @PostMapping("/refresh")
    public Result<AccessTokenVO> refresh(HttpServletRequest request, HttpServletResponse response) {
        String refreshToken = readRefreshCookie(request);
        if (refreshToken == null) {
            clearRefreshCookie(response);
            throw invalidSession();
        }

        try {
            AccessTokenVO result = authService.refresh(refreshToken);
            writeRefreshCookie(response, result.getRefreshToken());
            return Result.success(result);
        } catch (AuthException exception) {
            clearRefreshCookie(response);
            throw exception;
        }
    }

    /**
     * 注销 Bearer Access Token 对应的当前设备会话。
     */
    @PostMapping("/logout")
    public Result<Void> logout(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                               HttpServletResponse response) {
        authService.logout(extractBearerToken(authorization));
        clearRefreshCookie(response);
        return Result.success(null);
    }

    private void writeRefreshCookie(HttpServletResponse response, String refreshToken) {
        ResponseCookie cookie = ResponseCookie.from(authTokenProperties.getCookie().getName(), refreshToken)
                .httpOnly(true)
                .secure(authTokenProperties.getCookie().isSecure())
                .sameSite(authTokenProperties.getCookie().getSameSite())
                .path("/api/v1/auth")
                .maxAge(authTokenProperties.getRefreshTokenTtl())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(authTokenProperties.getCookie().getName(), "")
                .httpOnly(true)
                .secure(authTokenProperties.getCookie().isSecure())
                .sameSite(authTokenProperties.getCookie().getSameSite())
                .path("/api/v1/auth")
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private String readRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (authTokenProperties.getCookie().getName().equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private String extractBearerToken(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ") || authorization.length() == 7) {
            throw invalidSession();
        }
        return authorization.substring(7);
    }

    private AuthException invalidSession() {
        return new AuthException("登录已失效，请重新登录");
    }
}
