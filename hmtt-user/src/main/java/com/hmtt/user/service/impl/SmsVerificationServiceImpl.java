package com.hmtt.user.service.impl;

import com.hmtt.user.config.SmsVerificationProperties;
import com.hmtt.user.exception.SmsCodeRateLimitException;
import com.hmtt.user.exception.SmsVerificationException;
import com.hmtt.user.service.SmsVerificationService;
import com.hmtt.user.sms.SmsSender;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.List;

/**
 * 使用 Redis 管理不同认证用途的短信验证码和发送冷却时间。
 */
@Service
public class SmsVerificationServiceImpl implements SmsVerificationService {

    private static final String REGISTER_CODE_KEY_PREFIX = "hmtt:auth:sms:register:code:";
    private static final String REGISTER_COOLDOWN_KEY_PREFIX = "hmtt:auth:sms:register:cooldown:";
    private static final String LOGIN_CODE_KEY_PREFIX = "hmtt:auth:sms:login:code:";
    private static final String LOGIN_COOLDOWN_KEY_PREFIX = "hmtt:auth:sms:login:cooldown:";
    private static final String PASSWORD_RESET_CODE_KEY_PREFIX = "hmtt:auth:sms:reset:code:";
    private static final String PASSWORD_RESET_COOLDOWN_KEY_PREFIX = "hmtt:auth:sms:reset:cooldown:";
    private static final DefaultRedisScript<Long> VERIFY_AND_DELETE_CODE_SCRIPT = new DefaultRedisScript<>(
            "local code = redis.call('GET', KEYS[1])\n"
                    + "if code == ARGV[1] then\n"
                    + "  redis.call('DEL', KEYS[1])\n"
                    + "  return 1\n"
                    + "end\n"
                    + "return 0",
            Long.class
    );

    private final StringRedisTemplate stringRedisTemplate;

    private final SmsVerificationProperties properties;

    private final SmsSender smsSender;

    private final SecureRandom secureRandom = new SecureRandom();

    public SmsVerificationServiceImpl(StringRedisTemplate stringRedisTemplate,
                                      SmsVerificationProperties properties,
                                      SmsSender smsSender) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.properties = properties;
        this.smsSender = smsSender;
    }

    /**
     * 生成六位注册验证码，写入 Redis 后由当前短信发送器投递。
     */
    @Override
    public void sendRegistrationCode(String phone) {
        sendCode(phone, REGISTER_CODE_KEY_PREFIX, REGISTER_COOLDOWN_KEY_PREFIX);
    }

    /**
     * 生成六位登录验证码，使用独立 Redis 键避免与注册验证码混用。
     */
    @Override
    public void sendLoginCode(String phone) {
        sendCode(phone, LOGIN_CODE_KEY_PREFIX, LOGIN_COOLDOWN_KEY_PREFIX);
    }

    /**
     * 生成六位重置密码验证码，使用独立 Redis 键避免与注册、登录验证码混用。
     */
    @Override
    public void sendPasswordResetCode(String phone) {
        sendCode(phone, PASSWORD_RESET_CODE_KEY_PREFIX, PASSWORD_RESET_COOLDOWN_KEY_PREFIX);
    }

    /**
     * 通过 Redis Lua 脚本原子地完成验证码比对与删除，避免并发注册重复消费同一验证码。
     */
    @Override
    public void verifyAndConsumeRegistrationCode(String phone, String code) {
        verifyAndConsumeCode(REGISTER_CODE_KEY_PREFIX + phone, code);
    }

    /**
     * 通过 Redis Lua 脚本原子地完成验证码比对与删除，避免并发登录重复消费同一验证码。
     */
    @Override
    public void verifyAndConsumeLoginCode(String phone, String code) {
        verifyAndConsumeCode(LOGIN_CODE_KEY_PREFIX + phone, code);
    }

    /**
     * 通过 Redis Lua 脚本原子地完成重置密码验证码比对与删除。
     */
    @Override
    public void verifyAndConsumePasswordResetCode(String phone, String code) {
        verifyAndConsumeCode(PASSWORD_RESET_CODE_KEY_PREFIX + phone, code);
    }

    private void sendCode(String phone, String codeKeyPrefix, String cooldownKeyPrefix) {
        String cooldownKey = cooldownKeyPrefix + phone;
        Boolean accepted = stringRedisTemplate.opsForValue()
                .setIfAbsent(cooldownKey, "1", properties.getSendCooldown());
        if (!Boolean.TRUE.equals(accepted)) {
            throw new SmsCodeRateLimitException("验证码发送过于频繁，请稍后再试");
        }

        String code = generateCode();
        String codeKey = codeKeyPrefix + phone;
        try {
            stringRedisTemplate.opsForValue().set(codeKey, code, properties.getCodeTtl());
            smsSender.sendVerificationCode(phone, code);
        } catch (RuntimeException exception) {
            stringRedisTemplate.delete(List.of(codeKey, cooldownKey));
            throw exception;
        }
    }

    private void verifyAndConsumeCode(String codeKey, String code) {
        Long matched = stringRedisTemplate.execute(
                VERIFY_AND_DELETE_CODE_SCRIPT,
                List.of(codeKey),
                code
        );
        if (!Long.valueOf(1L).equals(matched)) {
            throw new SmsVerificationException("验证码无效或已过期");
        }
    }

    private String generateCode() {
        return String.format("%06d", secureRandom.nextInt(1_000_000));
    }
}
