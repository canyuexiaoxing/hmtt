package com.hmtt.user.config;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * 短信验证码的有效期和发送频率限制。
 */
@Validated
@ConfigurationProperties(prefix = "hmtt.sms")
public class SmsVerificationProperties {

    @NotNull
    private Duration codeTtl = Duration.ofMinutes(5);

    @NotNull
    private Duration sendCooldown = Duration.ofMinutes(1);

    public Duration getCodeTtl() {
        return codeTtl;
    }

    public void setCodeTtl(Duration codeTtl) {
        this.codeTtl = codeTtl;
    }

    public Duration getSendCooldown() {
        return sendCooldown;
    }

    public void setSendCooldown(Duration sendCooldown) {
        this.sendCooldown = sendCooldown;
    }
}
