# 用户密码登录与数据库迁移设计

## 1. 目标

为 `hmtt-user` 建立第一条可重复部署的业务数据库迁移，并为手机号加密码登录设计清晰的模块边界。

本设计分两个实施阶段：

1. 引入 Flyway，创建 `user_account` 表并完成真实 MySQL 验收。
2. 在数据库迁移稳定后，实现实体、Mapper、密码登录、JWT 和 Redis 登录态。

第一阶段不实现短信验证码、用户注册、找回密码、RBAC 和前端页面。

## 2. 技术选择

### 2.1 数据库迁移

使用 Flyway 和 SQL 版本迁移。

选择原因：

- Spring Boot 原生支持。
- SQL 变更直观，适合当前 MySQL 项目。
- 迁移按版本执行一次，并通过校验和防止已执行脚本被修改。
- 开发、测试和生产可以执行相同的结构迁移。

不同时使用 `schema.sql`、`data.sql`、Liquibase 或 ORM 自动建表，数据库结构只由 Flyway 管理。

### 2.2 密码存储

新密码使用 BCrypt 单向哈希，不保存明文密码或可逆密文。

选择原因：

- BCrypt 在 Java 企业项目中非常常见，Spring Security 支持成熟。
- BCrypt 自带随机盐，同一个密码每次生成的哈希不同。
- 生成结果中包含算法版本、cost、盐和哈希，数据库保存一个字符串即可。

数据库保存完整编码结果，包括算法参数、盐和哈希。字段长度使用 `VARCHAR(255)`，为参数调整和算法升级预留空间。

## 3. 数据库职责边界

Docker 初始化脚本只负责：

- 创建 `hmtt_user` 和 `hmtt_article` 数据库。
- 创建本地开发业务账号 `hmtt`。
- 给业务账号授予对应数据库权限。

`hmtt-user` 的 Flyway 只负责 `hmtt_user` 中的业务表、索引和必要的结构变更。

迁移目录：

```text
hmtt-user/src/main/resources/db/migration
└── V1__create_user_account.sql
```

Flyway 使用应用的主 `DataSource`。数据库连接信息继续由 Nacos 的 `hmtt-user.yaml` 提供。

## 4. 用户表

表名：`user_account`

| 字段 | MySQL 类型 | 可空 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 无 | 用户主键，由应用生成 |
| `phone` | `VARCHAR(20)` | 否 | 无 | 登录手机号 |
| `password_hash` | `VARCHAR(255)` | 是 | `NULL` | BCrypt 哈希；为纯短信用户预留空值 |
| `nickname` | `VARCHAR(64)` | 否 | 无 | 用户昵称 |
| `avatar_url` | `VARCHAR(512)` | 是 | `NULL` | 头像地址 |
| `status` | `TINYINT` | 否 | `1` | `1` 正常，`0` 禁用 |
| `created_time` | `DATETIME(3)` | 否 | 当前时间 | 创建时间 |
| `updated_time` | `DATETIME(3)` | 否 | 当前时间 | 最后更新时间 |
| `deleted` | `TINYINT` | 否 | `0` | `0` 未删除，`1` 已删除 |

约束和索引：

```text
PRIMARY KEY (id)
UNIQUE KEY uk_user_account_phone (phone)
```

约定：

- `phone` 在第一阶段保存规范化后的完整手机号。
- 业务日志不得记录完整手机号。
- 用户逻辑删除后不立即允许复用原手机号；后续注销流程负责脱敏或替换唯一标识。
- `password_hash` 为空的用户不能使用密码登录。

## 5. Flyway 配置

`hmtt-user` 引入：

```text
org.flywaydb:flyway-core
org.flywaydb:flyway-mysql
```

版本由 Spring Boot BOM 管理，子模块不单独指定版本。

Nacos 中的开发配置增加：

```yaml
spring:
  flyway:
    enabled: true
    locations: classpath:db/migration
    validate-on-migrate: true
    clean-disabled: true
    out-of-order: false
```

不启用 `baseline-on-migrate`。当前业务库没有既有业务表，应从 `V1` 正常建立历史。

迁移失败、校验失败或数据库不可连接时，`hmtt-user` 必须启动失败。

已经在共享环境执行过的版本迁移不得直接修改。结构变更通过新增 `V2`、`V3` 等迁移向前修复。

## 6. 密码登录接口

第一阶段认证接口：

```text
POST /api/user/auth/login/password
```

请求示例：

```json
{
  "phone": "13800138000",
  "password": "用户输入的原始密码"
}
```

处理流程：

```text
Controller 参数校验
→ AuthService 按手机号查询 user_account
→ 检查用户存在、未删除且状态正常
→ 使用 BCrypt 校验原始密码和 password_hash
→ 生成 JWT
→ Redis 保存登录态
→ 返回 Result<LoginResponse>
```

原始密码只存在于当前请求内存中，不写入数据库、日志、消息队列或缓存。

## 7. 短信验证码扩展

后期新增独立接口：

```text
POST /api/user/auth/login/sms
```

验证码存储在 Redis，不存入 MySQL：

```text
Key: hmtt:auth:sms:login:{phone}
TTL: 5 分钟
```

密码登录和短信登录分别完成身份校验，校验成功后共用 JWT 和 Redis 登录态创建逻辑。

短信扩展需要单独设计：

- 短信服务商适配层。
- 发送频率和每日次数限制。
- 验证码错误次数限制。
- 防重放和验证码使用后删除。
- 风险登录与审计日志。

## 8. Java 模块边界

计划包结构：

```text
com.hmtt.user
├── controller
├── service
├── mapper
├── domain
│   ├── entity
│   ├── dto
│   └── vo
├── security
└── exception
```

职责：

- `controller`：请求接收、参数校验和响应。
- `service`：用户状态、密码校验和登录业务编排。
- `mapper`：数据库访问。
- `domain.entity`：数据库实体。
- `domain.dto`：请求数据。
- `domain.vo`：对外响应数据。
- `security`：密码编码、JWT 和登录态。
- `exception`：业务异常和统一错误映射。

Controller 不直接访问 Mapper，也不直接编写 JWT 或 Redis 操作。

## 9. 错误和安全策略

第一阶段错误语义：

| 错误 | 对外消息 |
| --- | --- |
| 手机号不存在 | 账号或密码错误 |
| 密码错误 | 账号或密码错误 |
| `password_hash` 为空 | 账号或密码错误 |
| 用户被禁用 | 账号已禁用 |
| 请求频率过高 | 登录请求过于频繁 |

手机号不存在和密码错误使用相同消息，避免泄露手机号注册状态。

日志禁止记录：

- 原始密码。
- 完整密码哈希。
- 完整手机号。
- 完整 JWT。
- Redis 登录态值。

BCrypt cost 参数应在目标运行环境压测后确定，不能盲目使用极高参数造成登录接口拒绝服务风险。

## 10. 测试和验收

### 10.1 Flyway 阶段

1. 迁移前确认 `user_account` 不存在。
2. 启动 `hmtt-user`，确认 `V1` 执行成功。
3. 验证字段、主键和手机号唯一索引。
4. 验证 `flyway_schema_history` 中存在一条成功的 `V1` 记录。
5. 再次启动服务，确认 `V1` 不重复执行。
6. 执行 `mvn -pl hmtt-user -am test`，确认现有测试不回归。

### 10.2 登录阶段

登录实现遵循测试先行，至少覆盖：

- 正确手机号和密码登录成功。
- 手机号不存在返回统一认证失败。
- 密码错误返回统一认证失败。
- 密码哈希为空不能密码登录。
- 禁用用户不能登录。
- 已删除用户不能登录。
- JWT 和 Redis 登录态仅在身份校验成功后创建。
- 日志不包含密码和完整 token。

## 11. 实施顺序

1. 引入 Flyway 依赖。
2. 增加 Flyway 配置。
3. 编写 `V1__create_user_account.sql`。
4. 连接 Docker MySQL 完成迁移验收。
5. 引入 MyBatis-Plus 和 Spring Security Crypto。
6. 实现实体与 Mapper。
7. 为密码认证编写失败测试。
8. 实现 BCrypt 密码认证。
9. 实现 JWT 与 Redis 登录态。
10. 实现密码登录接口和接口测试。

每一阶段单独验证，不把数据库迁移、ORM、JWT 和 Redis 一次性全部引入。
