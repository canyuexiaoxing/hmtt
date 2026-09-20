package com.hmtt.user.domain.dto;

/**
 * 手机号短信验证码登录命令。
 *
 * <p>封装认证服务执行短信登录所需的输入参数，不承载 HTTP 或数据库职责。</p>
 */
public class SmsLoginCommand {

    private String phone;

    private String code;

    public SmsLoginCommand() {
    }

    public SmsLoginCommand(String phone, String code) {
        this.phone = phone;
        this.code = code;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }
}
