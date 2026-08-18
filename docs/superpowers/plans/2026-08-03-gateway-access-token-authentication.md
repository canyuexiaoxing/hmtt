# Gateway Access Token Authentication Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让 `hmtt-gateway` 在转发受保护请求前验证 RS256 Access Token，并校验对应 Redis 登录会话，实现退出登录后的即时失效。

**Architecture:** 网关 GlobalFilter 对非白名单、非 `OPTIONS` 请求执行 Bearer Token 校验。`GatewayAccessTokenVerifier` 只读取 RSA 公钥并解析 JWT；`GatewayLoginSessionRepository` 只读取 Redis 会话中的 `userId`；过滤器比对两者后再写入可信身份请求头并转发。

**Tech Stack:** Java 17, Spring Boot 3.5, Spring Cloud Gateway WebFlux, Spring Data Redis, JJWT RS256, Nacos, JUnit 5, Mockito, AssertJ.

## Global Constraints

- RSA 私钥只能由 `hmtt-user` 使用；网关仅使用公钥验签。
- 默认拒绝未显式公开的业务路径；仅 `POST /api/v1/auth/login`、`POST /api/v1/auth/refresh` 与 CORS `OPTIONS` 预检绕过鉴权。
- Redis 会话校验不得正向缓存；Redis 不可用必须返回 HTTP 503，不得放行。
- 网关转发前必须移除并重写 `X-User-Id`、`X-Session-Id`。
- 不记录 Token、私钥、公钥内容、Redis Key 或完整认证异常。
- 保持统一响应 JSON：`code`、`message`、`data`。

---

## File Structure

| File | Responsibility |
| --- | --- |
| `hmtt-gateway/pom.xml` | 引入 Redis、JJWT 和统一响应模块。 |
| `hmtt-gateway/src/main/java/com/hmtt/gateway/config/GatewayAuthProperties.java` | 绑定认证开关、公钥路径和白名单端点。 |
| `hmtt-gateway/src/main/java/com/hmtt/gateway/security/AuthenticatedPrincipal.java` | 表示已验证 JWT 的用户 ID 与会话 ID。 |
| `hmtt-gateway/src/main/java/com/hmtt/gateway/security/GatewayAccessTokenVerifier.java` | 加载 X.509 RSA 公钥、验证 RS256 JWT、显式校验 `sub` 和 `jti`。 |
| `hmtt-gateway/src/main/java/com/hmtt/gateway/security/GatewayLoginSessionRepository.java` | 从 `hmtt:auth:session:{sessionId}` 读取 Redis `userId`。 |
| `hmtt-gateway/src/main/java/com/hmtt/gateway/filter/GatewayAuthenticationFilter.java` | 白名单判断、认证流程、错误输出和可信身份头透传。 |
| `hmtt-gateway/src/test/java/com/hmtt/gateway/security/GatewayAccessTokenVerifierTest.java` | 用临时 RSA 密钥对验证验签、过期和必要声明校验。 |
| `hmtt-gateway/src/test/java/com/hmtt/gateway/filter/GatewayAuthenticationFilterTest.java` | 验证白名单、401、503 和身份头重写行为。 |
| `docs/nacos/dev/hmtt-gateway.yaml` | 增加 Redis 连接和网关认证的非敏感配置。 |
| `.run/hmtt-gateway.run.xml` | 本机 Gateway 启动时注入公钥路径。 |
| `.gitignore` | 忽略网关本地公钥目录。 |
| `docs/development/gateway-authentication.md` | 记录本地公钥准备、启动顺序与验收步骤。 |

## Task 1: Prepare Dependencies and Runtime Configuration

**Files:**
- Modify: `hmtt-gateway/pom.xml`
- Modify: `docs/nacos/dev/hmtt-gateway.yaml`
- Modify: `.gitignore`
- Modify: `.run/hmtt-gateway.run.xml`
- Create: `hmtt-gateway/.local-secrets/hmtt-user-rs256-public.der` (local only, ignored)

**Interfaces:**
- Consumes: `hmtt-user/.local-secrets/hmtt-user-rs256-private.der`, a PKCS#8 RSA private-key file.
- Produces: `HMTT_AUTH_JWT_PUBLIC_KEY_PATH`, which points to an X.509 DER encoded RSA public-key file.

- [ ] **Step 1: Add a configuration-binding test that describes the required properties**

Create `GatewayAuthPropertiesTest` using `ApplicationContextRunner`. Bind this configuration and assert enabled, public key path, and both public endpoints:

```yaml
hmtt.gateway.auth.enabled: true
hmtt.gateway.auth.public-key-path: build/test-public.der
hmtt.gateway.auth.public-endpoints[0].method: POST
hmtt.gateway.auth.public-endpoints[0].path: /api/v1/auth/login
hmtt.gateway.auth.public-endpoints[1].method: POST
hmtt.gateway.auth.public-endpoints[1].path: /api/v1/auth/refresh
```

- [ ] **Step 2: Run the configuration test to verify it fails**

Run:

```powershell
mvn -pl hmtt-gateway -am '-Dsurefire.failIfNoSpecifiedTests=false' -Dtest=GatewayAuthPropertiesTest test
```

Expected: compilation failure because `GatewayAuthProperties` does not exist.

- [ ] **Step 3: Add the minimal dependencies and configuration binding**

Add these Gateway dependencies without explicit versions because the parent BOM manages them:

```xml
<dependency>
    <groupId>com.hmtt</groupId>
    <artifactId>hmtt-common</artifactId>
    <version>${project.version}</version>
</dependency>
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

Create `GatewayAuthProperties` with prefix `hmtt.gateway.auth`, `enabled`, `publicKeyPath`, and a mutable `List<PublicEndpoint>` whose nested class contains `method` and `path` fields. Register it with `@EnableConfigurationProperties` in a small `GatewayAuthConfiguration` class.

Add Nacos values:

```yaml
spring:
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6379}
      password: ${REDIS_PASSWORD:hmtt123456}
      database: 0
      timeout: 3s

hmtt:
  gateway:
    auth:
      enabled: true
      public-key-path: ${HMTT_AUTH_JWT_PUBLIC_KEY_PATH}
      public-endpoints:
        - method: POST
          path: /api/v1/auth/login
        - method: POST
          path: /api/v1/auth/refresh
```

Add `hmtt-gateway/.local-secrets/` to `.gitignore`. Derive the local public key from the existing local private key:

```powershell
openssl pkey -inform DER -in hmtt-user/.local-secrets/hmtt-user-rs256-private.der -pubout -outform DER -out hmtt-gateway/.local-secrets/hmtt-user-rs256-public.der
```

Add `HMTT_AUTH_JWT_PUBLIC_KEY_PATH=E:\workp\hmsc\hmtt-gateway\.local-secrets\hmtt-user-rs256-public.der` to the `hmtt-gateway` IntelliJ run configuration.

- [ ] **Step 4: Run the configuration test to verify it passes**

Run:

```powershell
mvn -pl hmtt-gateway -am '-Dsurefire.failIfNoSpecifiedTests=false' -Dtest=GatewayAuthPropertiesTest test
```

Expected: PASS.

## Task 2: Verify Access Tokens with the RSA Public Key

**Files:**
- Create: `hmtt-gateway/src/main/java/com/hmtt/gateway/security/AuthenticatedPrincipal.java`
- Create: `hmtt-gateway/src/main/java/com/hmtt/gateway/security/GatewayAccessTokenVerifier.java`
- Create: `hmtt-gateway/src/test/java/com/hmtt/gateway/security/GatewayAccessTokenVerifierTest.java`

**Interfaces:**
- Consumes: `GatewayAuthProperties#getPublicKeyPath()` and a Bearer Token string.
- Produces: `AuthenticatedPrincipal verify(String token)` where `AuthenticatedPrincipal` is `record AuthenticatedPrincipal(Long userId, UUID sessionId)`.
- Throws: a gateway-local invalid-token exception for invalid signature, expiration, missing claims, malformed `sub`, or malformed `jti`.

- [ ] **Step 1: Write failing verifier tests**

Generate a temporary 2048-bit `KeyPair` in `@BeforeEach`; write `keyPair.getPublic().getEncoded()` to a temporary X.509 DER file. Use the private key to create tokens with JJWT. Cover:

```java
assertThat(verifier.verify(validToken)).isEqualTo(new AuthenticatedPrincipal(1001L, sessionId));
assertThatThrownBy(() -> verifier.verify(expiredToken)).isInstanceOf(InvalidAccessTokenException.class);
assertThatThrownBy(() -> verifier.verify(tokenMissingJti)).isInstanceOf(InvalidAccessTokenException.class);
assertThatThrownBy(() -> verifier.verify(token + "x")).isInstanceOf(InvalidAccessTokenException.class);
```

- [ ] **Step 2: Run verifier tests to verify they fail**

Run:

```powershell
mvn -pl hmtt-gateway -am '-Dsurefire.failIfNoSpecifiedTests=false' -Dtest=GatewayAccessTokenVerifierTest test
```

Expected: compilation failure because the verifier, principal record, and invalid-token exception do not exist.

- [ ] **Step 3: Implement the verifier with explicit claim validation**

Load the key using `KeyFactory.getInstance("RSA")` and `X509EncodedKeySpec`. Verify with:

```java
Claims claims = Jwts.parser()
        .verifyWith(publicKey)
        .build()
        .parseSignedClaims(token)
        .getPayload();
```

After parsing, explicitly reject blank `sub` or `jti`, non-positive user IDs, and malformed UUIDs. Catch `JwtException` and conversion exceptions, then throw `InvalidAccessTokenException` without exposing the underlying reason. Do not catch a broad `NullPointerException`; check missing claims explicitly.

- [ ] **Step 4: Run verifier tests to verify they pass**

Run:

```powershell
mvn -pl hmtt-gateway -am '-Dsurefire.failIfNoSpecifiedTests=false' -Dtest=GatewayAccessTokenVerifierTest test
```

Expected: PASS.

## Task 3: Read and Validate Redis Login Sessions

**Files:**
- Create: `hmtt-gateway/src/main/java/com/hmtt/gateway/security/GatewayLoginSessionRepository.java`
- Create: `hmtt-gateway/src/test/java/com/hmtt/gateway/security/GatewayLoginSessionRepositoryTest.java`

**Interfaces:**
- Consumes: `StringRedisTemplate` and `UUID sessionId`.
- Produces: `Optional<Long> findUserId(UUID sessionId)`.
- Key contract: reads only Hash field `userId` from `hmtt:auth:session:{sessionId}`.

- [ ] **Step 1: Write failing repository tests**

Mock `StringRedisTemplate` and `HashOperations`. Verify the exact Redis Key and field:

```java
assertThat(repository.findUserId(sessionId)).contains(1001L);
verify(hashOperations).get("hmtt:auth:session:" + sessionId, "userId");

assertThat(repository.findUserId(sessionId)).isEmpty();
```

Also assert that a nonnumeric Redis `userId` throws `IllegalStateException`, so data corruption is never silently treated as an anonymous request.

- [ ] **Step 2: Run repository tests to verify they fail**

Run:

```powershell
mvn -pl hmtt-gateway -am '-Dsurefire.failIfNoSpecifiedTests=false' -Dtest=GatewayLoginSessionRepositoryTest test
```

Expected: compilation failure because the repository does not exist.

- [ ] **Step 3: Implement the read-only repository**

Use `stringRedisTemplate.opsForHash().get(key, "userId")`. Return `Optional.empty()` only for `null`; convert a present value with `Long.valueOf`. Wrap only invalid stored values in `IllegalStateException("Redis 登录会话数据损坏", cause)` and allow Redis connectivity exceptions to propagate for the filter to map to HTTP 503.

- [ ] **Step 4: Run repository tests to verify they pass**

Run:

```powershell
mvn -pl hmtt-gateway -am '-Dsurefire.failIfNoSpecifiedTests=false' -Dtest=GatewayLoginSessionRepositoryTest test
```

Expected: PASS.

## Task 4: Add the Gateway Authentication Filter

**Files:**
- Create: `hmtt-gateway/src/main/java/com/hmtt/gateway/filter/GatewayAuthenticationFilter.java`
- Create: `hmtt-gateway/src/test/java/com/hmtt/gateway/filter/GatewayAuthenticationFilterTest.java`
- Modify: `hmtt-gateway/src/test/java/com/hmtt/gateway/GatewayRouteBindingTest.java`

**Interfaces:**
- Consumes: `GatewayAuthProperties`, `GatewayAccessTokenVerifier#verify(String)`, `GatewayLoginSessionRepository#findUserId(UUID)`, and `GatewayFilterChain`.
- Produces: a reactive `GlobalFilter` which writes `X-User-Id` and `X-Session-Id` only after all checks pass.
- Error contract: `401` + `Result.failure(401, "Access Token 无效或已过期")`; `503` + `Result.failure(503, "认证服务暂不可用")`.

- [ ] **Step 1: Write failing filter tests**

Create a filter with mocked verifier and repository, a `MockServerWebExchange`, and a `GatewayFilterChain` that captures the forwarded request. Cover:

```java
// POST /api/v1/auth/login without Authorization reaches the chain.
// OPTIONS /api/v1/auth/login without Authorization reaches the chain.
// POST /api/v1/auth/logout without Authorization returns 401 and does not reach the chain.
// Valid principal + matching Redis userId reaches the chain with rewritten headers.
// Existing client X-User-Id and X-Session-Id are replaced, not preserved.
// Missing Redis session and userId mismatch return 401.
// RedisConnectionFailureException returns 503.
```

Assert status, JSON `code`, and chain invocation count in each rejected case.

- [ ] **Step 2: Run filter tests to verify they fail**

Run:

```powershell
mvn -pl hmtt-gateway -am '-Dsurefire.failIfNoSpecifiedTests=false' -Dtest=GatewayAuthenticationFilterTest test
```

Expected: compilation failure because the filter does not exist.

- [ ] **Step 3: Implement minimal fail-closed filtering**

Implement `GlobalFilter` and `Ordered`. Processing rules:

```java
if (!properties.isEnabled() || request.getMethod() == HttpMethod.OPTIONS || isPublicEndpoint(request)) {
    return chain.filter(exchange);
}
```

For protected endpoints, require exactly a nonblank `Bearer ` credential. Verify it, query Redis, compare user IDs, then mutate the request:

```java
headers.remove("X-User-Id");
headers.remove("X-Session-Id");
headers.set("X-User-Id", principal.userId().toString());
headers.set("X-Session-Id", principal.sessionId().toString());
```

Use `ObjectMapper` plus `Result.failure(...)` to write UTF-8 JSON without blocking. Map invalid credentials and missing sessions to 401. Map Redis access failures and corrupted Redis records to 503. Give the filter an explicit high precedence order so authentication occurs before downstream routing.

Update `GatewayRouteBindingTest` properties with `hmtt.gateway.auth.enabled=false`, keeping the existing route binding test focused on routes rather than key files and Redis.

- [ ] **Step 4: Run filter and route tests to verify they pass**

Run:

```powershell
mvn -pl hmtt-gateway -am '-Dsurefire.failIfNoSpecifiedTests=false' -Dtest=GatewayAuthenticationFilterTest,GatewayRouteBindingTest test
```

Expected: PASS.

## Task 5: Publish Configuration and Perform End-to-End Verification

**Files:**
- Modify: `docs/nacos/dev/hmtt-gateway.yaml`
- Modify: `http/auth.http`
- Create: `docs/development/gateway-authentication.md`

**Interfaces:**
- Consumes: running Nacos, Redis, `hmtt-user`, and `hmtt-gateway`.
- Produces: a reproducible local verification of login, authenticated logout, and immediate rejection of the old Access Token.

- [ ] **Step 1: Add HTTP Client acceptance requests**

Extend `http/auth.http` with a protected logout request that uses the captured `accessToken`:

```http
POST {{baseUrl}}/api/v1/auth/logout
Authorization: Bearer {{accessToken}}
```

Then add a request using that old Authorization value after logout, asserting HTTP 401. Keep the existing login and refresh requests intact.

- [ ] **Step 2: Run the gateway module test suite**

Run:

```powershell
mvn -pl hmtt-gateway -am test
```

Expected: PASS.

- [ ] **Step 3: Publish the updated Nacos configuration and restart local services**

Use the Nacos API or console to update `dev / HMTT_GROUP / hmtt-gateway.yaml` from `docs/nacos/dev/hmtt-gateway.yaml`. Start `hmtt-user` with its existing private-key environment variable and start `hmtt-gateway` with `HMTT_AUTH_JWT_PUBLIC_KEY_PATH`.

- [ ] **Step 4: Execute real HTTP acceptance flow**

Run these checks through `http://localhost:51800`:

```text
1. Login succeeds and returns an Access Token.
2. Logout without Authorization returns 401.
3. Logout with the returned Access Token succeeds.
4. Reuse the same Access Token against logout returns 401 because its Redis session was deleted.
5. Refresh after logout returns 401 because the Refresh Token session was deleted.
6. CORS OPTIONS /api/v1/auth/login still returns a successful preflight response.
```

- [ ] **Step 5: Document local operation and run the full Maven suite**

Document public-key derivation, required environment variables, Nacos Data ID, and acceptance commands in `docs/development/gateway-authentication.md`.

Run:

```powershell
$env:HMTT_AUTH_JWT_PRIVATE_KEY_PATH='E:\workp\hmsc\hmtt-user\.local-secrets\hmtt-user-rs256-private.der'
$env:HMTT_AUTH_JWT_PUBLIC_KEY_PATH='E:\workp\hmsc\hmtt-gateway\.local-secrets\hmtt-user-rs256-public.der'
mvn test
```

Expected: Reactor build succeeds with all module tests passing.
