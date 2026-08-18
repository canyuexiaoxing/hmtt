package com.hmtt.user.security;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 密码安全服务。
 *
 * <p>使用 BCrypt 对密码进行不可逆摘要，数据库只保存摘要值，
 * 不保存也不返回用户的明文密码。</p>
 */
@Component
public class PasswordService {

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    /**
     * 将明文密码编码为 BCrypt 摘要。
     *
     * <p>BCrypt 每次编码都会生成随机盐，因此同一明文密码的摘要通常不同。</p>
     *
     * @param rawPassword 明文密码
     * @return BCrypt 密码摘要
     */
    public String encode(String rawPassword) {
        return passwordEncoder.encode(rawPassword);
    }

    /**
     * 校验明文密码是否与已保存的 BCrypt 摘要匹配。
     *
     * @param rawPassword     待校验的明文密码
     * @param encodedPassword 数据库中保存的密码摘要
     * @return 匹配返回 true，否则返回 false
     */
    public boolean matches(String rawPassword, String encodedPassword) {
        return passwordEncoder.matches(rawPassword, encodedPassword);
    }
}
