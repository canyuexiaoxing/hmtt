ALTER TABLE user_account
    ADD COLUMN role VARCHAR(16) NOT NULL DEFAULT 'USER'
    COMMENT '角色：USER 普通用户，AUDITOR 审核员'
        AFTER status;