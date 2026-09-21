package com.hmtt.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hmtt.user.domain.entity.UserAccount;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 用户账号数据访问接口。
 *
 * <p>继承 MyBatis-Plus 的通用 Mapper，提供 user_account 表的基础增删改查能力。</p>
 */
public interface UserAccountMapper extends BaseMapper<UserAccount> {

    /**
     * 在当前事务内锁定手机号对应的账号行，串行化登录与重置密码操作。
     */
    @Select("""
            SELECT id, phone, password_hash AS passwordHash, nickname, avatar_url AS avatarUrl,
                   status, role, created_time AS createdTime, updated_time AS updatedTime, deleted
            FROM user_account
            WHERE phone = #{phone}
            LIMIT 1
            FOR UPDATE
            """)
    UserAccount selectByPhoneForUpdate(@Param("phone") String phone);
}
