package com.hmtt.user.service;

import com.hmtt.user.config.SmsVerificationProperties;
import com.hmtt.user.exception.SmsCodeRateLimitException;
import com.hmtt.user.exception.SmsVerificationException;
import com.hmtt.user.service.impl.SmsVerificationServiceImpl;
import com.hmtt.user.sms.SmsSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 注册短信验证码服务单元测试。
 */
@ExtendWith(MockitoExtension.class)
class SmsVerificationServiceTest {

    private static final String PHONE = "13900003001";
    private static final String CODE_KEY = "hmtt:auth:sms:register:code:" + PHONE;
    private static final String COOLDOWN_KEY = "hmtt:auth:sms:register:cooldown:" + PHONE;
    private static final String LOGIN_CODE_KEY = "hmtt:auth:sms:login:code:" + PHONE;
    private static final String LOGIN_COOLDOWN_KEY = "hmtt:auth:sms:login:cooldown:" + PHONE;
    private static final String RESET_CODE_KEY = "hmtt:auth:sms:reset:code:" + PHONE;
    private static final String RESET_COOLDOWN_KEY = "hmtt:auth:sms:reset:cooldown:" + PHONE;

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private SmsSender smsSender;

    private SmsVerificationService smsVerificationService;

    @BeforeEach
    void setUp() {
        SmsVerificationProperties properties = new SmsVerificationProperties();
        properties.setCodeTtl(Duration.ofMinutes(5));
        properties.setSendCooldown(Duration.ofMinutes(1));
        smsVerificationService = new SmsVerificationServiceImpl(stringRedisTemplate, properties, smsSender);
    }

    @Test
    void shouldStoreSixDigitRegistrationCodeWithConfiguredExpiry() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(COOLDOWN_KEY, "1", Duration.ofMinutes(1))).thenReturn(true);

        smsVerificationService.sendRegistrationCode(PHONE);

        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(eq(CODE_KEY), codeCaptor.capture(), eq(Duration.ofMinutes(5)));
        verify(smsSender).sendVerificationCode(PHONE, codeCaptor.getValue());
        assertThat(codeCaptor.getValue()).matches("\\d{6}");
    }

    @Test
    void shouldRejectCodeRequestDuringCooldown() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(COOLDOWN_KEY, "1", Duration.ofMinutes(1))).thenReturn(false);

        assertThatThrownBy(() -> smsVerificationService.sendRegistrationCode(PHONE))
                .isInstanceOf(SmsCodeRateLimitException.class)
                .hasMessage("验证码发送过于频繁，请稍后再试");

        verify(smsSender, never()).sendVerificationCode(anyString(), anyString());
    }

    @Test
    void shouldConsumeCodeWhenItMatches() {
        when(stringRedisTemplate.execute(org.mockito.ArgumentMatchers.<DefaultRedisScript<Long>>any(),
                eq(List.of(CODE_KEY)), eq("123456")))
                .thenReturn(1L);

        smsVerificationService.verifyAndConsumeRegistrationCode(PHONE, "123456");
    }

    @Test
    void shouldRejectMissingOrIncorrectCode() {
        when(stringRedisTemplate.execute(org.mockito.ArgumentMatchers.<DefaultRedisScript<Long>>any(),
                eq(List.of(CODE_KEY)), eq("123456")))
                .thenReturn(0L);

        assertThatThrownBy(() -> smsVerificationService.verifyAndConsumeRegistrationCode(PHONE, "123456"))
                .isInstanceOf(SmsVerificationException.class)
                .hasMessage("验证码无效或已过期");
    }

    @Test
    void shouldStoreLoginCodeInDedicatedRedisKey() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(LOGIN_COOLDOWN_KEY, "1", Duration.ofMinutes(1))).thenReturn(true);

        smsVerificationService.sendLoginCode(PHONE);

        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(eq(LOGIN_CODE_KEY), codeCaptor.capture(), eq(Duration.ofMinutes(5)));
        verify(smsSender).sendVerificationCode(PHONE, codeCaptor.getValue());
        assertThat(codeCaptor.getValue()).matches("\\d{6}");
    }

    @Test
    void shouldConsumeLoginCodeWhenItMatches() {
        when(stringRedisTemplate.execute(org.mockito.ArgumentMatchers.<DefaultRedisScript<Long>>any(),
                eq(List.of(LOGIN_CODE_KEY)), eq("123456")))
                .thenReturn(1L);

        smsVerificationService.verifyAndConsumeLoginCode(PHONE, "123456");
    }

    @Test
    void shouldStorePasswordResetCodeInDedicatedRedisKey() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(RESET_COOLDOWN_KEY, "1", Duration.ofMinutes(1))).thenReturn(true);

        smsVerificationService.sendPasswordResetCode(PHONE);

        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(eq(RESET_CODE_KEY), codeCaptor.capture(), eq(Duration.ofMinutes(5)));
        verify(smsSender).sendVerificationCode(PHONE, codeCaptor.getValue());
        assertThat(codeCaptor.getValue()).matches("\\d{6}");
    }

    @Test
    void shouldConsumePasswordResetCodeWhenItMatches() {
        when(stringRedisTemplate.execute(org.mockito.ArgumentMatchers.<DefaultRedisScript<Long>>any(),
                eq(List.of(RESET_CODE_KEY)), eq("123456")))
                .thenReturn(1L);

        smsVerificationService.verifyAndConsumePasswordResetCode(PHONE, "123456");
    }
}
