# 作者稿件接口与最小 RBAC 设计

## 目标

为 `hmtt-media` 提供作者创建、修改、提交稿件和审核员通过、驳回稿件的 HTTP 接口；同时引入最小角色权限控制，确保公开文章只能由审核员发布。

## 范围

本期只支持两个角色：

- `USER`：创建、修改和提交自己的稿件。
- `AUDITOR`：审核待审核稿件，通过或驳回。

不实现角色管理后台、多角色组合、权限菜单、租户和完整 IAM 平台。当前接口均经网关鉴权，不新增匿名写接口。

## 身份与权限模型

`user_account` 新增非空 `role` 字段，默认 `USER`；本地初始化数据提供一个 `AUDITOR` 账号。角色的唯一事实来源是 user 服务数据库。

Access Token 保持只包含用户 ID、会话 ID、签发时间和过期时间，不写入角色。网关在 Token 验签与 Redis 会话校验成功后，通过 user 服务内部角色查询接口读取当前角色；结果只用于当前请求，并作为 `X-User-Role` 可信请求头转发到下游。

这样角色变更后的下一次请求会读取新角色，不必等待旧 Access Token 过期。当前本地项目先采用实时内部查询，避免引入没有失效策略的权限缓存；后续高并发场景可由 user 服务提供可失效的 Redis 角色缓存。

网关在透传前移除客户端伪造的 `X-User-Id`、`X-Session-Id`、`X-User-Role`。media 服务只信任网关传入的身份头，并假设生产网络会限制服务端口，只允许经过网关的流量；企业生产还应使用网络策略、mTLS 或服务网格进一步保证内部调用来源。

## 接口设计

所有接口的外部前缀为 `/api/v1/media`，均不加入网关公开白名单。

| Method | Path | 角色 | 行为 |
| --- | --- | --- | --- |
| POST | `/articles` | USER/AUDITOR | 以当前用户创建草稿 |
| PUT | `/articles/{articleId}` | USER/AUDITOR | 修改当前用户的 DRAFT 或 REJECTED 稿件 |
| POST | `/articles/{articleId}/submit` | USER/AUDITOR | 提交当前用户的可编辑稿件 |
| POST | `/admin/articles/{articleId}/approve` | AUDITOR | 审核通过待审核稿件，创建 Outbox 事件 |
| POST | `/admin/articles/{articleId}/reject` | AUDITOR | 驳回待审核稿件，要求提供原因 |

请求体只包含稿件内容或驳回原因，不能携带作者 ID、审核员 ID 和角色。Controller 从可信身份头解析调用人，分别调用现有 `MediaArticleService` 与 `MediaArticleReviewService`。

## 模块修改

### hmtt-user

Flyway V2 为 `user_account` 添加 `role` 并给已有本地联调账号赋值；初始化一个审核员账号。新增内部角色查询能力，只向网关使用，不经公开网关路由暴露。该接口根据用户 ID 返回当前角色；不存在、删除或禁用账号不返回有效角色。

### hmtt-gateway

在现有验签和 Redis 会话检查后调用 user 服务读取当前角色。角色为空或服务不可用时拒绝请求，不向下游转发未确认身份。网关继续只公开登录、刷新与文章读取；新增 media 路由但不追加公开白名单。

### hmtt-media

新增 Controller、请求对象和身份头解析组件。作者接口使用 `X-User-Id` 调用既有状态机服务；审核接口先要求 `X-User-Role=AUDITOR`，再使用当前用户 ID 作为审核人。业务服务仍保留作者归属和状态版本校验，不能只依赖 Controller 做授权。

## 数据流

```text
客户端携带 Bearer Token
  -> 网关验签 + Redis 会话校验
  -> 网关向 user 服务查询当前角色
  -> 网关覆盖可信身份头并转发 media
  -> media 校验角色/作者归属
  -> 草稿、提审或审核服务
  -> 审核通过时同事务写 Outbox
  -> Outbox 投递 RabbitMQ
  -> article 消费事件并幂等创建公开文章
```

## 错误处理

- 缺少、伪造或过期身份：网关返回 401。
- user 服务无法确认角色：网关返回 503，不进行越权放行。
- 角色不足：media 返回 403。
- 非作者修改、稿件不存在或状态不允许：media 返回统一业务失败响应。
- 驳回缺少原因：media 返回参数错误。

## 测试与验收

1. user 服务 Flyway 测试验证角色字段和本地审核员数据。
2. 网关测试验证角色头覆盖、未知角色拒绝和 media 写接口未匿名放行。
3. media MVC 测试验证作者身份从请求头读取、不可操作他人稿件、普通用户不能审核、审核员可审核。
4. 本地集成验证：作者登录创建草稿，提交审核，审核员登录通过，Outbox 投递，网关公开读取文章。

## 非目标与后续

本期不实现稿件列表、删除、频道管理、审核任务分配、角色管理接口和前端页面。后续如增加角色变更功能，应在变更事务中删除对应的角色缓存；高并发时可在 user 服务内部增加带失效机制的角色缓存，不改变网关和 media 的外部契约。
