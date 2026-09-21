package com.hmtt.user.controller;

import com.hmtt.common.web.Result;
import com.hmtt.user.config.AuthTokenProperties;
import com.hmtt.user.controller.request.PasswordResetCodeRequest;
import com.hmtt.user.controller.request.PasswordResetRequest;
import com.hmtt.user.domain.dto.PasswordResetCommand;
import com.hmtt.user.service.AuthService;
import com.hmtt.user.service.SmsVerificationService;
import com.hmtt.user.service.UserPasswordResetService;
import com.hmtt.user.service.UserRegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

/**
 * 重置密码控制器单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AuthControllerPasswordResetTest {

    private static final String PHONE = "13900003001";

    @Mock
    private AuthService authService;

    @Mock
    private SmsVerificationService smsVerificationService;

    @Mock
    private UserRegistrationService userRegistrationService;

    @Mock
    private UserPasswordResetService userPasswordResetService;

    private AuthController authController;

    @BeforeEach
    void setUp() {
        authController = new AuthController(
                authService,
                new AuthTokenProperties(),
                smsVerificationService,
                userRegistrationService,
                userPasswordResetService
        );
    }

    @Test
    void shouldSendPasswordResetCode() {
        PasswordResetCodeRequest request = new PasswordResetCodeRequest();
        request.setPhone(PHONE);

        Result<Void> result = authController.sendPasswordResetCode(request);

        verify(smsVerificationService).sendPasswordResetCode(PHONE);
        assertThat(result.getCode()).isZero();
    }

    @Test
    void shouldPassPasswordResetRequestToService() {
        PasswordResetRequest request = new PasswordResetRequest();
        request.setPhone(PHONE);
        request.setCode("123456");
        request.setNewPassword("newPassword123");

        Result<Void> result = authController.resetPassword(request);

        ArgumentCaptor<PasswordResetCommand> commandCaptor = ArgumentCaptor.forClass(PasswordResetCommand.class);
        verify(userPasswordResetService).reset(commandCaptor.capture());
        assertThat(commandCaptor.getValue().getPhone()).isEqualTo(PHONE);
        assertThat(commandCaptor.getValue().getCode()).isEqualTo("123456");
        assertThat(commandCaptor.getValue().getNewPassword()).isEqualTo("newPassword123");
        assertThat(result.getCode()).isZero();
        assertThat(result.getData()).isNull();
    }
}
