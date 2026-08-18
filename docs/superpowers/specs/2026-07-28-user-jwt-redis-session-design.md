# 用户 JWT 与 Redis 会话设计

## 1. 目标

在 `hmtt-user` 已有的手机号密码登录基础上，增加可撤销、多端独立的登录会话能力。

- Access Token 使用 RS256 签名，有效期 30 分钟。
- Refresh Token 有效期 7 天，用于无感续期。
- 同一账号允许在多个设备或浏览器会话中同时登录。
- 退出登录只注销当前设备会话。
- Refresh Token 不向 JavaScript 暴露，服务端不保存其明文。

本期只实现用户服务的登录、刷新和退出接口；网关统一鉴权和“登录设备管理”界面不在本期范围内。

## 2. 方案选择

采用“RS256 JWT Access Token + 随机 Refresh Token + Redis 会话”的方案。

Access Token 是短期 JWT，供 Vue 在调用业务 API 时放入 `Authorization: Bearer <token>` 请求头。Refresh Token 是使用 `SecureRandom` 生成的随机不透明字符串，不是 JWT。它由浏览器通过 `HttpOnly Cookie` 保存；Redis 只保存其 SHA-256 哈希值。

不采用“两个 Token 都放 localStorage”的方案，因为长期凭证可被网页 JavaScript 读取。也不采用“只用一个长期 JWT”的方案，因为无法可靠地实现当前设备退出、刷新令牌轮换和多端独立失效。

## 3. 会话模型

每次密码登录均创建一个新的会话，不互相覆盖。会话 ID 使用 UUID；Redis Key 为：

```text
hmtt:auth:session:{sessionId}
```

Refresh Token 使用下列可解析但不可伪造的格式：

```text
{sessionId}.{base64url(randomBytes)}
```

其中 `sessionId` 是 UUID，`randomBytes` 至少 32 字节并由 `SecureRandom` 生成。会话 ID 只用于定位 Redis Key，不属于凭证秘密；后半段随机值才是 Refresh Token 的秘密。Redis 保存完整 Refresh Token 的 SHA-256 哈希。服务端会先解析 `sessionId` 定位会话，再以常量时间比较完整 Token 的哈希。

Redis 中保存以下字段，并设置 7 天 TTL：

| 字段 | 含义 |
|---|---|
| `userId` | 当前登录用户 ID |
| `refreshTokenHash` | Refresh Token 的 SHA-256 哈希，绝不保存明文 |
| `createdAt` | 会话创建时间，UTC 时间戳 |
| `expiresAt` | 会话失效时间，UTC 时间戳 |

Access Token 的 JWT Claims：

| Claim | 含义 |
|---|---|
| `sub` | 用户 ID |
| `jti` | 会话 ID |
| `iat` | 签发时间 |
| `exp` | 过期时间 |

JWT 不携带手机号、昵称、密码、Refresh Token 或权限列表。

## 4. 密钥管理

`hmtt-user` 持有 RS256 私钥，只允许它签发 Access Token。后续 `hmtt-gateway` 和其他资源服务只使用公钥验证 Token，不持有私钥。

私钥不得提交到 Git、不得写入普通 Nacos 配置。开发环境通过被 `.gitignore` 忽略的本地密钥文件或环境变量注入；测试和生产环境通过 CI/CD 密钥变量或密钥管理服务注入。公钥可作为非敏感配置提供给网关。

## 5. 接口设计

### 5.1 密码登录

```text
POST /api/v1/auth/login
```

请求体沿用现有的手机号和密码。密码验证成功后：

1. 创建 Redis 会话。
2. 签发 30 分钟 Access Token。
3. 生成 7 天 Refresh Token，将其哈希写入 Redis。
4. 通过 `Set-Cookie` 写入 `hmtt_refresh_token`。
5. 返回 Access Token、其有效秒数和用户公开信息。

响应体：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "accessToken": "eyJ...",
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

### 5.2 刷新 Access Token

```text
POST /api/v1/auth/refresh
```

浏览器自动携带 `hmtt_refresh_token` Cookie。服务端从 Token 中得到会话 ID，读取 Redis 会话并比对哈希。校验通过后：

1. 签发新的 30 分钟 Access Token。
2. 生成新的 Refresh Token。
3. 原 Refresh Token 立即失效，Redis 以原子比较并替换的方式更新为新 Token 的哈希；会话的 `expiresAt` 不延长，TTL 重置为该会话的剩余有效期。
4. 通过新的 `Set-Cookie` 覆盖浏览器 Cookie。

响应体只返回新的 Access Token 和 `expiresIn`。Refresh Token 不进入 JSON。

### 5.3 退出当前设备

```text
POST /api/v1/auth/logout
```

调用方在 `Authorization` 请求头中携带 Access Token。服务端提取 `jti` 会话 ID，删除对应 Redis Key，并用 `Set-Cookie` 立即清除 `hmtt_refresh_token` Cookie。此后该会话无法刷新 Token。

网关鉴权实现前，业务服务会在下一阶段接入“Access Token 的签名、过期和 Redis 会话存在性校验”，使退出后 Access Token 可以立即失效。

## 6. Cookie 规则

Cookie 名称为 `hmtt_refresh_token`。

| 环境 | HttpOnly | Secure | SameSite | Path |
|---|---:|---:|---|---|
| 本地 HTTP 开发 | 是 | 否 | Lax | `/api/v1/auth` |
| 测试和生产 HTTPS | 是 | 是 | Lax | `/api/v1/auth` |

`Secure` 在本地 HTTP 下必须关闭，否则浏览器不会发送 Cookie；生产环境必须开启。当前阶段前后端以同站点或经网关反向代理为目标，因此使用 `SameSite=Lax`。若未来前端与后端使用不同站点，需要改为 `SameSite=None; Secure` 并补充 CORS 与 CSRF 策略。

## 7. 错误处理和安全要求

- 登录失败仍返回“账号或密码错误”，不泄露账号是否存在。
- 刷新 Token 缺失、过期、哈希不匹配或 Redis 会话不存在时，返回 HTTP 401，并清除 Refresh Cookie。
- Refresh Token 每次刷新均轮换；Redis 使用原子比较并替换，旧 Token 再次使用或并发重复使用时必须失败。
- 任何日志不得输出密码、Access Token、Refresh Token、私钥或完整 Cookie。
- 随机 Token 使用 `SecureRandom`；持久化比对使用 SHA-256 哈希。
- 账号被禁用时，后续刷新请求必须拒绝；本期不追溯删除该用户全部历史会话，后续“踢下线”功能统一处理。
- 登录接口限流将在 Sentinel/Redis 限流阶段实现，不在本期混入。

## 8. 组件边界

| 组件 | 职责 |
|---|---|
| `AuthController` | HTTP 请求、Cookie 写入/删除、调用应用服务 |
| `AuthService` | 密码登录、刷新、退出的业务编排 |
| `JwtTokenService` | RS256 Token 签发和解析 |
| `RefreshTokenService` | 生成随机 Refresh Token、编码和解析会话标识、哈希 |
| `LoginSessionRepository` | Redis 会话读写、删除和 TTL 管理 |
| `LoginResultVO` | 登录成功响应中的 Access Token 和用户公开信息 |

`UserAccountMapper` 仍只负责读取用户账号；不会承担 Token 或 Redis 逻辑。

## 9. 测试与验收

- 正确密码登录：返回 Access Token，响应写入 HttpOnly Refresh Cookie，Redis 出现 7 天会话。
- 错误密码：返回 401，不创建 Redis 会话，不写 Cookie。
- 刷新成功：返回新 Access Token，Cookie 值变化，旧 Refresh Token 不能再次刷新。
- 退出成功：Redis 会话删除，Cookie 被清除，后续刷新返回 401。
- Refresh Token 缺失、篡改、过期：均返回 401。
- JWT 解析：验证 RS256 签名、`sub`、`jti`、过期时间。
- 完整 Maven 测试通过，并使用本地 Docker Redis 和 MySQL 进行一次真实 HTTP 联调。

## 10. 配置

非敏感参数放入 Nacos 的 `hmtt-user.yaml`：Access Token 有效期、Refresh Token 有效期、Cookie 名称和 Cookie 安全开关。私钥位置或私钥内容通过环境变量注入，不写进 Nacos。

本地开发将使用环境变量指定私钥文件路径；项目提供被 Git 忽略的示例配置说明，但不提交真实私钥。
