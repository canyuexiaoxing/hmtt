package com.hmtt.user.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hmtt.user.domain.entity.UserAccount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class UserAccountMapperTest {

    private static final Long TEST_USER_ID = 1000000000000000001L;
    private static final String TEST_PHONE = "13900000001";

    @Autowired
    private UserAccountMapper userAccountMapper;

    @AfterEach
    void cleanUp() {
        userAccountMapper.deleteById(TEST_USER_ID);
    }

    @Test
    void shouldReadUserAccountByPhone() {
        userAccountMapper.deleteById(TEST_USER_ID);

        UserAccount account = new UserAccount();
        account.setId(TEST_USER_ID);
        account.setPhone(TEST_PHONE);
        account.setNickname("测试用户");
        account.setStatus(1);
        account.setDeleted(0);

        userAccountMapper.insert(account);

        UserAccount found = userAccountMapper.selectOne(
                new LambdaQueryWrapper<UserAccount>()
                        .eq(UserAccount::getPhone, TEST_PHONE)
        );

        assertThat(found).isNotNull();
        assertThat(found.getId()).isEqualTo(TEST_USER_ID);
        assertThat(found.getPhone()).isEqualTo(TEST_PHONE);
        assertThat(found.getNickname()).isEqualTo("测试用户");
        assertThat(found.getStatus()).isEqualTo(1);
        assertThat(found.getDeleted()).isEqualTo(0);
        assertThat(found.getCreatedTime()).isNotNull();
        assertThat(found.getUpdatedTime()).isNotNull();
    }
}
