# 用户 JWT 与 Redis 会话 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为 `hmtt-user` 的手机号密码登录加入 RS256 Access Token、可轮换的 Refresh Token 和 Redis 多端会话。

**Architecture:** `AuthService` 保持为认证业务入口，调用独立的 `JwtTokenService` 签发和解析短期 JWT，调用 `RefreshTokenService` 生成、解析和哈希长期随机凭证，调用 `LoginSessionRepository` 将每个设备会话保存在 Redis。`AuthController` 只负责 JSON、Cookie 和 HTTP 状态；Refresh Token 的明文只存在浏览器 HttpOnly Cookie，Redis 只保存哈希。

**Tech Stack:** Java 17、Spring Boot 3.5.0、Spring MVC、Spring Data Redis、JJWT 0.12.6、MyBatis-Plus、JUnit 5、Mockito、Docker Redis 7.2。

## Global Constraints

- Access Token 固定使用 RS256，期限 30 分钟；Refresh Token 固定 7 天且刷新不延长会话绝对过期时间。
- 同一账号允许多端会话；每次密码登录创建新的 UUID 会话。
- Refresh Token 格式为 `{sessionId}.{base64url(randomBytes)}`，随机部分至少 32 字节。
- Redis Key 固定为 `hmtt:auth:session:{sessionId}`，只保存完整 Refresh Token 的 SHA-256 哈希。
- 私钥不得提交到 Git、不得写入普通 Nacos 配置、不得记录到日志。
- 任何日志不得输出密码、Access Token、Refresh Token、私钥或完整 Cookie。
- API 固定为 `POST /api/v1/auth/login`、`POST /api/v1/auth/refresh`、`POST /api/v1/auth/logout`。
- 当前目录不是 Git 仓库；本计划不执行提交，待仓库初始化后再补充提交记录。

---

## 文件结构

| 文件 | 责任 |
|---|---|
| `hmtt-user/pom.xml` | 声明 Redis 和 JJWT 运行依赖 |
| `docs/nacos/dev/hmtt-user.yaml` | 非敏感 Token 时长、Cookie 和 Redis 配置样例 |
| `hmtt-user/src/main/java/com/hmtt/user/config/AuthTokenProperties.java` | 绑定认证非敏感配置和私钥文件路径 |
| `hmtt-user/src/main/java/com/hmtt/user/security/JwtTokenService.java` | 用 RS256 签发、解析 Access Token |
| `hmtt-user/src/main/java/com/hmtt/user/security/RefreshTokenService.java` | 生成、解析和 SHA-256 哈希 Refresh Token |
| `hmtt-user/src/main/java/com/hmtt/user/security/LoginSession.java` | Redis 会话值对象 |
| `hmtt-user/src/main/java/com/hmtt/user/security/LoginSessionRepository.java` | Redis 会话创建、读取、原子轮换、删除 |
| `hmtt-user/src/main/java/com/hmtt/user/domain/vo/LoginResultVO.java` | 密码登录成功响应 |
| `hmtt-user/src/main/java/com/hmtt/user/domain/vo/AccessTokenVO.java` | 刷新 Token 成功响应 |
| `hmtt-user/src/main/java/com/hmtt/user/service/AuthService.java` | 登录、刷新、退出应用服务接口 |
| `hmtt-user/src/main/java/com/hmtt/user/service/impl/AuthServiceImpl.java` | 认证业务编排 |
| `hmtt-user/src/main/java/com/hmtt/user/controller/AuthController.java` | 写入/清除 Cookie，暴露三条 API |
| `hmtt-user/src/test/java/com/hmtt/user/security/*Test.java` | JWT、Refresh Token、Redis 会话单元/集成测试 |
| `hmtt-user/src/test/java/com/hmtt/user/service/AuthServiceTest.java` | 登录、轮换、退出业务测试 |
| `hmtt-user/src/test/java/com/hmtt/user/controller/AuthControllerTest.java` | JSON、Cookie 与 HTTP 状态测试 |
| `docs/development/user-login-flow.md` | 更新端到端登录、刷新、退出流程 |
| `.gitignore` | 忽略开发用 RSA 私钥目录 |
| `docs/development/local-jwt-key.md` | 本地生成和注入 RSA 私钥的步骤 |

## Task 1: 依赖、配置和本地密钥约定

**Files:**
- Modify: `hmtt-user/pom.xml`
- Modify: `docs/nacos/dev/hmtt-user.yaml`
- Modify: `.gitignore`
- Create: `docs/development/local-jwt-key.md`
- Create: `hmtt-user/src/main/java/com/hmtt/user/config/AuthTokenProperties.java`

**Interfaces:**
- Produces: `AuthTokenProperties`，提供 `privateKeyPath`、`accessTokenTtl`、`refreshTokenTtl`、`refreshCookieName`、`refreshCookieSecure` 和 `refreshCookieSameSite`。
- Consumes: 环境变量 `HMTT_AUTH_JWT_PRIVATE_KEY_PATH` 指向本机 PKCS#8 RSA 私钥文件。

- [x] **Step 1: 写出依赖与配置验证测试**

新增 `AuthTokenPropertiesTest`，通过 `ApplicationContextRunner` 提供：

```java
"hmtt.auth.jwt.private-key-path=build/test-private.der",
"hmtt.auth.jwt.access-token-ttl=PT30M",
"hmtt.auth.refresh-token-ttl=P7D",
"hmtt.auth.cookie.name=hmtt_refresh_token",
"hmtt.auth.cookie.secure=false",
"hmtt.auth.cookie.same-site=Lax"
```

断言属性值被正确绑定；缺少私钥路径时应用配置校验失败。

- [x] **Step 2: 运行测试确认失败**

Run: `mvn -pl hmtt-user -am '-Dtest=AuthTokenPropertiesTest' '-Dsurefire.failIfNoSpecifiedTests=false' test`

Expected: FAIL，因为配置类和 Redis/JJWT 依赖尚不存在。

- [x] **Step 3: 声明最小依赖和属性类**

在 `hmtt-user/pom.xml` 添加：

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-api</artifactId>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-impl</artifactId>
    <scope>runtime</scope>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-jackson</artifactId>
    <scope>runtime</scope>
</dependency>
```

添加 `@ConfigurationProperties(prefix = "hmtt.auth")` 的属性类；对私钥路径使用 `@NotBlank`，对 Access/Refresh 时长使用 `Duration`，并在启动时启用 `@Validated`。

在 Nacos 样例增加：

```yaml
hmtt:
  auth:
    jwt:
      private-key-path: ${HMTT_AUTH_JWT_PRIVATE_KEY_PATH}
      access-token-ttl: PT30M
    refresh-token-ttl: P7D
    cookie:
      name: hmtt_refresh_token
      secure: ${HMTT_AUTH_COOKIE_SECURE:false}
      same-site: Lax
```

在 `.gitignore` 增加 `hmtt-user/.local-secrets/`。文档给出无需额外软件的 PowerShell 生成命令，使用 Windows 的 `.NET` `RSA.ExportPkcs8PrivateKey()` 生成 3072 位 `hmtt-user-rs256-private.der`，保存到该目录，并在 IntelliJ `hmtt-user` 运行配置中设置 `HMTT_AUTH_JWT_PRIVATE_KEY_PATH`。

- [x] **Step 4: 运行测试确认通过**

Run: `mvn -pl hmtt-user -am '-Dtest=AuthTokenPropertiesTest' '-Dsurefire.failIfNoSpecifiedTests=false' test`

Expected: PASS。

## Task 2: 实现 Access Token、Refresh Token 与 Redis 会话组件

**Files:**
- Create: `hmtt-user/src/main/java/com/hmtt/user/security/JwtTokenService.java`
- Create: `hmtt-user/src/main/java/com/hmtt/user/security/AccessTokenClaims.java`
- Create: `hmtt-user/src/main/java/com/hmtt/user/security/RefreshTokenService.java`
- Create: `hmtt-user/src/main/java/com/hmtt/user/security/RefreshTokenParts.java`
- Create: `hmtt-user/src/main/java/com/hmtt/user/security/LoginSession.java`
- Create: `hmtt-user/src/main/java/com/hmtt/user/security/LoginSessionRepository.java`
- Create: `hmtt-user/src/test/java/com/hmtt/user/security/JwtTokenServiceTest.java`
- Create: `hmtt-user/src/test/java/com/hmtt/user/security/RefreshTokenServiceTest.java`
- Create: `hmtt-user/src/test/java/com/hmtt/user/security/LoginSessionRepositoryTest.java`

**Interfaces:**
- Produces: `String JwtTokenService.issue(Long userId, UUID sessionId)`。
- Produces: `AccessTokenClaims JwtTokenService.parse(String token)`，解析失败统一抛出认证异常。
- Produces: `String RefreshTokenService.create(UUID sessionId)`、`RefreshTokenParts parse(String token)`、`String hash(String token)`。
- Produces: `void LoginSessionRepository.create(LoginSession session)`、`Optional<LoginSession> find(UUID sessionId)`、`boolean rotate(UUID sessionId, String oldHash, String newHash, Duration ttl)`、`void delete(UUID sessionId)`。

- [ ] **Step 1: 写失败测试**

JWT 测试使用测试生成的 RSA `KeyPair`，验证：

```java
String token = jwtTokenService.issue(1001L, sessionId);
AccessTokenClaims claims = jwtTokenService.parse(token);
assertThat(claims.userId()).isEqualTo(1001L);
assertThat(claims.sessionId()).isEqualTo(sessionId);
```

并验证篡改签名和过期 Token 被拒绝。

Refresh Token 测试验证格式、同一会话多次生成的随机部分不同、错误格式被拒绝、相同 Token 的哈希稳定且原 Token 不出现在哈希中。

Redis 测试使用运行中的本地 Docker Redis，验证创建会话、按 ID 查询、Hash 不匹配时轮换失败、匹配时轮换成功、旧 Hash 再次轮换失败和删除后查询为空；每个测试使用随机 UUID 并在 `@AfterEach` 删除 Key。

- [ ] **Step 2: 运行测试确认失败**

Run: `mvn -pl hmtt-user -am '-Dtest=JwtTokenServiceTest,RefreshTokenServiceTest,LoginSessionRepositoryTest' '-Dsurefire.failIfNoSpecifiedTests=false' test`

Expected: FAIL，因为安全和 Redis 组件尚不存在。

- [ ] **Step 3: 实现 Token 和会话组件**

`JwtTokenService` 从 PKCS#8 DER 私钥文件加载 `RSAPrivateKey`，用 `Jwts.SIG.RS256` 签发 `sub`、`jti`、`iat` 和 `exp`。解析时验证 RS256 签名与过期时间，并转换为 `AccessTokenClaims`。

`RefreshTokenService` 用 `SecureRandom` 生成 32 字节随机数，使用 URL-safe Base64 无填充编码，格式为：

```text
{uuid}.{randomPart}
```

使用 `MessageDigest.getInstance("SHA-256")` 对完整 Token 计算十六进制哈希；比较时使用 `MessageDigest.isEqual`。

`LoginSessionRepository` 用 `StringRedisTemplate` 写 Redis Hash 字段 `userId`、`refreshTokenHash`、`createdAt`、`expiresAt` 并设置 TTL。轮换通过 `DefaultRedisScript<Long>` 执行 Lua：仅当 Hash 中 `refreshTokenHash` 等于旧 Hash 时才 `HSET` 新 Hash 并 `EXPIRE`，返回 `1`；否则返回 `0`。

- [ ] **Step 4: 运行测试确认通过**

Run: `mvn -pl hmtt-user -am '-Dtest=JwtTokenServiceTest,RefreshTokenServiceTest,LoginSessionRepositoryTest' '-Dsurefire.failIfNoSpecifiedTests=false' test`

Expected: PASS。

## Task 3: 扩展认证应用服务

**Files:**
- Create: `hmtt-user/src/main/java/com/hmtt/user/domain/vo/LoginResultVO.java`
- Create: `hmtt-user/src/main/java/com/hmtt/user/domain/vo/AccessTokenVO.java`
- Modify: `hmtt-user/src/main/java/com/hmtt/user/service/AuthService.java`
- Modify: `hmtt-user/src/main/java/com/hmtt/user/service/impl/AuthServiceImpl.java`
- Modify: `hmtt-user/src/test/java/com/hmtt/user/service/AuthServiceTest.java`

**Interfaces:**
- Replaces: `LoginUserVO passwordLogin(PasswordLoginCommand command)`。
- Produces: `LoginResultVO passwordLogin(PasswordLoginCommand command)`，包含 `accessToken`、`expiresIn`、`refreshToken`（仅供 Controller 写 Cookie）和 `LoginUserVO user`。
- Produces: `AccessTokenVO refresh(String refreshToken)`。
- Produces: `void logout(String accessToken)`。

- [ ] **Step 1: 写失败测试**

为正确密码登录新增断言：返回 Access Token、`expiresIn == 1800`、用户公开字段正确，并验证 Redis 会话创建。

刷新成功测试：登录取得 Refresh Token，刷新后得到不同 Access Token 和不同 Refresh Token；再次使用旧 Refresh Token 抛出 `AuthException("登录已失效，请重新登录")`。

退出测试：登录后调用 `logout(accessToken)`，断言 Redis 会话已删除，随后刷新失败。

账号禁用测试：创建会话后将账号状态改为 `0`，刷新必须抛出 `AuthException("账号已禁用")`。

- [ ] **Step 2: 运行测试确认失败**

Run: `mvn -pl hmtt-user -am '-Dtest=AuthServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false' test`

Expected: FAIL，因为服务接口和 Token 会话流程尚未实现。

- [ ] **Step 3: 实现认证编排**

密码校验成功后创建 UUID 会话，生成 Refresh Token 和其 SHA-256 Hash，将 `userId`、Hash、创建时间、绝对过期时间写 Redis；签发 Access Token；返回 `LoginResultVO`。

刷新时解析 Refresh Token 中的会话 ID，查询 Redis 并以常量时间校验 Hash；读取用户账号，拒绝不存在、已删除或禁用账号；生成新 Refresh Token，通过仓储原子轮换 Hash，成功后签发新 Access Token，返回 `AccessTokenVO`。原子轮换返回失败时返回“登录已失效，请重新登录”。

退出时解析 Access Token，删除其 `jti` 对应的 Redis 会话。Token 缺失、解析失败、过期、会话不存在均统一转换为 `AuthException("登录已失效，请重新登录")`。

- [ ] **Step 4: 运行测试确认通过**

Run: `mvn -pl hmtt-user -am '-Dtest=AuthServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false' test`

Expected: PASS。

## Task 4: 实现 HTTP 接口和 Cookie 行为

**Files:**
- Modify: `hmtt-user/src/main/java/com/hmtt/user/controller/AuthController.java`
- Modify: `hmtt-user/src/test/java/com/hmtt/user/controller/AuthControllerTest.java`

**Interfaces:**
- `POST /api/v1/auth/login` 返回 `Result<LoginResultVO>`，但 JSON 中不暴露 `refreshToken`。
- `POST /api/v1/auth/refresh` 读取 `hmtt_refresh_token` Cookie，返回 `Result<AccessTokenVO>`。
- `POST /api/v1/auth/logout` 读取 `Authorization: Bearer <accessToken>`，删除 Cookie，返回 `Result<Void>`。

- [ ] **Step 1: 写失败测试**

登录接口 Mock `AuthService.passwordLogin` 返回包含 Refresh Token 的结果，断言：

```java
.andExpect(header().string("Set-Cookie", containsString("hmtt_refresh_token=")))
.andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
.andExpect(jsonPath("$.data.refreshToken").doesNotExist())
.andExpect(jsonPath("$.data.accessToken").value("access-token"));
```

刷新接口构造 `Cookie("hmtt_refresh_token", "...")`，断言返回新 Access Token 和覆盖 Cookie。缺少 Cookie 时断言 HTTP 401 且响应 Cookie 的 `Max-Age=0`。退出接口携带 Bearer Token，断言调用 `authService.logout` 并清除 Cookie。

- [ ] **Step 2: 运行测试确认失败**

Run: `mvn -pl hmtt-user -am '-Dtest=AuthControllerTest' '-Dsurefire.failIfNoSpecifiedTests=false' test`

Expected: FAIL，因为刷新、退出路由和 Cookie 写入尚未实现。

- [ ] **Step 3: 实现 Controller**

使用 Spring `ResponseCookie` 构造 Cookie：`httpOnly(true)`、`secure(properties.getCookie().isSecure())`、`sameSite(properties.getCookie().getSameSite())`、`path("/api/v1/auth")`、`maxAge(refreshTtl)`。登录和刷新调用同一私有方法写 Cookie；退出和刷新失败调用同一私有方法写 `maxAge(Duration.ZERO)` 的清除 Cookie。

`LoginResultVO` 对 `refreshToken` 添加 `@JsonIgnore`，确保它只供 Controller 使用。Bearer Token 仅接受以 `Bearer ` 开头的值，其他值返回 401。

- [ ] **Step 4: 运行测试确认通过**

Run: `mvn -pl hmtt-user -am '-Dtest=AuthControllerTest' '-Dsurefire.failIfNoSpecifiedTests=false' test`

Expected: PASS。

## Task 5: 全量验证、真实联调和文档更新

**Files:**
- Modify: `docs/development/user-login-flow.md`
- Modify: `docs/development/local-jwt-key.md`

**Interfaces:**
- Consumes: 本地 Docker Redis、MySQL、Nacos 和 `HMTT_AUTH_JWT_PRIVATE_KEY_PATH`。
- Produces: 可复现的本地登录、刷新、退出验证步骤。

- [ ] **Step 1: 更新开发文档**

在 `user-login-flow.md` 增加：密码登录写 Cookie、Access Token 的 Authorization 头、刷新 Token 自动轮换、退出删除当前 Redis 会话、不得将 Token 写入日志或 localStorage。

在 `local-jwt-key.md` 明确私钥路径环境变量、IntelliJ 运行配置位置、Docker/CI 使用 Secret 文件挂载的方式，以及“测试私钥可专用生成、生产私钥绝不提交”的区别。

- [ ] **Step 2: 全量 Maven 验证**

Run: `mvn -pl hmtt-user -am clean test`

Expected: BUILD SUCCESS，现有 14 个测试和新增测试全部通过。

- [ ] **Step 3: 真实 HTTP 联调**

启动 `hmtt-user`，登录本地联调用户 `13900002001 / hmtt123456`。保存响应 Cookie，验证：

```text
POST /api/v1/auth/login   -> 200，JSON 有 accessToken，响应有 HttpOnly Cookie
POST /api/v1/auth/refresh -> 200，Access Token 和 Cookie 均轮换
POST /api/v1/auth/logout  -> 200，Cookie 清除
POST /api/v1/auth/refresh -> 401
```

使用 `docker exec hmtt-redis redis-cli` 确认登录后存在 `hmtt:auth:session:*`，退出后对应 Key 不存在。

- [ ] **Step 4: 人工复核敏感信息**

Run: `rg -n "BEGIN (RSA )?PRIVATE KEY|hmtt_refresh_token=.*[A-Za-z0-9_-]{20,}|Authorization: Bearer" hmtt-user docs --glob '!target/**'`

Expected: 项目源码、Nacos 样例和文档中不出现真实私钥、真实完整 Refresh Token 或真实完整 Access Token。
