package com.hmtt.user.domain.vo;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * 刷新登录状态后返回的短期 Access Token。 刷新接口返回，主要包含新的 Access Token 和有效期
 */
public class AccessTokenVO {

    private String accessToken;

    private Long expiresIn;

    @JsonIgnore
    private String refreshToken;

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
}
