package com.hmtt.user.service;

/**
 * 管理用户身份验证场景中的短信验证码。
 */
public interface SmsVerificationService {

    /**
     * 为手机号生成并发送注册验证码。
     */
    void sendRegistrationCode(String phone);

    /**
     * 为手机号生成并发送登录验证码。
     */
    void sendLoginCode(String phone);

    /**
     * 为手机号生成并发送重置密码验证码。
     */
    void sendPasswordResetCode(String phone);

    /**
     * 校验注册验证码，并在校验成功后立即消费，避免同一验证码被重复使用。
     */
    void verifyAndConsumeRegistrationCode(String phone, String code);

    /**
     * 校验登录验证码，并在校验成功后立即消费，避免同一验证码被重复使用。
     */
    void verifyAndConsumeLoginCode(String phone, String code);

    /**
     * 校验重置密码验证码，并在校验成功后立即消费，避免同一验证码被重复使用。
     */
    void verifyAndConsumePasswordResetCode(String phone, String code);
}
