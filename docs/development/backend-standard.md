# 黑马头条后端企业开发规范

本文档用于约束黑马头条项目后端开发方式。后续代码、配置、文档和验证流程都按本文档执行。

## 1. 开发原则

本项目按企业微服务项目方式开发，但本地环境允许使用轻量化单机中间件。

核心原则：

- 本地环境以方便开发和调试为目标。
- 代码结构、依赖管理、配置方式、日志、异常、接口、数据库脚本必须按企业规范执行。
- 生产环境设计必须支持高可用、权限隔离、监控、备份和安全治理。
- 任何功能都先跑通最小链路，再逐步补充业务能力。
- 每完成一个小步骤都要验证，不能堆到最后一起排错。

## 2. 环境分层

项目按环境区分配置和部署策略：

| 环境 | 说明 | 中间件策略 |
| :--- | :--- | :--- |
| local | 本地开发环境 | Docker Compose 单机 |
| dev | 开发联调环境 | 可单机，也可共用开发集群 |
| test | 测试环境 | 尽量接近生产 |
| staging | 预发环境 | 高度接近生产 |
| prod | 生产环境 | 高可用集群 |

本地环境不是生产环境。本地可以单机，生产必须按高可用方案设计。

## 3. 中间件策略

### 3.1 Nacos

本地开发：

- 使用单机 Nacos。
- 用于服务注册、服务发现和配置中心学习验证。

生产环境：

- 使用 Nacos 集群。
- 配置数据使用 MySQL 持久化。
- 不允许使用内置临时存储作为生产配置中心。

### 3.2 MySQL

本地开发：

- 使用 Docker 单实例 MySQL。
- 使用项目业务账号连接，不使用 root 作为应用账号。

生产环境：

- 使用 RDS、主从、MGR 或其他高可用方案。
- 必须有备份、恢复、慢 SQL、监控、权限隔离。
- 应用账号只允许访问自己的业务库。

### 3.3 Redis

本地开发：

- 使用单机 Redis。
- 开启密码。
- 数据目录映射到项目 `docker/data/redis`。

生产环境：

- 小规模高可用优先使用 Redis Sentinel。
- 需要水平分片时使用 Redis Cluster。
- 必须设计 key 命名、过期时间、缓存穿透、缓存击穿、缓存雪崩处理方案。

### 3.4 RabbitMQ

本地开发：

- 使用单机 RabbitMQ。
- 开启 Management 管理后台。

生产环境：

- 使用 RabbitMQ 集群。
- 关键队列优先考虑 Quorum Queue。
- 必须设计消息确认、失败重试、死信队列、幂等消费、监控告警。

## 4. Maven 规范

### 4.1 父 POM 职责

父 POM 主要负责：

- 管理子模块。
- 管理 Java 版本。
- 管理依赖版本。
- 管理 Maven 插件版本。
- 管理项目编码。

父 POM 默认使用 `dependencyManagement` 管理版本，不直接把业务依赖强加给所有子模块。

### 4.2 子 POM 职责

子模块只引入自己需要的依赖。

示例：

- `hmtt-user` 需要 HTTP 接口，可以引入 `spring-boot-starter-web`。
- `hmtt-gateway` 使用 Spring Cloud Gateway，不引入普通 Web MVC starter。
- `hmtt-common` 和 `hmtt-model` 不应引入 Web、数据库、中间件等重依赖。

### 4.3 版本升级原则

Spring Boot 管理的依赖优先升级 Spring Boot BOM。

Spring Cloud 管理的依赖优先升级 Spring Cloud BOM。

Spring Cloud Alibaba 管理的依赖优先升级 Spring Cloud Alibaba BOM。

项目单独管理的依赖，如 MyBatis-Plus、Knife4j、JJWT，通过对应版本属性升级。

除非有明确安全漏洞或兼容性原因，否则不单独覆盖 BOM 中某个底层依赖版本。

## 5. 模块职责

当前模块规划：

| 模块 | 职责 |
| :--- | :--- |
| hmtt-parent | 父工程，统一版本和插件管理 |
| hmtt-common | 公共能力，如统一返回、异常、常量、工具类 |
| hmtt-model | 公共模型，如 Entity、DTO、VO |
| hmtt-gateway | 网关服务，负责路由、鉴权、限流 |
| hmtt-user | 用户服务，负责登录、用户资料、用户关系 |
| hmtt-article | 文章服务，负责文章列表、详情、发布、状态 |

后续可按业务复杂度扩展：

- `hmtt-media`
- `hmtt-comment`
- `hmtt-search`
- `hmtt-admin`
- `hmtt-behavior`
- `hmtt-file`

## 6. Java 包结构规范

业务服务推荐包结构：

```text
com.hmtt.user
├── UserApplication.java
├── config
├── controller
├── service
│   └── impl
├── mapper
├── domain
│   ├── entity
│   ├── dto
│   └── vo
├── enums
└── constants
```

职责说明：

- `controller`：接收 HTTP 请求，只做参数接收、校验和结果返回。
- `service`：业务接口。
- `service.impl`：业务实现。
- `mapper`：数据库访问接口。
- `entity`：数据库表映射对象。
- `dto`：请求参数对象。
- `vo`：响应对象。
- `config`：配置类。
- `constants`：常量。
- `enums`：枚举。

Controller 不直接写 SQL，不直接操作 Redis，不直接发送 MQ。

## 7. 配置文件规范

配置按环境拆分。

推荐结构：

```text
application.yml
application-dev.yml
application-test.yml
application-prod.yml
```

`application.yml` 放公共配置：

- 服务名
- 激活环境
- 通用日志配置

`application-dev.yml` 放本地开发配置：

- 本地 MySQL
- 本地 Redis
- 本地 RabbitMQ
- 本地 Nacos

`application-prod.yml` 不允许写死真实密码。生产敏感信息应来自：

- 环境变量
- Nacos 加密配置
- Kubernetes Secret
- 云厂商密钥管理系统

本地开发可以临时写明文密码，但必须限制在开发环境配置中。

## 8. API 返回规范

接口统一返回结构，不直接返回散乱的 `String`、`Map`。

推荐统一返回对象放在 `hmtt-common`：

```text
Result<T>
```

基本字段：

- `code`：业务状态码。
- `message`：提示信息。
- `data`：响应数据。

Controller 返回示例：

```java
return Result.success(data);
```

健康检查接口可以短期返回字符串，但正式业务接口必须统一返回 `Result<T>`。

## 9. 异常处理规范

项目必须使用统一异常处理。

推荐放在 `hmtt-common`：

- `BusinessException`
- `ErrorCode`
- `GlobalExceptionHandler`

要求：

- Controller 不到处写 `try-catch`。
- 业务错误抛 `BusinessException`。
- 系统异常统一记录日志并返回通用错误。
- 参数校验异常统一转换为友好提示。

## 10. 参数校验规范

请求参数使用 Jakarta Validation。

常用注解：

- `@NotNull`
- `@NotBlank`
- `@Size`
- `@Min`
- `@Max`
- `@Pattern`

Controller 接收 DTO 时使用：

```java
@Valid
```

不允许只靠前端校验。

## 11. 日志规范

统一使用 Slf4j。

禁止在业务代码中使用：

```java
System.out.println(...)
```

日志级别：

- `debug`：开发排查细节。
- `info`：关键业务流程。
- `warn`：可恢复异常或异常状态。
- `error`：不可忽略的系统异常。

日志中禁止打印：

- 密码
- token
- 身份证号
- 手机号完整值
- 其他敏感信息

## 12. 数据库规范

### 12.1 脚本管理

数据库脚本必须进入项目版本管理。

推荐目录：

```text
docker/mysql/init
docs/db
```

后续业务建表脚本推荐按版本保存：

```text
docs/db/migration/V1.0.0__init_user_tables.sql
docs/db/migration/V1.0.1__init_article_tables.sql
```

### 12.2 命名规范

表名使用小写下划线：

```text
user_profile
article_info
```

字段名使用小写下划线：

```text
created_time
updated_time
is_deleted
```

每张业务表建议包含：

- `id`
- `created_time`
- `updated_time`
- `is_deleted`

### 12.3 账号规范

应用服务使用业务账号，不使用 root。

本地开发：

```text
hmtt / hmtt123456
```

生产环境：

- 每个业务系统独立账号。
- 最小权限原则。
- 密码不写入 Git。

## 13. Redis 规范

### 13.1 Key 命名

Redis key 使用统一前缀：

```text
hmtt:{service}:{business}:{id}
```

示例：

```text
hmtt:user:token:10001
hmtt:article:detail:20001
hmtt:article:hot:list
```

### 13.2 过期时间

除非明确需要永久保存，否则 Redis key 必须设置过期时间。

不同业务使用不同 TTL：

- 登录 token：按登录有效期。
- 验证码：分钟级。
- 文章详情缓存：分钟级或小时级。
- 热点榜单：短周期刷新。

### 13.3 缓存风险

后续涉及缓存时必须考虑：

- 缓存穿透
- 缓存击穿
- 缓存雪崩
- 数据一致性

## 14. RabbitMQ 规范

### 14.1 命名规范

Exchange 命名：

```text
hmtt.{service}.exchange
```

Queue 命名：

```text
hmtt.{service}.{business}.queue
```

Routing key 命名：

```text
hmtt.{service}.{event}
```

示例：

```text
hmtt.article.exchange
hmtt.article.audit.queue
hmtt.article.published
```

### 14.2 消息可靠性

正式业务必须考虑：

- 生产者确认。
- 消费者手动确认。
- 失败重试。
- 死信队列。
- 幂等消费。
- 消息堆积监控。

本地第一阶段可以先跑通基本发送和消费，但代码设计不能阻碍后续加入可靠性机制。

## 15. Nacos 规范

服务名使用小写短横线：

```text
hmtt-user
hmtt-article
hmtt-gateway
```

配置 Data ID 推荐：

```text
hmtt-user.yaml
hmtt-article.yaml
hmtt-gateway.yaml
```

本项目 Group 默认：

```text
HMTT_GROUP
```

生产环境应按项目、环境或租户规划 namespace。

## 16. 安全规范

禁止提交：

- 生产数据库密码
- 生产 Redis 密码
- 生产 RabbitMQ 密码
- JWT 私钥
- 云服务 AccessKey
- 真实用户隐私数据

安全扫描警告不能永久忽略。处理优先级：

1. 升级 BOM 补丁版本。
2. 升级对应组件版本。
3. 必要时单独覆盖依赖版本。
4. 记录不能立即修复的原因和风险。

## 17. CI/CD 规范

CI/CD 是企业交付流程的一部分，本项目后续必须接入，但不在服务最小链路跑通前强行建设。

### 17.1 接入时机

满足以下条件后开始接入 CI/CD：

- Maven 多模块构建稳定。
- 至少一个服务可以启动并注册到 Nacos。
- 项目有基础测试或最小健康检查验证。
- Dockerfile 规则确定。
- Nacos 配置坐标规则确定。
- Git 分支和提交规范确定。

### 17.2 基础流水线

基础 CI 流程至少包含：

```text
拉取代码
-> 设置 JDK 17
-> 缓存 Maven 依赖
-> mvn validate
-> mvn test
-> mvn package
```

后续加入镜像构建：

```text
mvn package
-> docker build
-> docker push
```

测试环境部署：

```text
拉取镜像
-> 注入环境变量
-> 启动服务
-> 健康检查
-> 验证 Nacos 注册
```

### 17.3 环境变量注入

CI/CD 部署服务时，不修改代码里的 `application.yml`，而是通过运行环境注入变量：

```text
SPRING_PROFILES_ACTIVE
NACOS_SERVER_ADDR
NACOS_NAMESPACE
NACOS_GROUP
```

示例：

```text
SPRING_PROFILES_ACTIVE=test
NACOS_SERVER_ADDR=test-nacos.company.com:8848
NACOS_NAMESPACE=test
NACOS_GROUP=HMTT_GROUP
```

应用启动后读取：

```text
Namespace: test
Group: HMTT_GROUP
Data ID: hmtt-user.yaml
```

### 17.4 分支与发布

推荐流程：

```text
feature/*
-> Pull Request
-> CI 检查
-> Code Review
-> 合并 develop
-> 部署 test
-> 验证通过
-> 合并 main 或 release
-> 发布生产
```

生产发布必须有人工确认或审批节点。

### 17.5 安全要求

CI/CD 中禁止明文写入生产密码、token、私钥。

敏感信息应放在：

- GitHub Actions Secrets
- Jenkins Credentials
- GitLab CI Variables
- Kubernetes Secret
- 云厂商密钥管理系统

## 18. 验证规范

每完成一个小步骤必须验证。

常用命令：

```powershell
mvn -pl hmtt-user -am validate
mvn -pl hmtt-user -am compile
mvn -pl hmtt-user -am test
```

多模块局部构建时：

```powershell
-pl
```

表示指定模块。

```powershell
-am
```

表示同时构建该模块依赖的项目内模块。

服务启动后必须验证：

- 端口是否监听。
- 接口是否可访问。
- 是否注册到 Nacos。
- 是否能连接 MySQL。
- 是否能连接 Redis。
- 是否能连接 RabbitMQ。

## 19. 当前阶段执行顺序

当前阶段先跑通用户服务最小链路：

1. 整理 `hmtt-user` 配置文件。
2. 保留 `UserApplication` 启动类。
3. 增加统一返回对象 `Result<T>`。
4. 增加健康检查接口。
5. 启动 `hmtt-user`。
6. 验证 HTTP 接口。
7. 验证 Nacos 服务注册。
8. 再进入 MySQL 表结构、实体、Mapper 和登录接口开发。
9. 服务链路稳定后，再补 Dockerfile 和基础 CI/CD。

后续所有代码按本文档执行。
