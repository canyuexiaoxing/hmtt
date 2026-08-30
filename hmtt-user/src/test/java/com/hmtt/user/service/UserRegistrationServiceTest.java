package com.hmtt.user.service;

import com.hmtt.user.domain.UserRole;
import com.hmtt.user.domain.dto.RegistrationCommand;
import com.hmtt.user.domain.entity.UserAccount;
import com.hmtt.user.exception.RegistrationException;
import com.hmtt.user.mapper.UserAccountMapper;
import com.hmtt.user.security.PasswordService;
import com.hmtt.user.service.impl.UserRegistrationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 用户注册服务单元测试。
 */
@ExtendWith(MockitoExtension.class)
class UserRegistrationServiceTest {

    private static final RegistrationCommand COMMAND = new RegistrationCommand(
            "13900003001", "123456", "hmtt123456"
    );

    @Mock
    private UserAccountMapper userAccountMapper;

    @Mock
    private PasswordService passwordService;

    @Mock
    private SmsVerificationService smsVerificationService;

    private UserRegistrationService userRegistrationService;

    @BeforeEach
    void setUp() {
        userRegistrationService = new UserRegistrationServiceImpl(
                userAccountMapper, passwordService, smsVerificationService
        );
    }

    @Test
    void shouldCreateUserAccountAfterCodeIsVerified() {
        when(userAccountMapper.exists(any())).thenReturn(false);
        when(passwordService.encode("hmtt123456")).thenReturn("bcrypt-hash");

        userRegistrationService.register(COMMAND);

        ArgumentCaptor<UserAccount> accountCaptor = ArgumentCaptor.forClass(UserAccount.class);
        verify(smsVerificationService).verifyAndConsumeRegistrationCode("13900003001", "123456");
        verify(userAccountMapper).insert(accountCaptor.capture());
        UserAccount account = accountCaptor.getValue();
        assertThat(account.getId()).isNotNull();
        assertThat(account.getPhone()).isEqualTo("13900003001");
        assertThat(account.getPasswordHash()).isEqualTo("bcrypt-hash");
        assertThat(account.getNickname()).isEqualTo("用户3001");
        assertThat(account.getRole()).isEqualTo(UserRole.USER.name());
        assertThat(account.getStatus()).isEqualTo(1);
        assertThat(account.getDeleted()).isZero();
    }

    @Test
    void shouldRejectAlreadyRegisteredPhoneBeforeConsumingCode() {
        when(userAccountMapper.exists(any())).thenReturn(true);

        assertThatThrownBy(() -> userRegistrationService.register(COMMAND))
                .isInstanceOf(RegistrationException.class)
                .hasMessage("手机号已注册");

        verify(smsVerificationService, never()).verifyAndConsumeRegistrationCode(any(), any());
        verify(userAccountMapper, never()).insert(any(UserAccount.class));
    }

    @Test
    void shouldTranslateConcurrentDuplicatePhoneToRegistrationConflict() {
        when(userAccountMapper.exists(any())).thenReturn(false);
        when(passwordService.encode("hmtt123456")).thenReturn("bcrypt-hash");
        when(userAccountMapper.insert(any(UserAccount.class))).thenThrow(new DuplicateKeyException("duplicate phone"));

        assertThatThrownBy(() -> userRegistrationService.register(COMMAND))
                .isInstanceOf(RegistrationException.class)
                .hasMessage("手机号已注册");

        verify(smsVerificationService).verifyAndConsumeRegistrationCode(eq("13900003001"), eq("123456"));
    }
}
