package com.hmtt.user.service.impl;

import com.hmtt.user.domain.dto.PasswordResetCommand;
import com.hmtt.user.domain.entity.UserAccount;
import com.hmtt.user.exception.AuthException;
import com.hmtt.user.mapper.UserAccountMapper;
import com.hmtt.user.security.LoginSessionRepository;
import com.hmtt.user.security.PasswordService;
import com.hmtt.user.service.SmsVerificationService;
import com.hmtt.user.service.UserPasswordResetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户密码重置业务实现。
 */
@Service
public class UserPasswordResetServiceImpl implements UserPasswordResetService {

    private static final String INVALID_RESET_REQUEST = "账号或验证码错误";

    private final UserAccountMapper userAccountMapper;
    private final PasswordService passwordService;
    private final SmsVerificationService smsVerificationService;
    private final LoginSessionRepository loginSessionRepository;

    public UserPasswordResetServiceImpl(UserAccountMapper userAccountMapper,
                                        PasswordService passwordService,
                                        SmsVerificationService smsVerificationService,
                                        LoginSessionRepository loginSessionRepository) {
        this.userAccountMapper = userAccountMapper;
        this.passwordService = passwordService;
        this.smsVerificationService = smsVerificationService;
        this.loginSessionRepository = loginSessionRepository;
    }

    /**
     * 原子消费验证码后锁定账号，更新密码并删除全部 Redis 登录会话。
     */
    @Override
    @Transactional
    public void reset(PasswordResetCommand command) {
        smsVerificationService.verifyAndConsumePasswordResetCode(command.getPhone(), command.getCode());
        UserAccount user = userAccountMapper.selectByPhoneForUpdate(command.getPhone());
        validateAvailableUser(user);

        user.setPasswordHash(passwordService.encode(command.getNewPassword()));
        if (userAccountMapper.updateById(user) != 1) {
            throw new IllegalStateException("更新用户密码失败");
        }
        loginSessionRepository.deleteAllByUserId(user.getId());
    }

    private void validateAvailableUser(UserAccount user) {
        if (user == null || Integer.valueOf(1).equals(user.getDeleted())
                || Integer.valueOf(0).equals(user.getStatus())) {
            throw new AuthException(INVALID_RESET_REQUEST);
        }
    }
}
