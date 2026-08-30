package com.hmtt.user.domain.dto;

/**
 * 注册业务层接收的参数，避免 Controller 请求对象直接进入业务层。
 */
public class RegistrationCommand {

    private final String phone;
    private final String code;
    private final String password;

    public RegistrationCommand(String phone, String code, String password) {
        this.phone = phone;
        this.code = code;
        this.password = password;
    }

    public String getPhone() {
        return phone;
    }

    public String getCode() {
        return code;
    }

    public String getPassword() {
        return password;
    }
}
