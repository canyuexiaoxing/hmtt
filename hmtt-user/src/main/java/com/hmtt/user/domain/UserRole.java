package com.hmtt.user.domain;

/**
 * 用户当前拥有的业务角色。
 */
public enum UserRole {

    /** 普通用户，可管理自己的稿件。 */
    USER,

    /** 审核员，可执行稿件审核操作。 */
    AUDITOR;

    /**
     * 将数据库中的角色值转换为受限的角色枚举。
     *
     * @param value 数据库存储的角色值
     * @return 已验证的用户角色
     */
    public static UserRole fromValue(String value) {
        return UserRole.valueOf(value);
    }
}
