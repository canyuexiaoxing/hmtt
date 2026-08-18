# hmtt-user AuthService 密码登录设计

## 1. 目标

为 `hmtt-user` 增加密码登录业务编排能力。

本阶段只实现：

- `PasswordLoginCommand` 请求命令对象。
- `LoginUserVO` 登录成功后的用户基础信息。
- `AuthException` 认证异常。
- `AuthService` 接口。
- `AuthServiceImpl` 实现。
- `AuthService` 集成测试。

本阶段不实现：

- Controller 接口。
- JWT。
- Redis 登录态。
- 注册。
- 短信验证码。
- 前端页面。

## 2. 业务流程

```text
PasswordLoginCommand(phone, password)
        ↓
AuthService.passwordLogin(command)
        ↓
UserAccountMapper 按 phone 查询 user_account
        ↓
检查用户存在、未删除、未禁用、password_hash 不为空
        ↓
PasswordService.matches(rawPassword, passwordHash)
        ↓
返回 LoginUserVO
```

## 3. 错误规则

对外错误消息：

| 场景 | 错误消息 |
| --- | --- |
| 手机号不存在 | 账号或密码错误 |
| `password_hash` 为空 | 账号或密码错误 |
| 密码错误 | 账号或密码错误 |
| `deleted = 1` | 账号或密码错误 |
| `status = 0` | 账号已禁用 |

手机号不存在、密码错误、密码哈希为空、已删除用户使用同一个消息，避免泄露账号状态。

## 4. 类型设计

### 4.1 PasswordLoginCommand

包名：

```text
com.hmtt.user.domain.dto
```

字段：

```text
phone: String
password: String
```

本阶段不做 Jakarta Validation 注解，Controller 阶段再统一处理请求参数校验。

### 4.2 LoginUserVO

包名：

```text
com.hmtt.user.domain.vo
```

字段：

```text
id: Long
phone: String
nickname: String
avatarUrl: String
```

不返回 `passwordHash`、`status`、`deleted`。

### 4.3 AuthException

包名：

```text
com.hmtt.user.exception
```

继承：

```text
RuntimeException
```

本阶段只保存错误消息。后续统一异常处理时再扩展错误码。

### 4.4 AuthService

包名：

```text
com.hmtt.user.service
```

方法：

```java
LoginUserVO passwordLogin(PasswordLoginCommand command);
```

### 4.5 AuthServiceImpl

包名：

```text
com.hmtt.user.service.impl
```

依赖：

```text
UserAccountMapper
PasswordService
```

## 5. 查询设计

按手机号查询：

```java
new LambdaQueryWrapper<UserAccount>()
        .eq(UserAccount::getPhone, command.getPhone())
        .last("LIMIT 1")
```

虽然 `phone` 有唯一索引，仍然限制查询返回一条，避免异常数据导致业务不可控。

## 6. 测试设计

测试使用真实 Spring Boot 上下文和本地 Docker MySQL。

每个测试写入一个固定测试用户，调用 `AuthService.passwordLogin`，最后清理测试数据。

测试覆盖：

- 正确密码登录成功。
- 错误密码返回 `账号或密码错误`。
- 手机号不存在返回 `账号或密码错误`。
- `password_hash` 为空返回 `账号或密码错误`。
- `status = 0` 返回 `账号已禁用`。
- `deleted = 1` 返回 `账号或密码错误`。

## 7. 验收标准

执行：

```powershell
mvn -pl hmtt-user -Dtest=AuthServiceTest test
```

预期：

- `AuthServiceTest` 通过。

执行：

```powershell
mvn -pl hmtt-user -am test
```

预期：

- 所有已存在测试不回归。
- AuthService 新测试通过。
- MySQL 中不残留固定测试手机号。
