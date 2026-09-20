package com.hmtt.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hmtt.user.domain.dto.PasswordLoginCommand;
import com.hmtt.user.domain.dto.SmsLoginCommand;
import com.hmtt.user.domain.entity.UserAccount;
import com.hmtt.user.domain.vo.AccessTokenVO;
import com.hmtt.user.domain.vo.LoginResultVO;
import com.hmtt.user.domain.vo.LoginUserVO;
import com.hmtt.user.exception.AuthException;
import com.hmtt.user.mapper.UserAccountMapper;
import com.hmtt.user.security.AccessTokenClaims;
import com.hmtt.user.security.JwtTokenService;
import com.hmtt.user.security.LoginSession;
import com.hmtt.user.security.LoginSessionRepository;
import com.hmtt.user.security.PasswordService;
import com.hmtt.user.security.RefreshTokenParts;
import com.hmtt.user.security.RefreshTokenService;
import com.hmtt.user.service.AuthService;
import com.hmtt.user.service.SmsVerificationService;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * 用户身份认证服务实现。
 *
 * <p>负责查询用户账号、检查账号状态、校验密码，并组装允许返回的用户信息。</p>
 */
@Service
public class AuthServiceImpl implements AuthService {

    private static final String BAD_CREDENTIALS = "账号或密码错误";
    private static final String BAD_SMS_CREDENTIALS = "账号或验证码错误";
    private static final String ACCOUNT_DISABLED = "账号已禁用";
    private static final String INVALID_SESSION = "登录已失效，请重新登录";

    private final UserAccountMapper userAccountMapper;

    private final PasswordService passwordService;

    private final JwtTokenService jwtTokenService;

    private final RefreshTokenService refreshTokenService;

    private final LoginSessionRepository loginSessionRepository;

    private final SmsVerificationService smsVerificationService;

    public AuthServiceImpl(UserAccountMapper userAccountMapper, PasswordService passwordService,
                           JwtTokenService jwtTokenService, RefreshTokenService refreshTokenService,
                           LoginSessionRepository loginSessionRepository,
                           SmsVerificationService smsVerificationService) {
        this.userAccountMapper = userAccountMapper;
        this.passwordService = passwordService;
        this.jwtTokenService = jwtTokenService;
        this.refreshTokenService = refreshTokenService;
        this.loginSessionRepository = loginSessionRepository;
        this.smsVerificationService = smsVerificationService;
    }

    /**
     * 完成手机号密码登录，创建当前设备的 Redis 会话并签发两类 Token。
     *
     * @param command 手机号和明文密码
     * @return 包含 Access Token、仅供写入 Cookie 的 Refresh Token，以及用户公开信息的登录结果
     */
    @Override
    public LoginResultVO passwordLogin(PasswordLoginCommand command) {
        UserAccount user = findUserByPhone(command.getPhone());
        validatePasswordLogin(user, command.getPassword());

        return createLoginResult(user);
    }

    /**
     * 完成短信验证码登录，先原子消费验证码，再校验账号状态并签发登录凭证。
     *
     * @param command 手机号和短信验证码
     * @return 包含 Access Token、仅供写入 Cookie 的 Refresh Token，以及用户公开信息的登录结果
     */
    @Override
    public LoginResultVO smsLogin(SmsLoginCommand command) {
        smsVerificationService.verifyAndConsumeLoginCode(command.getPhone(), command.getCode());
        UserAccount user = findUserByPhone(command.getPhone());
        validateAvailableUser(user, BAD_SMS_CREDENTIALS);

        return createLoginResult(user);
    }

    /**
     * 为已认证用户创建当前设备会话，并签发 Token。
     */
    private LoginResultVO createLoginResult(UserAccount user) {
        UUID sessionId = UUID.randomUUID();
        String refreshToken = refreshTokenService.create(sessionId);
        Instant now = Instant.now();
        Instant expiresAt = now.plus(Duration.ofDays(7));
        loginSessionRepository.create(new LoginSession(
                sessionId, user.getId(), refreshTokenService.hash(refreshToken), now, expiresAt
        ));

        LoginResultVO result = new LoginResultVO();
        result.setAccessToken(jwtTokenService.issue(user.getId(), sessionId));
        result.setExpiresIn(1800L);
        result.setRefreshToken(refreshToken);
        result.setUser(toLoginUser(user));
        return result;
    }

    /**
     * 校验当前设备的 Refresh Token，并原子轮换为新的 Refresh Token。
     *
     * @param refreshToken 浏览器 Cookie 携带的完整 Refresh Token
     * @return 新的 Access Token 和仅供写入 Cookie 的新 Refresh Token
     */
    @Override
    public AccessTokenVO refresh(String refreshToken) {
        RefreshTokenParts tokenParts = refreshTokenService.parse(refreshToken);
        LoginSession session = loginSessionRepository.find(tokenParts.sessionId())
                .orElseThrow(this::invalidSession);
        if (!refreshTokenService.matches(tokenParts.rawToken(), session.refreshTokenHash())) {
            throw invalidSession();
        }

        UserAccount user = userAccountMapper.selectById(session.userId());
        if (user == null || Integer.valueOf(1).equals(user.getDeleted())) {
            throw invalidSession();
        }
        if (Integer.valueOf(0).equals(user.getStatus())) {
            throw new AuthException(ACCOUNT_DISABLED);
        }

        Duration remainingTtl = Duration.between(Instant.now(), session.expiresAt());
        if (remainingTtl.isZero() || remainingTtl.isNegative()) {
            loginSessionRepository.delete(session.sessionId());
            throw invalidSession();
        }

        String nextRefreshToken = refreshTokenService.create(session.sessionId());
        boolean rotated = loginSessionRepository.rotate(
                session.sessionId(), session.refreshTokenHash(), refreshTokenService.hash(nextRefreshToken), remainingTtl
        );
        if (!rotated) {
            throw invalidSession();
        }

        AccessTokenVO result = new AccessTokenVO();
        result.setAccessToken(jwtTokenService.issue(user.getId(), session.sessionId()));
        result.setExpiresIn(1800L);
        result.setRefreshToken(nextRefreshToken);
        return result;
    }

    /**
     * 注销 Access Token 所属的当前设备会话。
     *
     * @param accessToken 请求头 Bearer Token 中提取出的 Access Token
     */
    @Override
    public void logout(String accessToken) {
        AccessTokenClaims claims = jwtTokenService.parse(accessToken);
        loginSessionRepository.delete(claims.sessionId());
    }

    /**
     * 按手机号查询一条账号记录。
     */
    private UserAccount findUserByPhone(String phone) {
        return userAccountMapper.selectOne(
                new LambdaQueryWrapper<UserAccount>()
                        .eq(UserAccount::getPhone, phone)
                        .last("LIMIT 1")
        );
    }

    /**
     * 检查账号是否可登录，并使用 BCrypt 校验密码；失败时抛出认证异常。
     */
    private void validatePasswordLogin(UserAccount user, String password) {
        validateAvailableUser(user, BAD_CREDENTIALS);
        // 历史异常数据没有密码摘要时按认证失败处理，禁止绕过密码校验。
        if (user.getPasswordHash() == null || user.getPasswordHash().isBlank()) {
            throw new AuthException(BAD_CREDENTIALS);
        }
        if (!passwordService.matches(password, user.getPasswordHash())) {
            throw new AuthException(BAD_CREDENTIALS);
        }
    }

    /**
     * 校验账号存在、未删除且未禁用；不存在时不泄露手机号是否已注册。
     */
    private void validateAvailableUser(UserAccount user, String missingUserMessage) {
        if (user == null || Integer.valueOf(1).equals(user.getDeleted())) {
            throw new AuthException(missingUserMessage);
        }
        if (Integer.valueOf(0).equals(user.getStatus())) {
            throw new AuthException(ACCOUNT_DISABLED);
        }
    }

    /**
     * 将账号实体转换为可以返回给前端的公开用户信息。
     */
    private LoginUserVO toLoginUser(UserAccount user) {
        // 只返回登录后需要的公开字段，密码摘要和账号内部状态不得进入响应。
        LoginUserVO loginUser = new LoginUserVO();
        loginUser.setId(user.getId());
        loginUser.setPhone(user.getPhone());
        loginUser.setNickname(user.getNickname());
        loginUser.setAvatarUrl(user.getAvatarUrl());
        return loginUser;
    }

    /**
     * 创建统一的“登录已失效”认证异常。
     */
    private AuthException invalidSession() {
        return new AuthException(INVALID_SESSION);
    }
}
