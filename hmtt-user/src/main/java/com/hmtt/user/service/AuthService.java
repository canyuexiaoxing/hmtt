package com.hmtt.user.service;

import com.hmtt.user.domain.dto.PasswordLoginCommand;
import com.hmtt.user.domain.dto.SmsLoginCommand;
import com.hmtt.user.domain.vo.AccessTokenVO;
import com.hmtt.user.domain.vo.LoginResultVO;

/**
 * 用户身份认证服务。
 */
public interface AuthService {

    /**
     * 使用手机号和密码完成身份认证。
     *
     * @param command 密码登录参数
     * @return Access Token、Refresh Token 和用户公开信息
     */
    LoginResultVO passwordLogin(PasswordLoginCommand command);

    /**
     * 使用手机号和登录短信验证码完成身份认证。
     *
     * @param command 短信登录参数
     * @return Access Token、Refresh Token 和用户公开信息
     */
    LoginResultVO smsLogin(SmsLoginCommand command);

    /**
     * 使用当前设备的 Refresh Token 轮换登录凭证。
     */
    AccessTokenVO refresh(String refreshToken);

    /**
     * 注销 Access Token 所属的当前设备会话。
     */
    void logout(String accessToken);
}
