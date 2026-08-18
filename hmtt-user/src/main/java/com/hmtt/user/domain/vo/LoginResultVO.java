package com.hmtt.user.domain.vo;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * 密码登录成功后的结果。 登录接口返回，包含 Access Token、有效期、用户信息
 *
 * <p>Refresh Token 仅供 Controller 写入 HttpOnly Cookie，不得出现在 JSON 响应中。</p>
 */
public class LoginResultVO {

    private String accessToken;

    private Long expiresIn;

    @JsonIgnore
    private String refreshToken;

    private LoginUserVO user;

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    public Long getExpiresIn() {
        return expiresIn;
    }

    public void setExpiresIn(Long expiresIn) {
        this.expiresIn = expiresIn;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public void setRefreshToken(String refreshToken) {
        this.refreshToken = refreshToken;
    }

    public LoginUserVO getUser() {
        return user;
    }

    public void setUser(LoginUserVO user) {
        this.user = user;
    }
}
