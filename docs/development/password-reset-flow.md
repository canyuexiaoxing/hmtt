# 手机号重置密码开发说明

## 1. 目标与范围

本文定义 `hmtt-user` 的手机号验证码重置密码流程。目标是让已注册用户在忘记密码时，用手机号验证码设置新密码，并立即让该账号在所有设备上的既有登录状态失效。

本功能复用现有的短信验证码、BCrypt、JWT 和 Redis 登录会话能力，不新增 MySQL 表，也不在重置成功后自动登录。

## 2. 接口设计

### 2.1 发送重置密码验证码

```http
POST /api/v1/auth/password-reset-codes
Content-Type: application/json
```

```json
{
  "phone": "13900003001"
}
```

接口返回统一成功响应，不根据手机号是否已注册返回不同结果，避免通过接口枚举用户账号。验证码只输出到本地开发环境的 `hmtt-user` 日志；正式环境由短信服务商发送。

### 2.2 提交新密码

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

成功时返回 HTTP `200` 和 `Result.success(null)`，不签发 Access Token 或 Refresh Token。调用方应使用新密码显式登录。

验证码无效或已过期返回 HTTP `400`；验证码正确但账号不存在、已删除或已禁用时统一返回 HTTP `401`，不泄露账号具体状态。

## 3. Redis 设计

重置密码验证码与注册、短信登录验证码完全隔离：

```text
hmtt:auth:sms:reset:code:{phone}
hmtt:auth:sms:reset:cooldown:{phone}
```

- 验证码有效期：5 分钟。
- 同一手机号发送冷却：60 秒。
- 校验使用 Lua 脚本原子执行“读取、比较、删除”，正确验证码只能成功一次。

为了支持“该账号所有设备立即下线”，登录会话仓储新增用户维度索引：

```text
hmtt:auth:session:{sessionId}
hmtt:auth:user-sessions:{userId}
```

第二个 Key 是 Redis Set，保存该用户当前或近期创建过的 `sessionId`。登录时加入集合；退出登录时移除；重置密码时读取集合并删除其中每个会话 Key，最后删除集合本身。

集合的过期时间与最长 Refresh Token 有效期保持一致。自然过期会话可能在集合中留下短期失效 ID；重置时删除不存在的会话 Key 是幂等的，不影响安全性。

## 4. 业务调用链

```text
前端 / Apifox
  -> hmtt-gateway:51800
  -> Nacos lb://hmtt-user
  -> PasswordResetRequest
  -> AuthController
  -> UserPasswordResetService
  -> SmsVerificationService.verifyAndConsumeResetCode
  -> UserAccountMapper 更新 password_hash
  -> PasswordService.encode (BCrypt)
  -> LoginSessionRepository.deleteAllByUserId
  -> Redis 删除全部设备会话
  -> Result.success(null)
```

重置密码接口必须处于网关认证白名单，因为用户此时没有可用的 Access Token。

## 5. 一致性与安全边界

MySQL 密码更新与 Redis 会话删除不是同一个事务资源，不能假装它们是一个分布式事务。实现顺序为：先原子消费验证码，再更新密码摘要，最后删除用户全部 Redis 会话。

Redis 会话删除必须设计为幂等：重复删除相同会话、删除已经自然过期的会话都应成功。若 Redis 不可用，接口必须返回系统错误并记录告警级错误日志，不能向调用方宣称“所有设备已下线”。后续可通过重试或补偿任务增强跨存储一致性。

新密码只会交给 `PasswordService.encode` 生成 BCrypt 摘要。禁止写入明文密码、验证码、Access Token、Refresh Token 或私钥到日志、Nacos 普通配置、接口响应和 Git。

## 6. 预期代码边界

| 位置 | 计划职责 |
| --- | --- |
| `controller/request/PasswordResetCodeRequest.java` | 接收并校验发送验证码的手机号 |
| `controller/request/PasswordResetRequest.java` | 接收并校验手机号、验证码和新密码 |
| `domain/dto/PasswordResetCommand.java` | Controller 传递给业务层的重置参数 |
| `service/UserPasswordResetService.java` | 定义重置密码业务契约 |
| `service/impl/UserPasswordResetServiceImpl.java` | 编排验证码、账号、BCrypt 与会话失效 |
| `service/SmsVerificationService.java` | 增加发送、校验并消费重置密码验证码能力 |
| `security/LoginSessionRepository.java` | 维护用户会话索引并提供全部会话删除能力 |
| `controller/AuthController.java` | 暴露两个 HTTP 接口，不承载业务规则 |
| `docs/nacos/dev/hmtt-gateway.yaml` | 配置两个公开路径 |

## 7. 测试与联调标准

单元测试至少覆盖：

1. 重置验证码使用独立 Redis Key 和冷却 Key。
2. 验证码正确时更新 BCrypt 密码摘要。
3. 验证码错误、过期或被重复使用时不更新密码。
4. 重置成功后删除同一用户的多个 Redis 会话。
5. 账号不存在、已删除、已禁用时不泄露具体账号状态。
6. Controller 写入正确响应且不返回 Token。

端到端联调至少覆盖：

```text
发送重置验证码
-> 重置密码
-> 原密码登录失败
-> 新密码登录成功
-> 重置前签发的 Access Token 请求受保护接口返回 401
```

## 8. 不在本次范围内

- 接入阿里云、腾讯云等真实短信平台。
- 图形验证码、短信风控、设备指纹和失败次数锁定。
- 密码历史校验与禁止复用旧密码。
- 分布式补偿任务、审计事件和告警平台接入。
