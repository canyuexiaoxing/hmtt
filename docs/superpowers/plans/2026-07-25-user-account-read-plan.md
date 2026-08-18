# User Account Read Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make `hmtt-user` read the `hmtt_user.user_account` table through MyBatis-Plus.

**Architecture:** `hmtt-user` owns the `user_account` table mapping through a focused entity and mapper. A Spring Boot integration test inserts one row, reads it through `UserAccountMapper`, asserts field mapping, and cleans the row afterward.

**Tech Stack:** Java 17, Maven 3.9.14, Spring Boot 3.5.0, Spring Cloud Alibaba 2025.0.0.0, MyBatis-Plus 3.5.12, MySQL 8.4, Nacos 2.3.2, JUnit 5.

## Global Constraints

- Project root is `E:\workp\hmsc`.
- This phase only implements `hmtt-user` reading `hmtt_user.user_account`.
- Do not implement login, registration, password validation, JWT, Redis login state, SMS captcha, or frontend.
- MyBatis-Plus version comes from the parent POM dependency management.
- Test data must be removed after the test.
- The test assumes Docker MySQL and Nacos are running and `user_account` already exists through Flyway.

---

## File Structure

- Modify `E:\workp\hmsc\hmtt-user\pom.xml`: add MyBatis-Plus starter and Spring Boot test starter.
- Modify `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\UserApplication.java`: add mapper scanning if needed.
- Create `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\domain\entity\UserAccount.java`: database entity for `user_account`.
- Create `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\mapper\UserAccountMapper.java`: MyBatis-Plus mapper.
- Create `E:\workp\hmsc\hmtt-user\src\test\java\com\hmtt\user\mapper\UserAccountMapperTest.java`: integration test for insert/read/delete.

---

### Task 1: Add Dependencies

**Files:**
- Modify: `E:\workp\hmsc\hmtt-user\pom.xml`

**Interfaces:**
- Consumes: parent POM dependency management for `mybatis-plus-spring-boot3-starter`.
- Produces: MyBatis-Plus and Spring Boot test classes on `hmtt-user` classpath.

- [ ] **Step 1: Add dependencies**

Add these dependencies inside `hmtt-user/pom.xml` `<dependencies>`:

```xml
        <dependency>
            <groupId>com.baomidou</groupId>
            <artifactId>mybatis-plus-spring-boot3-starter</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
```

- [ ] **Step 2: Validate Maven model**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -am validate
```

Expected: `BUILD SUCCESS`.

---

### Task 2: Write Failing Mapper Integration Test

**Files:**
- Create: `E:\workp\hmsc\hmtt-user\src\test\java\com\hmtt\user\mapper\UserAccountMapperTest.java`

**Interfaces:**
- Consumes: desired `com.hmtt.user.mapper.UserAccountMapper` and `com.hmtt.user.domain.entity.UserAccount`.
- Produces: failing test proving mapper/entity are missing before implementation.

- [ ] **Step 1: Write the test first**

Create `UserAccountMapperTest.java`:

```java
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
```

- [ ] **Step 2: Run test and verify RED**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -Dtest=UserAccountMapperTest test
```

Expected: compile failure because `UserAccount` and `UserAccountMapper` do not exist.

---

### Task 3: Implement Entity and Mapper

**Files:**
- Create: `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\domain\entity\UserAccount.java`
- Create: `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\mapper\UserAccountMapper.java`
- Modify: `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\UserApplication.java`

**Interfaces:**
- Consumes: table `user_account`.
- Produces:
  - `com.hmtt.user.domain.entity.UserAccount`
  - `com.hmtt.user.mapper.UserAccountMapper extends BaseMapper<UserAccount>`

- [ ] **Step 1: Create `UserAccount` entity**

Create `UserAccount.java`:

```java
package com.hmtt.user.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("user_account")
public class UserAccount {

    @TableId
    private Long id;

    private String phone;

    private String passwordHash;

    private String nickname;

    private String avatarUrl;

    private Integer status;

    private LocalDateTime createdTime;

    private LocalDateTime updatedTime;

    private Integer deleted;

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

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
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

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public LocalDateTime getCreatedTime() {
        return createdTime;
    }

    public void setCreatedTime(LocalDateTime createdTime) {
        this.createdTime = createdTime;
    }

    public LocalDateTime getUpdatedTime() {
        return updatedTime;
    }

    public void setUpdatedTime(LocalDateTime updatedTime) {
        this.updatedTime = updatedTime;
    }

    public Integer getDeleted() {
        return deleted;
    }

    public void setDeleted(Integer deleted) {
        this.deleted = deleted;
    }
}
```

- [ ] **Step 2: Create `UserAccountMapper`**

Create `UserAccountMapper.java`:

```java
package com.hmtt.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hmtt.user.domain.entity.UserAccount;

public interface UserAccountMapper extends BaseMapper<UserAccount> {
}
```

- [ ] **Step 3: Add mapper scanning**

Modify `UserApplication.java` to:

```java
package com.hmtt.user;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@MapperScan("com.hmtt.user.mapper")
@SpringBootApplication
public class UserApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserApplication.class, args);
    }
}
```

- [ ] **Step 4: Run test and verify GREEN**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -Dtest=UserAccountMapperTest test
```

Expected: `UserAccountMapperTest` passes.

---

### Task 4: Final Verification

**Files:**
- No additional source changes.

**Interfaces:**
- Consumes: completed mapper implementation and test.
- Produces: full impacted-module verification.

- [ ] **Step 1: Run impacted modules test suite**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -am test
```

Expected:

```text
BUILD SUCCESS
Tests run: 3, Failures: 0, Errors: 0
```

- [ ] **Step 2: Verify test data cleanup**

Run from `E:\workp\hmsc`:

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker exec hmtt-mysql mysql -uhmtt -phmtt123456 hmtt_user -e "SELECT COUNT(*) AS test_rows FROM user_account WHERE id = 1000000000000000001 OR phone = '13900000001';"
```

Expected:

```text
test_rows
0
```

- [ ] **Step 3: Report result**

Final response must include:

- Files created and modified.
- RED test failure reason.
- GREEN test success result.
- Full Maven test result.
- Test data cleanup result.
