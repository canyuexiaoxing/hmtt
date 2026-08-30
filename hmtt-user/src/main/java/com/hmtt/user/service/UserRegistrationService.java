package com.hmtt.user.service;

import com.hmtt.user.domain.dto.RegistrationCommand;

/**
 * 用户注册业务服务。
 */
public interface UserRegistrationService {

    /**
     * 校验验证码并创建普通用户账号。
     */
    void register(RegistrationCommand command);
}
