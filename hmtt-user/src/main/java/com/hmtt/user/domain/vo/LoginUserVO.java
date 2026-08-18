package com.hmtt.user.domain.vo;

/**
 * 登录成功后的用户视图对象。
 *
 * <p>只包含允许返回给调用方的用户公开信息，不得包含密码摘要等敏感字段。</p>
 */
public class LoginUserVO {

    private Long id;

    private String phone;

    private String nickname;

    private String avatarUrl;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }
}
