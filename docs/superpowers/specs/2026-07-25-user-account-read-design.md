# hmtt-user 读取 user_account 表设计

## 1. 目标

让 `hmtt-user` 具备读取 `hmtt_user.user_account` 表的基础持久层能力。

本阶段只实现：

- 引入 MyBatis-Plus。
- 创建 `UserAccount` 实体。
- 创建 `UserAccountMapper`。
- 编写持久层测试，验证 Java 可以读取 `user_account` 表。

本阶段不实现：

- 登录接口。
- 注册接口。
- 密码校验。
- JWT。
- Redis 登录态。
- 短信验证码。
- 前端页面。

## 2. 技术选择

使用 MyBatis-Plus 作为 ORM/Mapper 层。

选择原因：

- 当前父 POM 已经管理 `mybatis-plus-spring-boot3-starter` 版本。
- MyBatis/MyBatis-Plus 在国内 Java 企业项目中仍然非常主流。
- 适合微服务项目中对 SQL 可控性要求较高的业务。
- 后续可以平滑扩展到分页、条件查询、逻辑删除、登录查询等场景。

## 3. 模块边界

代码只放在 `hmtt-user` 服务中，因为 `user_account` 是用户服务自己的业务表。

计划包结构：

```text
com.hmtt.user
├── domain
│   └── entity
│       └── UserAccount.java
└── mapper
    └── UserAccountMapper.java
```

测试包结构：

```text
com.hmtt.user.mapper
└── UserAccountMapperTest.java
```

## 4. 依赖设计

`hmtt-user/pom.xml` 增加：

```xml
<dependency>
    <groupId>com.baomidou</groupId>
    <artifactId>mybatis-plus-spring-boot3-starter</artifactId>
</dependency>
```

版本不写在子 POM 中，由父 POM 的 `dependencyManagement` 管理。

测试阶段使用 Spring Boot 测试能力：

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-test</artifactId>
    <scope>test</scope>
</dependency>
```

## 5. 实体设计

实体类名：

```text
UserAccount
```

映射表：

```text
user_account
```

字段映射：

| Java 字段 | 数据库字段 | 类型 |
| --- | --- | --- |
| `id` | `id` | `Long` |
| `phone` | `phone` | `String` |
| `passwordHash` | `password_hash` | `String` |
| `nickname` | `nickname` | `String` |
| `avatarUrl` | `avatar_url` | `String` |
| `status` | `status` | `Integer` |
| `createdTime` | `created_time` | `LocalDateTime` |
| `updatedTime` | `updated_time` | `LocalDateTime` |
| `deleted` | `deleted` | `Integer` |

`id` 使用 `@TableId` 标记。当前只读取数据，不在本阶段决定最终 ID 生成策略。

## 6. Mapper 设计

Mapper 接口：

```text
UserAccountMapper
```

继承：

```java
BaseMapper<UserAccount>
```

本阶段不写 XML Mapper，不写自定义 SQL。先使用 MyBatis-Plus 自带的 `selectById` 和 `selectOne` 验证基础链路。

## 7. 测试设计

测试目标：

- Spring Boot 能启动测试上下文。
- MyBatis-Plus 能扫描到 `UserAccountMapper`。
- Java 能连接本地 Docker MySQL。
- 能向 `user_account` 插入测试数据。
- 能通过 Mapper 查询到测试数据。
- 测试结束后清理测试数据。

测试数据约定：

```text
id: 1000000000000000001
phone: 13900000001
nickname: 测试用户
status: 1
deleted: 0
```

测试不校验密码登录，所以 `password_hash` 可以为空。

## 8. 配置要求

测试使用当前 `hmtt-user` 的 `application.yml` 和 Nacos `hmtt-user.yaml` 配置。

运行测试前需要保证：

```text
Docker Desktop 已启动
hmtt-mysql 已启动
hmtt-nacos 已启动
Nacos dev / HMTT_GROUP / hmtt-user.yaml 配置存在
Flyway 已经创建 user_account 表
```

## 9. 验收标准

执行：

```powershell
mvn -pl hmtt-user -am test
```

预期：

- Maven 构建成功。
- `UserAccountMapperTest` 通过。
- 已有 `ResultTest` 不回归。
- MySQL 中测试数据被清理，不留下固定测试手机号。

## 10. 后续衔接

本阶段完成后，下一阶段可以继续做：

1. 密码编码组件。
2. 用户密码登录 Service。
3. 登录 Controller。
4. JWT 与 Redis 登录态。

这些内容不在本阶段实现。
