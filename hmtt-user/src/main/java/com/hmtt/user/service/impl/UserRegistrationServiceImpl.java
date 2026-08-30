package com.hmtt.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.user.domain.UserRole;
import com.hmtt.user.domain.dto.RegistrationCommand;
import com.hmtt.user.domain.entity.UserAccount;
import com.hmtt.user.exception.RegistrationException;
import com.hmtt.user.mapper.UserAccountMapper;
import com.hmtt.user.security.PasswordService;
import com.hmtt.user.service.SmsVerificationService;
import com.hmtt.user.service.UserRegistrationService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户注册业务实现。
 */
@Service
public class UserRegistrationServiceImpl implements UserRegistrationService {

    private final UserAccountMapper userAccountMapper;
    private final PasswordService passwordService;
    private final SmsVerificationService smsVerificationService;

    public UserRegistrationServiceImpl(UserAccountMapper userAccountMapper,
                                       PasswordService passwordService,
                                       SmsVerificationService smsVerificationService) {
        this.userAccountMapper = userAccountMapper;
        this.passwordService = passwordService;
        this.smsVerificationService = smsVerificationService;
    }

    /**
     * 校验手机号未注册和短信验证码后，创建默认 USER 角色的账号。
     */
    @Override
    @Transactional
    public void register(RegistrationCommand command) {
        if (existsByPhone(command.getPhone())) {
            throw new RegistrationException("手机号已注册");
        }
        smsVerificationService.verifyAndConsumeRegistrationCode(command.getPhone(), command.getCode());

        UserAccount account = new UserAccount();
        account.setId(IdWorker.getId());
        account.setPhone(command.getPhone());
        account.setPasswordHash(passwordService.encode(command.getPassword()));
        account.setNickname("用户" + command.getPhone().substring(command.getPhone().length() - 4));
        account.setStatus(1);
        account.setRole(UserRole.USER.name());
        account.setDeleted(0);
        try {
            userAccountMapper.insert(account);
        } catch (DuplicateKeyException exception) {
            // 数据库唯一索引兜住并发注册竞争，避免向调用方暴露底层异常。
            throw new RegistrationException("手机号已注册");
        }
    }

    /**
     * 查询手机号是否已被占用；逻辑删除账号仍保留唯一手机号，不允许直接重新注册。
     */
    private boolean existsByPhone(String phone) {
        return userAccountMapper.exists(new LambdaQueryWrapper<UserAccount>()
                .eq(UserAccount::getPhone, phone));
    }
}
