# 黑马头条 API 接口文档

## 私有图片与富文本

私有 Bucket `hmsccanyuexiaoxing` 位于 `cn-beijing`，保持“私有”和“阻止公共访问”。media 和 article 服务的运行环境分别设置 `OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET`；不要把凭据写入 Nacos、Git 或 HTTP 请求文件。RAM 身份只需该 Bucket 对象的 PutObject/GetObject 权限。测试 profile 使用本地桩，不访问 OSS。

| 接口 | 身份 | 输入 | 输出 |
| --- | --- | --- | --- |
| `POST /api/v1/media/images` | 作者 Bearer Token | `multipart/form-data`，字段 `file`；有效 JPEG/PNG/WebP，单图不超过 5 MiB | `Result<Long>`，`data` 为图片 ID；空文件、格式/MIME 错误 400，multipart 超限 413，存储不可用 503 |
| `GET /api/v1/media/images/{imageId}` | 图片所属作者 Bearer Token | 路径图片 ID | 原图字节流，`Content-Type` 为图片 MIME，`Cache-Control: no-store`；无权 403，存储不可用 503 |
| `GET /api/v1/articles/images/{imageId}` | 匿名 | 已发布文章关联的图片 ID | 原图字节流，`Content-Disposition: inline`；未发布或未关联 404、OSS 不可用 503 |

创建/修改稿件可增加 `"contentFormat":"RICH_HTML"`。省略时为 `PLAIN_TEXT`。富文本只允许安全标签和 `<img data-hmtt-image-id="图片ID">`；不要传 OSS URL 或 `src`。服务端校验图片归属与上传状态，审核通过后公开文章详情才会渲染出稳定站内 `src`。列表摘要只包含可见文字。图片不能公开时，公开图片接口始终返回 404。编辑器应使用作者预览接口显示尚未发布的图片，并携带 Bearer Token。

上传会实际解析并解码图片，像素总数不得超过 1600 万；仅有正确文件头的截断文件也会被拒绝。富文本规范化后的正文同样受 50000 字符限制，图片 ID 规范化为正整数十进制字符串。超限上传的 413 采用统一 `Result` 错误结构；图片传输已开始后发生连接中断时不能再追加 JSON，只终止传输并释放流。

本地顺序：作者登录、上传图片、创建富文本草稿、提交审核、审核员通过、从公开列表取文章 ID、匿名读取详情与其中的图片地址。旧文章按纯文本处理。AccessKey 泄露时应在阿里云控制台轮换，而不是只从本地文件删除。

## 1. 使用约定

### 1.1 基础地址

本地开发环境统一通过网关访问：

```text
http://localhost:51800
```

不要直接从浏览器、Apifox 或前端访问 user、media、article 服务自身端口。网关负责路由、JWT 验证、Redis 会话验证和当前用户角色查询。

### 1.2 统一响应结构

所有业务接口使用以下 JSON 结构：

```json
{
  "code": 0,
  "message": "success",
  "data": {}
}
```

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `code` | number | `0` 表示成功；非 `0` 表示业务或认证错误。 |
| `message` | string | 可展示给调用方的结果说明。 |
| `data` | object/null | 成功时的业务数据；无返回体或失败时可以为 `null`。 |

### 1.3 身份认证

除登录、刷新和公开文章读取外，其余接口均要求请求头：

```http
Authorization: Bearer <Access Token>
```

`Bearer` 后直接接 Access Token 原文，不加 JSON 字段名或双引号。Access Token 有效期为 30 分钟。

客户端不得传递 `authorId`、`auditorId`、`role`、`X-User-Id`、`X-User-Role` 等身份字段。网关在验证通过后，才向下游服务写入可信内部身份头。

### 1.4 Refresh Cookie

登录与刷新成功后，响应头会设置 `hmtt_refresh_token`：

```http
Set-Cookie: hmtt_refresh_token=<opaque token>; HttpOnly; Path=/api/v1/auth
```

Refresh Token 不出现在 JSON 响应中。浏览器调用刷新接口时会自动携带该 Cookie；Apifox 或其他客户端需要保存并发送 Cookie。

## 2. 认证服务

### 2.1 手机号密码登录

```http
POST /api/v1/auth/login
Content-Type: application/json
```

请求体：

```json
{
  "phone": "13900002001",
  "password": "你的密码"
}
```

| 字段 | 类型 | 必填 | 规则 |
| --- | --- | --- | --- |
| `phone` | string | 是 | 中国大陆手机号格式：`^1[3-9]\\d{9}$`。 |
| `password` | string | 是 | 长度为 8 到 64 个字符。 |

成功响应：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "accessToken": "<JWT>",
    "expiresIn": 1800,
    "user": {
      "id": 2000000000000000001,
      "phone": "13900002001",
      "nickname": "本地联调用户",
      "avatarUrl": null
    }
  }
}
```

失败情况：参数不合法返回 HTTP `400`；手机号不存在、密码不匹配、账号被删除等认证失败统一返回 HTTP `401`，避免泄露账号是否存在。

### 2.2 发送登录短信验证码

```http
POST /api/v1/auth/login-codes
Content-Type: application/json
```

请求体：

```json
{
  "phone": "13900003001"
}
```

当前本地开发环境使用日志模拟短信发送，验证码只会输出到 `hmtt-user` 服务日志。验证码有效期为 5 分钟，同一手机号 60 秒内只能发送一次。接口即使手机号尚未注册也返回成功，避免通过发送结果枚举账号。

### 2.3 手机号短信验证码登录

```http
POST /api/v1/auth/login/sms
Content-Type: application/json
```

请求体：

```json
{
  "phone": "13900003001",
  "code": "123456"
}
```

登录成功时响应结构与手机号密码登录一致，并通过 `Set-Cookie` 写入 Refresh Token。验证码无效或过期返回 HTTP `400`；验证码正确但手机号不存在或账号已删除时返回 HTTP `401` 和“账号或验证码错误”；账号禁用返回 HTTP `401` 和“账号已禁用”。登录验证码与注册验证码使用独立 Redis 键，不能混用。

### 2.4 发送注册短信验证码

```http
POST /api/v1/auth/registration-codes
Content-Type: application/json
```

请求体：

```json
{
  "phone": "13900003001"
}
```

当前本地开发环境使用日志模拟短信发送，验证码只会输出到 `hmtt-user` 服务日志，不会出现在 HTTP 响应中。验证码有效期为 5 分钟，同一手机号 60 秒内只能发送一次。

发送过于频繁时返回 HTTP `429`；手机号格式不合法时返回 HTTP `400`。

### 2.5 手机号验证码注册

```http
POST /api/v1/auth/register
Content-Type: application/json
```

请求体：

```json
{
  "phone": "13900003001",
  "code": "123456",
  "password": "hmtt123456"
}
```

成功响应：

```json
{
  "code": 0,
  "message": "success",
  "data": null
}
```

注册成功后会创建默认 `USER` 角色账号，密码以 BCrypt 摘要保存；接口不会自动签发登录凭证，客户端需再调用登录接口。验证码无效或过期返回 HTTP `400`，手机号已注册返回 HTTP `409`。

### 2.6 刷新 Access Token

```http
POST /api/v1/auth/refresh
Cookie: hmtt_refresh_token=<登录时收到的 Cookie>
```

无需请求体，也不需要 Access Token。服务端校验 Redis 会话后轮换 Refresh Token，并写入新的 Cookie。

成功响应：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "accessToken": "<新的 JWT>",
    "expiresIn": 1800
  }
}
```

无 Cookie、Cookie 非法、Redis 会话不存在或账号不可用时返回 HTTP `401`，并清理本次响应中的 Refresh Cookie。

### 2.7 退出当前设备登录

```http
POST /api/v1/auth/logout
Authorization: Bearer <Access Token>
```

无需请求体。服务端删除 Redis 中该会话，并通过 `Set-Cookie` 清除 Refresh Cookie。

成功响应：

```json
{
  "code": 0,
  "message": "success",
  "data": null
}
```

Access Token 无效、过期或对应 Redis 会话不存在时，网关返回 HTTP `401`。

## 3. 作者稿件服务

所有本节接口均需要有效 Access Token，角色可为 `USER` 或 `AUDITOR`。稿件只能由其作者本人修改或提交。

### 3.1 创建草稿

```http
POST /api/v1/media/articles
Authorization: Bearer <Access Token>
Content-Type: application/json
```

请求体：

```json
{
  "channelId": 1,
  "title": "文章标题",
  "content": "文章正文"
}
```

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `channelId` | number | 所属频道 ID。 |
| `title` | string | 稿件标题。 |
| `content` | string | 稿件正文。 |

成功响应的 `data` 为稿件对象，初始 `status` 为 `DRAFT`：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "id": 2091937157851045890,
    "authorId": 2000000000000000001,
    "channelId": 1,
    "title": "文章标题",
    "content": "文章正文",
    "status": "DRAFT",
    "submitTime": null,
    "auditTime": null,
    "auditReason": null,
    "version": 0,
    "createdTime": null,
    "updatedTime": null,
    "deleted": 0
  }
}
```

### 3.2 查询我的稿件列表

```http
GET /api/v1/media/articles?page=1&size=20&status=REJECTED
Authorization: Bearer <Access Token>
```

| 参数 | 类型 | 必填 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `page` | number | 否 | `1` | 页码，从 1 开始。 |
| `size` | number | 否 | `20` | 每页数量，范围为 1 到 100。 |
| `status` | string | 否 | - | 按 `DRAFT`、`PENDING`、`REJECTED`、`APPROVED` 筛选。 |

成功响应的 `records` 不返回大正文，包含 `id`、`channelId`、`title`、`status`、`auditReason`、`submitTime`、`auditTime` 和 `updatedTime`。接口固定使用当前 Access Token 对应的作者 ID 查询，不能读取其他作者稿件。

### 3.3 查询我的稿件详情

```http
GET /api/v1/media/articles/{articleId}
Authorization: Bearer <Access Token>
```

路径参数 `articleId` 是作者侧稿件 ID，即 `media_article.id`。成功响应的 `data` 返回标题、完整正文、当前状态、提交/审核时间、`auditReason` 和乐观锁版本号。

稿件不存在、已删除或不归属当前用户时返回 HTTP `400`，不会因为调用人拥有审核员角色而跳过作者归属校验。

### 3.4 修改草稿或驳回稿件

```http
PUT /api/v1/media/articles/{articleId}
Authorization: Bearer <Access Token>
Content-Type: application/json
```

路径参数：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `articleId` | number | 作者侧稿件 ID，即 `media_article.id`。 |

请求体字段与创建草稿相同：`channelId`、`title`、`content`。

成功响应：

```json
{
  "code": 0,
  "message": "success",
  "data": null
}
```

仅 `DRAFT` 或 `REJECTED` 状态且归属当前作者的稿件允许修改；`PENDING`、`APPROVED` 稿件或他人稿件会返回业务失败。

### 3.5 提交审核

```http
POST /api/v1/media/articles/{articleId}/submit
Authorization: Bearer <Access Token>
```

无请求体。只允许当前作者提交可编辑稿件。提交前会检查标题、正文以及启用的敏感词、联系方式等规则；通过后稿件进入 `PENDING`。

成功响应：

```json
{
  "code": 0,
  "message": "success",
  "data": null
}
```

## 4. 审核服务

本节接口仅限 `AUDITOR` 角色。普通用户调用会被拒绝。

### 4.1 审核通过

```http
POST /api/v1/media/admin/articles/{articleId}/approve
Authorization: Bearer <审核员 Access Token>
```

无请求体。仅允许审核 `PENDING` 稿件。

成功响应：

```json
{
  "code": 0,
  "message": "success",
  "data": null
}
```

通过后 media 服务在本地事务内将稿件更新为 `APPROVED`，写入审核记录和 Outbox 事件。后续由 RabbitMQ 异步创建公开文章，因此当前接口不直接返回公开文章 ID。

### 4.2 审核驳回

```http
POST /api/v1/media/admin/articles/{articleId}/reject
Authorization: Bearer <审核员 Access Token>
Content-Type: application/json
```

请求体：

```json
{
  "reason": "内容需要补充来源说明"
}
```

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `reason` | string | 驳回原因。 |

成功响应：

```json
{
  "code": 0,
  "message": "success",
  "data": null
}
```

驳回后稿件变为 `REJECTED`，作者可以修改后重新提交。

## 5. 公开文章服务

本节接口允许匿名访问，不需要 Access Token。公开文章由 article 服务消费发布事件后独立创建，因此 `article_info.id` 与作者稿件 ID 可能不同。

### 5.1 分页查询公开文章

```http
GET /api/v1/articles?page=1&size=20&channelId=1
```

| 参数 | 类型 | 必填 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `page` | number | 否 | `1` | 页码，从 1 开始。 |
| `size` | number | 否 | `20` | 每页数量，范围为 1 到 100。 |
| `channelId` | number | 否 | - | 按频道筛选。 |

成功响应：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "page": 1,
    "size": 20,
    "total": 1,
    "records": [
      {
        "id": 2091937964965122050,
        "channelId": 1,
        "title": "文章标题",
        "summary": "文章正文摘要",
        "publishTime": "2026-08-25T01:17:30.671",
        "readCount": 120
      }
    ]
  }
}
```

分页参数不合法时返回 HTTP `400`。
列表的 `readCount` 来自 MySQL 已同步的总数，可能短暂落后于详情接口。

### 5.2 查询公开文章详情

```http
GET /api/v1/articles/{id}
```

路径参数 `id` 是公开文章 ID，即 `article_info.id`，不是作者稿件 `media_article.id`。

成功响应：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "id": 2091937964965122050,
    "authorId": 2000000000000000001,
    "channelId": 1,
    "title": "文章标题",
    "content": "文章正文",
    "publishTime": "2026-08-25T01:17:30.671",
    "readCount": 121
  }
}
```

文章不存在或不是 `PUBLISHED` 状态时返回 HTTP `404`。
每次成功读取详情计为一次 PV，包括匿名请求和重复打开；`readCount` 优先返回 Redis 实时总数。Redis 不可用时仍读取 MySQL，返回已持久化总数，本次 PV 可能丢失。

## 6. 重置密码

### 6.1 发送重置密码验证码

```http
POST /api/v1/auth/password-reset-codes
Content-Type: application/json
```

```json
{
  "phone": "13900003001"
}
```

接口不会根据手机号是否已注册返回不同结果。验证码 5 分钟内有效，同一手机号 60 秒内只能发送一次。

### 6.2 提交新密码

```http
POST /api/v1/auth/password/reset
Content-Type: application/json
```

```json
{
  "phone": "13900003001",
  "code": "123456",
  "newPassword": "newPassword123"
}
```

成功后不自动登录，并立即删除该账号全部 Redis 登录会话。验证码无效或过期返回 HTTP `400`；账号不可用返回 HTTP `401`。

## 7. 当前状态说明

本文只描述当前已实现的接口。删除稿件、频道管理、审核任务分配和前端页面尚未实现，不能作为现有 API 使用。

对应可执行请求参考：[auth.http](../../http/auth.http) 和 [media-publication.http](../../http/media-publication.http)。
