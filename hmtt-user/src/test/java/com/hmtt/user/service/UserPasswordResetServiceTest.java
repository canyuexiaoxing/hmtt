package com.hmtt.user.service;

import com.hmtt.user.domain.dto.PasswordResetCommand;
import com.hmtt.user.domain.entity.UserAccount;
import com.hmtt.user.mapper.UserAccountMapper;
import com.hmtt.user.security.LoginSessionRepository;
import com.hmtt.user.security.PasswordService;
import com.hmtt.user.service.impl.UserPasswordResetServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 重置密码业务单元测试。
 */
@ExtendWith(MockitoExtension.class)
class UserPasswordResetServiceTest {

    private static final String PHONE = "13900003001";
    private static final String NEW_PASSWORD = "newPassword123";

    @Mock
    private UserAccountMapper userAccountMapper;

    @Mock
    private PasswordService passwordService;

    @Mock
    private SmsVerificationService smsVerificationService;

    @Mock
    private LoginSessionRepository loginSessionRepository;

    @Test
    void shouldReplacePasswordAndRevokeAllSessionsForAvailableUser() {
        UserAccount user = availableUser();
        when(userAccountMapper.selectByPhoneForUpdate(PHONE)).thenReturn(user);
        when(passwordService.encode(NEW_PASSWORD)).thenReturn("bcrypt-hash");
        when(userAccountMapper.updateById(user)).thenReturn(1);
        UserPasswordResetService service = new UserPasswordResetServiceImpl(
                userAccountMapper, passwordService, smsVerificationService, loginSessionRepository
        );

        service.reset(new PasswordResetCommand(PHONE, "123456", NEW_PASSWORD));

        InOrder inOrder = inOrder(smsVerificationService, passwordService, userAccountMapper, loginSessionRepository);
        inOrder.verify(smsVerificationService).verifyAndConsumePasswordResetCode(PHONE, "123456");
        inOrder.verify(userAccountMapper).selectByPhoneForUpdate(PHONE);
        inOrder.verify(passwordService).encode(NEW_PASSWORD);
        inOrder.verify(userAccountMapper).updateById(user);
        inOrder.verify(loginSessionRepository).deleteAllByUserId(user.getId());
        assertThat(user.getPasswordHash()).isEqualTo("bcrypt-hash");
    }

    private UserAccount availableUser() {
        UserAccount user = new UserAccount();
        user.setId(1001L);
        user.setPhone(PHONE);
        user.setStatus(1);
        user.setDeleted(0);
        return user;
    }
}
