# User Password Service Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a BCrypt-based password component for `hmtt-user`.

**Architecture:** `PasswordService` is a small Spring component under `com.hmtt.user.security`. It wraps Spring Security's `BCryptPasswordEncoder` behind `encode` and `matches`, so later login code does not depend directly on password-hashing details.

**Tech Stack:** Java 17, Maven 3.9.14, Spring Boot 3.5.0, Spring Security Crypto, BCrypt, JUnit 5, AssertJ.

## Global Constraints

- Project root is `E:\workp\hmsc`.
- This phase only implements password hashing and matching.
- Use `BCryptPasswordEncoder`, not Argon2id, MD5, SHA-1, or SHA-256.
- Do not implement login, registration, JWT, Redis login state, database updates, SMS captcha, or frontend.
- Do not log raw passwords or complete password hashes.
- `spring-security-crypto` version comes from Spring Boot BOM.

---

## File Structure

- Modify `E:\workp\hmsc\hmtt-user\pom.xml`: add `spring-security-crypto`.
- Create `E:\workp\hmsc\hmtt-user\src\test\java\com\hmtt\user\security\PasswordServiceTest.java`: unit tests for BCrypt behavior.
- Create `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\security\PasswordService.java`: production password component.

---

### Task 1: Add Spring Security Crypto Dependency

**Files:**
- Modify: `E:\workp\hmsc\hmtt-user\pom.xml`

**Interfaces:**
- Consumes: Spring Boot BOM dependency management.
- Produces: `BCryptPasswordEncoder` available on `hmtt-user` compile classpath.

- [ ] **Step 1: Add dependency**

Add this dependency inside `hmtt-user/pom.xml` `<dependencies>`:

```xml
        <dependency>
            <groupId>org.springframework.security</groupId>
            <artifactId>spring-security-crypto</artifactId>
        </dependency>
```

- [ ] **Step 2: Validate Maven model**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -am validate
```

Expected: `BUILD SUCCESS`.

---

### Task 2: Write Failing PasswordService Test

**Files:**
- Create: `E:\workp\hmsc\hmtt-user\src\test\java\com\hmtt\user\security\PasswordServiceTest.java`

**Interfaces:**
- Consumes: desired `com.hmtt.user.security.PasswordService`.
- Produces: failing test proving the component is missing before implementation.

- [ ] **Step 1: Write the test first**

Create `PasswordServiceTest.java`:

```java
package com.hmtt.user.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordServiceTest {

    private final PasswordService passwordService = new PasswordService();

    @Test
    void shouldMatchPasswordWithGeneratedHash() {
        String hash = passwordService.encode("hmtt123456");

        assertThat(passwordService.matches("hmtt123456", hash)).isTrue();
    }

    @Test
    void shouldRejectWrongPassword() {
        String hash = passwordService.encode("hmtt123456");

        assertThat(passwordService.matches("wrong-password", hash)).isFalse();
    }

    @Test
    void shouldGenerateDifferentHashesForSamePassword() {
        String first = passwordService.encode("hmtt123456");
        String second = passwordService.encode("hmtt123456");

        assertThat(first).isNotEqualTo(second);
        assertThat(first).matches("^\\$2[aby]\\$.*");
        assertThat(second).matches("^\\$2[aby]\\$.*");
    }
}
```

- [ ] **Step 2: Run test and verify RED**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -Dtest=PasswordServiceTest test
```

Expected: compile failure because `PasswordService` does not exist.

---

### Task 3: Implement PasswordService

**Files:**
- Create: `E:\workp\hmsc\hmtt-user\src\main\java\com\hmtt\user\security\PasswordService.java`

**Interfaces:**
- Produces:
  - `String encode(String rawPassword)`
  - `boolean matches(String rawPassword, String encodedPassword)`

- [ ] **Step 1: Create PasswordService**

Create `PasswordService.java`:

```java
package com.hmtt.user.security;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class PasswordService {

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public String encode(String rawPassword) {
        return passwordEncoder.encode(rawPassword);
    }

    public boolean matches(String rawPassword, String encodedPassword) {
        return passwordEncoder.matches(rawPassword, encodedPassword);
    }
}
```

- [ ] **Step 2: Run test and verify GREEN**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -Dtest=PasswordServiceTest test
```

Expected: `PasswordServiceTest` passes with 3 tests, 0 failures, 0 errors.

---

### Task 4: Final Verification

**Files:**
- No additional source changes.

**Interfaces:**
- Consumes: completed password service and all existing tests.
- Produces: full impacted-module verification.

- [ ] **Step 1: Run impacted modules test suite**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -am test
```

Expected: `BUILD SUCCESS` and all existing tests pass.

- [ ] **Step 2: Report result**

Final response must include:

- Files created and modified.
- RED test failure reason.
- GREEN test result.
- Full Maven test result.
- Note that no database, Redis, JWT, or login endpoint was implemented in this phase.
