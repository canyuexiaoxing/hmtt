package com.hmtt.user.domain.dto;

/**
 * 手机号验证码重置密码的业务输入参数。
 */
public class PasswordResetCommand {

    private String phone;

    private String code;

    private String newPassword;

    public PasswordResetCommand(String phone, String code, String newPassword) {
        this.phone = phone;
        this.code = code;
        this.newPassword = newPassword;
    }

    public String getPhone() {
        return phone;
    }

    public String getCode() {
        return code;
    }

    public String getNewPassword() {
        return newPassword;
    }
}
