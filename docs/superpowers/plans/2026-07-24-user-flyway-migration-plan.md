# User Flyway Migration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add Flyway-managed schema migration for the `hmtt-user` service and create the `user_account` table in the local MySQL `hmtt_user` database.

**Architecture:** Docker MySQL initialization remains responsible only for database and account creation. `hmtt-user` owns its business schema through Flyway SQL migrations loaded from `classpath:db/migration`, with runtime configuration supplied by Nacos `hmtt-user.yaml`.

**Tech Stack:** Java 17, Maven 3.9.14, Spring Boot 3.5.0, Spring Cloud 2025.0.0, Spring Cloud Alibaba 2025.0.0.0, Flyway, MySQL 8.4, Nacos 2.3.2.

## Global Constraints

- Project root is `E:\workp\hmsc`.
- Maven local repository is `D:\mytools\mavwwww\mvnrep`.
- Java release target is `17`.
- `hmtt-user` connects to MySQL database `hmtt_user` with business account `hmtt`.
- Business table structure is managed by Flyway, not Docker init scripts, `schema.sql`, `data.sql`, or ORM auto-DDL.
- Flyway must have `validate-on-migrate: true`, `clean-disabled: true`, and `out-of-order: false`.
- Do not enable `baseline-on-migrate` for the current empty business database.
- Already executed migration files must not be edited later; future changes use new `V2`, `V3` migration files.
- First implementation scope is only Flyway dependency, Flyway config, `user_account` migration, and verification.
- Do not implement password login, JWT, Redis login state, registration, SMS captcha, RBAC, or frontend in this plan.

---

## File Structure

- Modify `E:\workp\hmsc\hmtt-user\pom.xml`: add `spring-boot-starter-jdbc`, `flyway-core`, and `flyway-mysql` dependencies without explicit versions, managed by Spring Boot BOM.
- Create `E:\workp\hmsc\hmtt-user\src\main\resources\db\migration\V1__create_user_account.sql`: create the first user business table.
- Modify `E:\workp\hmsc\docs\nacos\dev\hmtt-user.yaml`: add `spring.flyway` local development config.
- Modify `E:\workp\hmsc\docs\db\README.md`: document Flyway ownership, migration location, and verification commands.

No Java production code is required for this phase because Flyway runs through Spring Boot auto-configuration during application startup.

---

### Task 1: Add JDBC and Flyway Dependencies

**Files:**
- Modify: `E:\workp\hmsc\hmtt-user\pom.xml`

**Interfaces:**
- Consumes: Spring Boot BOM imported by parent POM through `spring-boot-dependencies`.
- Produces: `hmtt-user` runtime classpath contains Spring Boot JDBC/DataSource support, Flyway core, and MySQL database support.

- [ ] **Step 1: Add JDBC and Flyway dependencies to `hmtt-user`**

Add `spring-boot-starter-jdbc` after `spring-boot-starter-web`:

```xml
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-jdbc</artifactId>
        </dependency>
```

Add these dependencies after the existing `mysql-connector-j` dependency:

```xml
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-core</artifactId>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-mysql</artifactId>
        </dependency>
```

- [ ] **Step 2: Validate Maven model**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -am validate
```

Expected: build success for parent, `hmtt-common`, `hmtt-model`, and `hmtt-user`.

- [ ] **Step 3: Explain dependency choice in final notes**

Record that `spring-boot-starter-jdbc` creates the `DataSource` infrastructure, `flyway-core` is the migration engine, and `flyway-mysql` is the MySQL-specific database support module. Versions are not written in the child POM because Spring Boot BOM manages them.

---

### Task 2: Create User Account Migration

**Files:**
- Create: `E:\workp\hmsc\hmtt-user\src\main\resources\db\migration\V1__create_user_account.sql`

**Interfaces:**
- Consumes: MySQL database `hmtt_user`.
- Produces: table `user_account` and unique key `uk_user_account_phone`.

- [ ] **Step 1: Create migration directory**

Ensure this directory exists:

```text
E:\workp\hmsc\hmtt-user\src\main\resources\db\migration
```

- [ ] **Step 2: Write migration SQL**

Create `V1__create_user_account.sql` with exactly this content:

```sql
CREATE TABLE user_account (
    id BIGINT NOT NULL COMMENT '用户主键，由应用生成',
    phone VARCHAR(20) NOT NULL COMMENT '登录手机号',
    password_hash VARCHAR(255) NULL COMMENT '密码哈希，纯短信用户可为空',
    nickname VARCHAR(64) NOT NULL COMMENT '用户昵称',
    avatar_url VARCHAR(512) NULL COMMENT '头像地址',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1正常，0禁用',
    created_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除，1已删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_account_phone (phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户账号表';
```

- [ ] **Step 3: Validate migration resource is packaged**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -am process-resources
```

Expected: build success and the migration appears under:

```text
E:\workp\hmsc\hmtt-user\target\classes\db\migration\V1__create_user_account.sql
```

---

### Task 3: Add Flyway Configuration to Nacos Mirror File

**Files:**
- Modify: `E:\workp\hmsc\docs\nacos\dev\hmtt-user.yaml`

**Interfaces:**
- Consumes: existing `spring.datasource` configuration.
- Produces: `spring.flyway` configuration that Spring Boot reads from Nacos.

- [ ] **Step 1: Add `spring.flyway` block**

Add this block under the existing `spring.datasource` block and before `spring.data`:

```yaml
  flyway:
    enabled: true
    locations: classpath:db/migration
    validate-on-migrate: true
    clean-disabled: true
    out-of-order: false
```

The resulting `spring` section must keep `datasource`, `flyway`, `data`, and `rabbitmq` at the same indentation level.

- [ ] **Step 2: Push the same config to Nacos**

Use Nacos OpenAPI or the Nacos web console to update:

```text
Namespace: dev
Group: HMTT_GROUP
Data ID: hmtt-user.yaml
```

The Nacos content must match `E:\workp\hmsc\docs\nacos\dev\hmtt-user.yaml`.

- [ ] **Step 3: Verify local mirror file contains Flyway config**

Run from `E:\workp\hmsc`:

```powershell
rg "flyway|validate-on-migrate|clean-disabled|out-of-order" docs\nacos\dev\hmtt-user.yaml
```

Expected output contains all four Flyway setting names.

---

### Task 4: Verify Against Docker MySQL

**Files:**
- No source file changes.

**Interfaces:**
- Consumes: running Docker services `hmtt-mysql` and `hmtt-nacos`.
- Produces: real database table and Flyway history row in `hmtt_user`.

- [ ] **Step 1: Start required containers**

Run from `E:\workp\hmsc`:

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker compose up -d mysql nacos
```

Expected: both containers are running.

- [ ] **Step 2: Confirm MySQL is reachable**

Run from `E:\workp\hmsc`:

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker exec hmtt-mysql mysqladmin ping -uhmtt -phmtt123456
```

Expected: `mysqld is alive`.

- [ ] **Step 3: Confirm `user_account` does not already exist**

Run from `E:\workp\hmsc`:

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker exec hmtt-mysql mysql -uhmtt -phmtt123456 hmtt_user -e "SHOW TABLES LIKE 'user_account';"
```

Expected before first migration: no `user_account` row. If the table already exists, stop and inspect whether Flyway has already run.

- [ ] **Step 4: Start `hmtt-user` once to trigger Flyway**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -am spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Expected: application starts successfully on port `51801`, Flyway reports migration `V1__create_user_account.sql`, and the process keeps running. Stop it after verification with `Ctrl+C`.

- [ ] **Step 5: Verify table exists**

Run from `E:\workp\hmsc`:

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker exec hmtt-mysql mysql -uhmtt -phmtt123456 hmtt_user -e "SHOW CREATE TABLE user_account\G"
```

Expected output includes:

```text
CREATE TABLE `user_account`
UNIQUE KEY `uk_user_account_phone` (`phone`)
ENGINE=InnoDB
```

- [ ] **Step 6: Verify Flyway history**

Run from `E:\workp\hmsc`:

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker exec hmtt-mysql mysql -uhmtt -phmtt123456 hmtt_user -e "SELECT version, description, success FROM flyway_schema_history;"
```

Expected output contains:

```text
1    create user account    1
```

- [ ] **Step 7: Restart `hmtt-user` and confirm migration is not repeated**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -am spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Expected: application starts successfully and Flyway does not create a second `V1` history row. Stop it after verification with `Ctrl+C`.

---

### Task 5: Document Database Migration Rules

**Files:**
- Modify: `E:\workp\hmsc\docs\db\README.md`

**Interfaces:**
- Consumes: final Flyway setup and commands from Tasks 1-4.
- Produces: project documentation for future developers.

- [ ] **Step 1: Add Flyway section**

Add a section named `## Flyway 数据库迁移规范` containing:

```markdown
## Flyway 数据库迁移规范

`hmtt-user` 的业务表由 Flyway 管理，迁移脚本位置：

```text
hmtt-user/src/main/resources/db/migration
```

当前第一版迁移：

```text
V1__create_user_account.sql
```

本地 Docker 初始化脚本只负责创建数据库和用户，不负责创建业务表。

已经执行成功的迁移脚本不能修改。后续表结构变更必须新增 `V2__xxx.sql`、`V3__xxx.sql`。

开发环境 Flyway 配置维护在：

```text
docs/nacos/dev/hmtt-user.yaml
```

并同步到 Nacos：

```text
Namespace: dev
Group: HMTT_GROUP
Data ID: hmtt-user.yaml
```
```

- [ ] **Step 2: Add verification commands**

Add these commands to the same section:

```markdown
查看用户表：

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker exec hmtt-mysql mysql -uhmtt -phmtt123456 hmtt_user -e "SHOW CREATE TABLE user_account\G"
```

查看 Flyway 历史：

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker exec hmtt-mysql mysql -uhmtt -phmtt123456 hmtt_user -e "SELECT version, description, success FROM flyway_schema_history;"
```
```

- [ ] **Step 3: Run documentation search**

Run from `E:\workp\hmsc`:

```powershell
rg "Flyway|V1__create_user_account|flyway_schema_history" docs\db\README.md
```

Expected: output includes the migration file name and history table.

---

### Task 6: Final Verification

**Files:**
- No additional source file changes.

**Interfaces:**
- Consumes: all previous tasks.
- Produces: confidence that the project compiles and database migration works.

- [ ] **Step 1: Run Maven tests for impacted modules**

Run from `E:\workp\hmsc`:

```powershell
mvn -pl hmtt-user -am test
```

Expected: build success and existing `ResultTest` passes.

- [ ] **Step 2: Verify database final state**

Run from `E:\workp\hmsc`:

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker exec hmtt-mysql mysql -uhmtt -phmtt123456 hmtt_user -e "SHOW TABLES;"
```

Expected output includes:

```text
flyway_schema_history
user_account
```

- [ ] **Step 3: Record final result**

Final response must report:

- JDBC and Flyway dependencies added to `hmtt-user`.
- Migration file created.
- Nacos mirror config updated.
- Whether Nacos live config was updated.
- Whether MySQL migration was verified.
- Whether Maven tests passed.
- Any commands that could not run and why.
