package com.hmtt.user.service;

import com.hmtt.user.domain.dto.PasswordResetCommand;

/**
 * 用户密码重置业务契约。
 */
public interface UserPasswordResetService {

    /**
     * 校验重置验证码、更新 BCrypt 密码摘要并注销该用户全部设备会话。
     */
    void reset(PasswordResetCommand command);
}
