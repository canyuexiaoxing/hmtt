# 作者稿件接口与最小 RBAC Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 建立受最小 RBAC 保护的作者稿件接口与审核接口，并通过网关完成安全身份和角色透传。

**Architecture:** user 服务持有当前角色的唯一事实来源并提供内部角色查询；网关在 JWT 与 Redis 会话校验后查询角色，再覆盖可信身份头。media 服务只从可信请求头取得调用人，调用既有稿件状态机与审核服务，审核通过继续走现有 Outbox、RabbitMQ、article 消费链路。

**Tech Stack:** Java 17、Spring Boot 3.5、Spring Cloud Gateway、Spring Cloud LoadBalancer、MyBatis-Plus、MySQL 8.4、Flyway、Redis、RabbitMQ、JUnit 5、MockMvc。

**Spec:** `docs/superpowers/specs/2026-08-18-media-author-api-rbac-design.md`

## Global Constraints

- 数据库结构只能由 Flyway 迁移管理。
- JWT 只能保存用户 ID、会话 ID、签发时间和过期时间，禁止保存角色。
- 网关必须移除并重写 `X-User-Id`、`X-Session-Id`、`X-User-Role`。
- `/api/v1/media/**` 不得加入匿名白名单。
- 作者 ID、审核员 ID 和角色不得从外部请求体读取。
- `USER` 只可操作自己的稿件；只有 `AUDITOR` 可以审核。
- 审核状态变更与 Outbox 事件继续使用现有同一数据库事务。

---

### Task 1: user 服务角色来源与内部查询

**Files:**
- Create: `hmtt-user/src/main/resources/db/migration/V2__add_user_role.sql`
- Create: `hmtt-user/src/main/java/com/hmtt/user/domain/UserRole.java`
- Create: `hmtt-user/src/main/java/com/hmtt/user/domain/vo/InternalUserRoleVO.java`
- Create: `hmtt-user/src/main/java/com/hmtt/user/controller/InternalUserRoleController.java`
- Modify: `hmtt-user/src/main/java/com/hmtt/user/domain/entity/UserAccount.java`
- Test: `hmtt-user/src/test/java/com/hmtt/user/controller/InternalUserRoleControllerTest.java`

**Interfaces:**
- Produces: `GET /internal/users/{userId}/role`，返回 `InternalUserRoleVO(Long userId, String role)`；用户不存在、删除或禁用时返回 404。
- Produces: `UserRole.USER` 与 `UserRole.AUDITOR`，数据库 `user_account.role` 默认为 `USER`。

- [ ] **Step 1: 写角色查询失败测试**

在 `InternalUserRoleControllerTest` 中 Mock `UserAccountMapper`。验证有效审核员返回：

```java
mockMvc.perform(get("/internal/users/{userId}/role", 2000000000000000002L))
       .andExpect(status().isOk())
       .andExpect(jsonPath("$.data.role").value("AUDITOR"));
```

再验证删除、禁用和不存在用户返回 404。

- [ ] **Step 2: 运行失败测试**

运行：

```powershell
mvn -pl hmtt-user -Dtest=InternalUserRoleControllerTest test
```

预期：因 Controller、角色模型和 V2 迁移尚未实现而失败。

- [ ] **Step 3: 实现角色枚举、迁移和内部 Controller**

迁移必须执行以下业务结构：

```sql
ALTER TABLE user_account
    ADD COLUMN role VARCHAR(32) NOT NULL DEFAULT 'USER' COMMENT '用户角色';

UPDATE user_account SET role = 'USER' WHERE role IS NULL;
```

并插入一个密码摘要为 BCrypt 的本地 `AUDITOR` 账号。Controller 直接用 `UserAccountMapper.selectById` 查当前状态，返回 `Result.success(new InternalUserRoleVO(...))`；无效用户抛出与现有全局异常处理兼容的异常并映射 404。

- [ ] **Step 4: 运行 user 服务测试**

运行：

```powershell
mvn -pl hmtt-user -am test
```

预期：已有认证测试与新增内部角色查询测试均通过。

### Task 2: 网关角色查询和可信头透传

**Files:**
- Create: `hmtt-gateway/src/main/java/com/hmtt/gateway/security/GatewayUserRoleClient.java`
- Create: `hmtt-gateway/src/main/java/com/hmtt/gateway/security/UserRole.java`
- Modify: `hmtt-gateway/src/main/java/com/hmtt/gateway/filter/GatewayAuthenticationFilter.java`
- Modify: `hmtt-gateway/src/main/java/com/hmtt/gateway/config/GatewayAuthConfiguration.java`
- Modify: `docs/nacos/dev/hmtt-gateway.yaml`
- Test: `hmtt-gateway/src/test/java/com/hmtt/gateway/filter/GatewayAuthenticationFilterTest.java`

**Interfaces:**
- Consumes: `GET http://hmtt-user/internal/users/{userId}/role` 的 `Result<InternalUserRoleVO>` JSON。
- Produces: 对已认证请求转发 `X-User-Id`、`X-Session-Id`、`X-User-Role`；角色无法确认时返回 503。

- [ ] **Step 1: 写网关失败测试**

在现有过滤器测试中增加：

```java
verify(chain).filter(exchangeWithHeaders("X-User-Id", "42", "X-User-Role", "AUDITOR"));
```

并验证客户端自带 `X-User-Role: AUDITOR` 会被覆盖；角色查询返回空或异常时得到 503。

- [ ] **Step 2: 运行失败测试**

运行：

```powershell
mvn -pl hmtt-gateway -Dtest=GatewayAuthenticationFilterTest test
```

预期：因角色客户端尚未接入过滤器而失败。

- [ ] **Step 3: 实现角色客户端与过滤器修改**

用 `WebClient.Builder` 结合 Spring Cloud LoadBalancer 访问 `http://hmtt-user/internal/users/{userId}/role`。`GatewayUserRoleClient.findRole(Long userId)` 返回 `Mono<UserRole>`；空响应、4xx/5xx、解析失败均转为角色不可确认。

过滤器顺序为：Bearer 提取 -> JWT 验签 -> Redis 会话用户一致性 -> 角色查询 -> 删除三个身份头 -> 写入可信三个身份头 -> 路由转发。将 media 路由增加为：

```yaml
- id: hmtt-media-write
  uri: lb://hmtt-media
  predicates:
    - Path=/api/v1/media/**
```

- [ ] **Step 4: 运行网关测试**

运行：

```powershell
mvn -pl hmtt-gateway -am test
```

预期：匿名文章读取继续通过；未登录 media 写请求为 401；可信角色头测试通过。

### Task 3: media 身份解析与作者、审核 HTTP 接口

**Files:**
- Create: `hmtt-media/src/main/java/com/hmtt/media/security/CurrentPrincipal.java`
- Create: `hmtt-media/src/main/java/com/hmtt/media/security/CurrentPrincipalResolver.java`
- Create: `hmtt-media/src/main/java/com/hmtt/media/controller/MediaArticleController.java`
- Create: `hmtt-media/src/main/java/com/hmtt/media/controller/MediaArticleAdminController.java`
- Create: `hmtt-media/src/main/java/com/hmtt/media/controller/request/CreateMediaArticleRequest.java`
- Create: `hmtt-media/src/main/java/com/hmtt/media/controller/request/UpdateMediaArticleRequest.java`
- Create: `hmtt-media/src/main/java/com/hmtt/media/controller/request/RejectMediaArticleRequest.java`
- Create: `hmtt-media/src/main/java/com/hmtt/media/exception/GlobalExceptionHandler.java`
- Modify: `hmtt-media/src/main/java/com/hmtt/media/exception/MediaArticleException.java`
- Test: `hmtt-media/src/test/java/com/hmtt/media/controller/MediaArticleControllerTest.java`
- Test: `hmtt-media/src/test/java/com/hmtt/media/controller/MediaArticleAdminControllerTest.java`

**Interfaces:**
- Consumes: `X-User-Id` 和 `X-User-Role`。
- Produces: `POST /api/v1/media/articles`、`PUT /api/v1/media/articles/{articleId}`、`POST /api/v1/media/articles/{articleId}/submit`、`POST /api/v1/media/admin/articles/{articleId}/approve`、`POST /api/v1/media/admin/articles/{articleId}/reject`。

- [ ] **Step 1: 写作者接口失败测试**

Mock `MediaArticleService`，验证：

```java
mockMvc.perform(post("/api/v1/media/articles")
        .header("X-User-Id", "1001")
        .header("X-User-Role", "USER")
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"channelId\":1,\"title\":\"标题\",\"content\":\"正文\"}"))
       .andExpect(status().isOk());
verify(service).createDraft(eq(1001L), any(CreateMediaArticleCommand.class));
```

验证缺失或非法身份头返回 401；作者 ID 不从 JSON 读取；更新和提交把同一个作者 ID 传入 Service。

- [ ] **Step 2: 写审核接口失败测试**

验证 `USER` 调用审核接口返回 403，`AUDITOR` 调用通过接口时：

```java
verify(reviewService).approve(2001L, articleId);
```

验证驳回接口只把 JSON `reason` 映射为 `ReviewMediaArticleCommand`。

- [ ] **Step 3: 运行失败测试**

运行：

```powershell
mvn -pl hmtt-media -Dtest=MediaArticleControllerTest,MediaArticleAdminControllerTest test
```

预期：因 Controller 与身份解析组件不存在而失败。

- [ ] **Step 4: 实现请求映射、身份解析和异常响应**

`CurrentPrincipalResolver` 只接受 `USER` 或 `AUDITOR`，`X-User-Id` 必须是正数；缺失或非法身份抛出 401 业务异常。管理 Controller 显式检查 `AUDITOR`；作者 Controller 将请求对象转换为现有 Command 后调用既有 Service，不复制状态机逻辑。

创建草稿返回 `Result.success(article)`；修改、提交、通过、驳回返回 `Result.success(null)`。`GlobalExceptionHandler` 将身份错误映射 401、权限错误映射 403、`MediaArticleException` 映射 400。

- [ ] **Step 5: 运行 media 模块测试**

运行：

```powershell
mvn -pl hmtt-media -am test
```

预期：现有状态机、Outbox 测试与新增 MVC 测试均通过。

### Task 4: 端到端请求与运行文档

**Files:**
- Create: `http/media-publication.http`
- Create: `docs/development/article-publication-flow.md`
- Modify: `docs/question/hmtt-user.md`
- Modify: `docs/question/hmtt-gateway.md`
- Modify: `docs/question/hmtt-media.md`

**Interfaces:**
- Consumes: 已启动的 Nacos、MySQL、Redis、RabbitMQ、user、gateway、media、article 服务。
- Produces: 可复现的作者登录、审核员登录、草稿发布和公开阅读验证步骤。

- [ ] **Step 1: 写 HTTP Client 请求文件**

请求文件依次声明：作者登录、审核员登录、创建草稿、提交审核、审核通过、公开文章列表。作者和审核员 Token 使用 IntelliJ HTTP Client 的响应变量保存，所有写请求经过 `http://localhost:51800` 网关。

- [ ] **Step 2: 写开发流程文档**

记录角色边界、接口清单、状态流转、启动依赖、验证顺序与失败排查点；强调写接口不匿名、审核通过之后才异步公开。

- [ ] **Step 3: 更新模块题库**

补充真实新增的角色即时生效、网关角色查询、可信身份头和审核权限问题，不删除之前已有题目。

- [ ] **Step 4: 运行完整 Maven 测试和本地链路验证**

运行：

```powershell
mvn test
```

然后以 HTTP Client 依次执行作者与审核员流程，验证 article 网关列表出现通过稿件。若启动时需要 JWT 私钥或公钥路径，使用本机 `.local-secrets` 和现有 IntelliJ 运行配置提供的路径。

- [ ] **Step 5: 记录验证结果**

在流程文档写明验证时间、使用的本地账号以及成功响应字段，不记录 Token、密码、私钥或完整 Cookie 值。
