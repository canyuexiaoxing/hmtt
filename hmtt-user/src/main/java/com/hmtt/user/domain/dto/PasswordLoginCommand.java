package com.hmtt.user.domain.dto;

/**
 * 手机号密码登录命令。
 *
 * <p>封装认证服务执行密码登录所需的输入参数，不承载数据库持久化职责。</p>
 */
public class PasswordLoginCommand {

    private String phone;

    private String password;

    public PasswordLoginCommand() {
    }

    public PasswordLoginCommand(String phone, String password) {
        this.phone = phone;
        this.password = password;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }
}
