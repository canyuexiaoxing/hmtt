package com.hmtt.user.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 本地开发环境的短信发送器：只记录验证码，不调用真实短信平台。
 */
@Component
@Profile({"dev", "test"})
public class LocalLoggingSmsSender implements SmsSender {

    private static final Logger LOGGER = LoggerFactory.getLogger(LocalLoggingSmsSender.class);

    /**
     * 在本地日志输出验证码，避免开发阶段产生短信费用。
     */
    @Override
    public void sendVerificationCode(String phone, String code) {
        LOGGER.info("本地短信验证码已生成: phone={}, code={}", maskPhone(phone), code);
    }

    private String maskPhone(String phone) {
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }
}
