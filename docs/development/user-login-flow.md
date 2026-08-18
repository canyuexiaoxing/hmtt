# 用户密码登录开发说明

## 1. 文档目的

本文记录 `hmtt-user` 手机号密码登录的文件职责、调用关系、接口协议、异常处理和本地联调方式。

当前阶段已完成密码校验、JWT Access Token 签发、Redis Refresh Token 会话、刷新与登出。客户端通过 `hmtt-gateway` 访问用户认证接口。

## 2. 接口协议

请求：

```http
POST /api/v1/auth/login
Content-Type: application/json
```

```json
{
  "phone": "13900002001",
  "password": "hmtt123456"
}
```

登录成功：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "id": 2000000000000000001,
    "phone": "13900002001",
    "nickname": "本地联调用户",
    "avatarUrl": null
  }
}
```

认证失败时返回 HTTP 401：

```json
{
  "code": 401,
  "message": "账号或密码错误",
  "data": null
}
```

参数校验失败时返回 HTTP 400。未预期异常返回 HTTP 500，详细堆栈只记录在服务端日志中。

## 3. 文件职责

| 文件 | 所属层 | 职责 |
| --- | --- | --- |
| `controller/request/PasswordLoginRequest.java` | 接口层 | 接收 JSON，校验手机号格式和密码长度 |
| `controller/AuthController.java` | 接口层 | 暴露登录路由，把 Request 转换成 Command |
| `domain/dto/PasswordLoginCommand.java` | 业务输入 | 承载 Controller 交给认证服务的参数 |
| `service/AuthService.java` | 业务契约 | 定义密码登录能力 |
| `service/impl/AuthServiceImpl.java` | 业务实现 | 查询账号、检查状态、校验密码、组装结果 |
| `mapper/UserAccountMapper.java` | 数据访问层 | 使用 MyBatis-Plus 访问 `user_account` 表 |
| `domain/entity/UserAccount.java` | 持久化模型 | 映射 `user_account` 表字段 |
| `security/PasswordService.java` | 安全组件 | 使用 BCrypt 编码和校验密码 |
| `domain/vo/LoginUserVO.java` | 接口输出 | 只承载允许返回给调用方的用户公开信息 |
| `exception/AuthException.java` | 业务异常 | 表示可预期的认证失败 |
| `exception/GlobalExceptionHandler.java` | 异常边界 | 把校验、认证和系统异常转换为统一响应 |
| `common/web/Result.java` | 公共响应 | 定义所有服务统一的 `code/message/data` 结构 |
| `controller/AuthControllerTest.java` | HTTP 测试 | 验证路由、响应、校验和异常映射 |
| `service/AuthServiceTest.java` | 业务测试 | 验证密码、账号状态和逻辑删除规则 |

## 4. 正常调用链

```text
前端 / Apifox
  -> hmtt-gateway:51800
  -> Nacos lb://hmtt-user
  -> PasswordLoginRequest
  -> AuthController
  -> PasswordLoginCommand
  -> AuthService
  -> AuthServiceImpl
  -> UserAccountMapper
  -> MySQL user_account
  -> PasswordService.matches
  -> LoginUserVO
  -> Result.success
  -> HTTP 200
```

`PasswordLoginRequest` 和 `PasswordLoginCommand` 都是被动的数据对象。真正把参数传入业务层的是：

```java
authService.passwordLogin(command);
```

## JWT 与 Redis 登录状态

密码正确后，`AuthService` 会创建一个新的设备会话，并将它保存在 Redis：

```text
hmtt:auth:session:{sessionId}
```

每次登录都会生成不同的 `sessionId`，因此同一账号可以在多个浏览器或设备同时登录。Redis 只保存 Refresh Token 的 SHA-256 哈希，不保存明文 Token。

登录接口 `POST /api/v1/auth/login` 返回 30 分钟有效的 Access Token：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "accessToken": "...",
    "expiresIn": 1800,
    "user": {
      "id": 2000000000000000001
    }
  }
}
```

Refresh Token 不在 JSON 中返回。Controller 通过 `Set-Cookie` 将它写成 `HttpOnly` Cookie，浏览器 JavaScript 无法读取。Vue 将 Access Token 临时放在运行内存，并在业务请求中设置：

```http
Authorization: Bearer {accessToken}
```

Access Token 过期后，前端请求 `POST /api/v1/auth/refresh`。浏览器会自动携带 Refresh Token Cookie，后端校验 Redis 会话并轮换 Refresh Token，返回新的 Access Token。旧 Refresh Token 立即失效。

退出当前设备调用 `POST /api/v1/auth/logout`，请求头携带 Access Token。服务端删除对应 Redis 会话并清除 Refresh Token Cookie。之后该设备无法再刷新登录状态。

RSA 私钥只保存在本机或部署环境，通过 `HMTT_AUTH_JWT_PRIVATE_KEY_PATH` 提供给用户服务；详细操作见 [local-jwt-key.md](local-jwt-key.md)。不得将密码、Access Token、Refresh Token 或私钥写入日志、Nacos 普通配置或 Git。

Request 属于 HTTP 接口协议，Command 属于业务服务契约。后续增加验证码、设备参数或其他调用入口时，HTTP 结构可以变化，而 `AuthService` 不必被迫跟随变化。

## 5. 异常调用链

```text
请求字段不合法
  -> MethodArgumentNotValidException
  -> GlobalExceptionHandler
  -> HTTP 400

账号不存在、密码错误、账号禁用
  -> AuthException
  -> GlobalExceptionHandler
  -> HTTP 401

数据库异常或其他未预期异常
  -> Exception
  -> 服务端记录完整 ERROR 日志
  -> GlobalExceptionHandler
  -> HTTP 500 通用提示
```

账号不存在、已删除和密码错误统一提示“账号或密码错误”，避免攻击者通过响应差异探测已注册手机号。

## 6. 本地联调

依赖环境：

- Nacos：`localhost:8848`
- MySQL：`localhost:3306`
- 网关服务：`localhost:51800`
- 用户服务：`localhost:51801`（仅供服务内部联调，不作为客户端入口）
- Nacos namespace：`dev`
- Nacos group：`HMTT_GROUP`

启动：

```powershell
mvn -pl hmtt-user spring-boot:run
mvn -pl hmtt-gateway spring-boot:run
```

运行测试：

```powershell
mvn -pl hmtt-user -am test
```

本地联调账号必须使用 BCrypt 摘要保存密码。禁止向 `user_account.password_hash` 写入明文密码，也不要把个人或共享环境的真实密码提交到 Git。

## 7. 构建产物注意事项

`target` 是 Maven 构建输出目录。删除或重命名资源文件后，普通的 `compile`、`test` 或 `spring-boot:run` 不一定清除 `target/classes` 中的旧文件。

如果配置表现与 `src/main/resources` 不一致，先检查 `target/classes`。发现陈旧资源后执行：

```powershell
mvn -pl hmtt-user -am clean
```

然后重新启动服务。本项目曾因残留的 `target/classes/application-dev.yml`，导致服务错误注册到 Nacos 的 `public/DEFAULT_GROUP`；清理后恢复为 `dev/HMTT_GROUP`。

## 8. 后续工作

1. 登录成功后签发短期 Access Token。
2. 签发可轮换的 Refresh Token。
3. Redis 保存登录会话并设置过期时间。
4. 实现退出登录和 Token 刷新。
5. 网关统一验证 Token。
6. 增加登录限流、失败审计和风险控制。
