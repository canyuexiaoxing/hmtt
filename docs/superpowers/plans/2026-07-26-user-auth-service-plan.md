# User AuthService Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add password-login business orchestration to `hmtt-user` without adding Controller, JWT, or Redis.

**Architecture:** `AuthServiceImpl` uses `UserAccountMapper` to load a user by phone and `PasswordService` to verify BCrypt hashes. It returns a minimal `LoginUserVO` on success and throws `AuthException` with controlled messages on authentication failures.

**Tech Stack:** Java 17, Spring Boot 3.5.0, MyBatis-Plus 3.5.12, BCrypt, JUnit 5, MySQL 8.4.

## Global Constraints

- Do not implement Controller, JWT, Redis login state, registration, SMS captcha, or frontend.
- Use `PasswordService.matches` for password verification.
- Do not expose `passwordHash` in returned objects.
- Test data must be removed from MySQL after tests.
- Authentication failures for missing users, wrong password, empty hash, and deleted users must return `账号或密码错误`.
- Disabled users must return `账号已禁用`.

---

## File Structure

- Create `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\domain\dto\PasswordLoginCommand.java`.
- Create `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\domain\vo\LoginUserVO.java`.
- Create `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\exception\AuthException.java`.
- Create `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\service\AuthService.java`.
- Create `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\service\impl\AuthServiceImpl.java`.
- Create `E:\workp\hmsc\hmtt-user\src\test\java\com\hmtt\user\service\AuthServiceTest.java`.

---

### Task 1: Write Failing AuthService Test

**Files:**
- Create: `E:\workp\hmsc\hmtt-user\src\test\java\com\hmtt\user\service\AuthServiceTest.java`

**Interfaces:**
- Consumes desired classes: `AuthService`, `PasswordLoginCommand`, `LoginUserVO`, `AuthException`.
- Produces a RED test before production classes exist.

- [ ] **Step 1: Create AuthServiceTest**

Write tests for success and five failure paths.

- [ ] **Step 2: Run RED**

Run:

```powershell
mvn -pl hmtt-user -Dtest=AuthServiceTest test
```

Expected: compilation failure because AuthService-related classes do not exist.

---

### Task 2: Implement AuthService Types

**Files:**
- Create DTO, VO, exception, service interface, and service implementation listed above.

**Interfaces:**
- Produces `LoginUserVO passwordLogin(PasswordLoginCommand command)`.

- [ ] **Step 1: Create DTO/VO/exception/interface**
- [ ] **Step 2: Create AuthServiceImpl**
- [ ] **Step 3: Run GREEN**

Run:

```powershell
mvn -pl hmtt-user -Dtest=AuthServiceTest test
```

Expected: AuthServiceTest passes.

---

### Task 3: Final Verification

**Files:**
- No additional source changes.

- [ ] **Step 1: Run full impacted tests**

```powershell
mvn -pl hmtt-user -am test
```

Expected: BUILD SUCCESS.

- [ ] **Step 2: Verify cleanup**

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker exec hmtt-mysql mysql -uhmtt -phmtt123456 hmtt_user -e "SELECT COUNT(*) AS test_rows FROM user_account WHERE phone LIKE '13900001%';"
```

Expected: `test_rows` is `0`.
