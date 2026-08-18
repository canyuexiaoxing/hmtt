# Gateway Access Token Authentication Design

## Goal

在 `hmtt-gateway` 实现统一的 Access Token 鉴权。网关在转发受保护请求前验证 RS256 JWT，并校验其对应的 Redis 登录会话仍有效，使当前设备退出登录后，尚未到期的 Access Token 立即失效。

## Scope

本期只实现网关侧的身份认证和可信身份透传。

- 校验 `Authorization: Bearer <Access Token>`。
- 使用 RSA 公钥验证 RS256 签名与 JWT 标准过期时间。
- 使用 JWT 的 `sub` 和 `jti` 校验 Redis 会话。
- 为下游服务写入可信用户与会话请求头。
- 为认证失败和 Redis 不可用提供统一 JSON 响应。

本期不实现角色权限、文章作者权限、Sentinel 限流、黑名单、Token 密钥轮换或前端 Vue 登录状态管理。

## Existing Contract

`hmtt-user` 使用 RSA 私钥签发 Access Token。Token 的标准声明如下：

| Claim | Type | Meaning |
| --- | --- | --- |
| `sub` | String | 用户 ID |
| `jti` | UUID String | 当前设备登录会话 ID |
| `iat` | Instant | 签发时间 |
| `exp` | Instant | 过期时间 |

每次登录创建 Redis Hash：

```text
hmtt:auth:session:{sessionId}
```

其中 `userId` 字段与 Token 的 `sub` 对应。用户退出时，`hmtt-user` 删除此 Key 并清除 Refresh Token Cookie。

## Request Flow

```text
Client
  |
  | Authorization: Bearer <Access Token>
  v
hmtt-gateway
  |-- validate Bearer syntax
  |-- verify RS256 signature and exp with public key
  |-- read sub and jti
  |-- HGET hmtt:auth:session:{jti} userId from Redis
  |-- compare Redis userId with JWT sub
  |-- remove client supplied X-User-Id / X-Session-Id
  |-- add trusted X-User-Id / X-Session-Id
  v
Route and load-balance to the downstream service
```

Redis 查询不做本地正向缓存，保证删除会话后旧 Access Token 的下一次请求立即失效。

## Public Paths

以下认证端点不要求 Access Token：

```text
POST /api/v1/auth/login
POST /api/v1/auth/refresh
```

所有 `OPTIONS` 预检请求也绕过鉴权过滤器，仍由现有 `globalcors` 返回跨域许可响应；这不是对业务 API 的匿名放行。

`POST /api/v1/auth/logout` 不是白名单接口，必须带有效 Access Token，随后由 `hmtt-user` 删除当前 Redis 会话。

后续新增的业务接口默认受网关鉴权保护；真正公开的接口必须显式加入白名单，而不是默认放行。

## Token Verification and Session Validation

网关使用与 `hmtt-user` 私钥配对的 RSA 公钥执行 RS256 验签。网关绝不持有私钥，不能签发 Access Token。

验签成功后还必须满足：

1. `sub` 可解析为正数用户 ID。
2. `jti` 可解析为 UUID。
3. Redis 会话 Key 存在。
4. Redis 会话的 `userId` 与 JWT 的 `sub` 一致。

JWT 无效、过期、必要声明缺失、Redis 会话不存在或用户 ID 不一致时，网关返回 `401 Unauthorized`。Redis 不可用时，网关返回 `503 Service Unavailable`，不得绕过会话检查放行请求。

## Trusted Identity Headers

验证成功后，网关删除请求中已有的下列头，防止客户端伪造：

```text
X-User-Id
X-Session-Id
```

然后以验证结果重新写入这两个头并转发。下游服务只能信任来自内部网关网络的这两个头；生产部署必须通过网络策略、内网服务发现或安全组阻止客户端直接访问业务服务端口。

## Error Response

网关认证失败使用项目统一响应结构：

```json
{
  "code": 401,
  "message": "Access Token 无效或已过期",
  "data": null
}
```

Redis 不可用时：

```json
{
  "code": 503,
  "message": "认证服务暂不可用",
  "data": null
}
```

响应不返回 Token、密钥、异常堆栈、Redis Key 或验签细节。

## Configuration and Key Distribution

Nacos 的 `dev / HMTT_GROUP / hmtt-gateway.yaml` 保存非敏感配置：认证白名单和认证开关。

本地开发的 RSA 公钥文件通过环境变量 `HMTT_AUTH_JWT_PUBLIC_KEY_PATH` 指定，放在被 Git 忽略的 `.local-secrets` 目录。生产环境将公钥作为配置挂载或由受控配置中心分发；私钥始终仅由 `hmtt-user` 的密钥管理配置提供。

## Tests and Acceptance Criteria

1. `POST /api/v1/auth/login` 和 `POST /api/v1/auth/refresh` 在没有 Access Token 时仍可路由；`OPTIONS` 预检请求不被鉴权过滤器拒绝。
2. 缺少、格式错误、篡改或过期的 Bearer Token 返回 401，且不访问下游服务。
3. 有效 JWT 但 Redis 会话不存在时返回 401。
4. 有效 JWT 但 Redis `userId` 不一致时返回 401。
5. 有效 JWT 与有效 Redis 会话会转发，并且下游请求只收到网关写入的 `X-User-Id` 和 `X-Session-Id`。
6. Redis 查询失败时返回 503，且不访问下游服务。
7. 网关模块测试和完整 Maven 测试通过；完成一次真实登录、退出、旧 Access Token 被网关拒绝的本地联调。
