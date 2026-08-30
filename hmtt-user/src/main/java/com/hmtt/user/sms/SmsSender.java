package com.hmtt.user.sms;

/**
 * 向外部短信渠道投递验证码的抽象。
 */
public interface SmsSender {

    /**
     * 将验证码发送到指定手机号。
     */
    void sendVerificationCode(String phone, String code);
}
