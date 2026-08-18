# 黑马头条微服务项目要求

## 1. 项目定位

本项目为一个新闻资讯与自媒体内容平台，参考“黑马头条”业务模型，采用前后端分离和微服务架构实现。

项目目标不是简单堆技术，而是按企业开发思路完成一个可运行、可扩展、可维护的内容平台。技术选型应围绕业务需要展开，优先保证核心链路稳定、清晰、可调试。

核心业务包括：

- 用户登录、认证、个人信息
- 新闻频道、文章列表、文章详情
- 自媒体作者发布文章、草稿、上下架
- 管理端文章审核、频道管理、敏感词管理
- 评论、点赞、收藏、关注
- 文章搜索、热点文章、阅读量统计
- 图片、头像、文章封面、素材文件管理

## 2. 总体架构要求

项目采用 Java 微服务架构，后端基于 Spring Cloud Alibaba 体系建设，前端采用 Vue 3。

推荐技术栈：

- 后端语言：Java 17
- 后端框架：Spring Boot 3.x
- 微服务框架：Spring Cloud + Spring Cloud Alibaba
- 注册与配置中心：Nacos
- 网关：Spring Cloud Gateway
- 服务调用：OpenFeign
- 限流熔断：Sentinel
- 缓存：Redis
- 消息队列：RabbitMQ
- 数据库：MySQL
- ORM：MyBatis Plus
- 搜索：Elasticsearch
- 文件存储：MinIO
- 认证授权：JWT + Redis
- 接口文档：Knife4j / OpenAPI
- 构建工具：Maven
- 版本管理：Git
- 代码托管：GitHub 或 Gitee
- 容器化：Docker + Docker Compose
- 前端：Vue 3 + Vite + TypeScript + Pinia + Vue Router + Axios

## 3. 微服务模块划分

推荐 Maven 多模块结构：

```text
hmtt
├── hmtt-common
├── hmtt-model
├── hmtt-feign-api
├── hmtt-gateway
├── hmtt-user
├── hmtt-article
├── hmtt-media
├── hmtt-admin
├── hmtt-search
├── hmtt-file
└── pom.xml
```

模块职责：

- `hmtt-common`：统一返回、异常处理、工具类、常量、基础配置
- `hmtt-model`：实体类、DTO、VO、枚举
- `hmtt-feign-api`：服务间调用接口与 fallback
- `hmtt-gateway`：统一入口、路由、鉴权、跨域、限流
- `hmtt-user`：用户登录、用户信息、关注、粉丝、收藏、点赞
- `hmtt-article`：文章列表、文章详情、频道、评论聚合、阅读量
- `hmtt-media`：自媒体端，文章发布、草稿、素材、上下架
- `hmtt-admin`：管理端，文章审核、频道管理、敏感词、用户管理
- `hmtt-search`：文章搜索、关键词联想、搜索历史
- `hmtt-file`：MinIO 文件上传、图片管理

第一阶段建议只实现：

- `hmtt-common`
- `hmtt-model`
- `hmtt-gateway`
- `hmtt-user`
- `hmtt-article`

其余模块后续逐步加入。

## 4. Nacos 要求

Nacos 用于服务注册发现和配置中心。

开发环境：

- Nacos 单机
- 本地 MySQL、Redis、RabbitMQ 等中间件可通过 Docker Compose 启动

生产设计：

- Nacos 3 节点集群
- 使用 MySQL 持久化配置
- 配置按环境隔离：`dev`、`test`、`prod`

Nacos 配置坐标示例：

```text
Namespace: dev
Group: HMTT_GROUP
Data ID:
- hmtt-gateway.yaml
- hmtt-user.yaml
- hmtt-article.yaml
- hmtt-media.yaml
- hmtt-admin.yaml
- hmtt-search.yaml
- hmtt-file.yaml
```

要求：

- 所有微服务注册到 Nacos
- 公共配置放入 Nacos
- 每个服务拥有独立配置
- Gateway 根据服务名转发请求
- Sentinel 规则可通过 Nacos 动态配置

## 5. Gateway 要求

Spring Cloud Gateway 作为系统统一入口。

职责：

- 统一路由转发
- JWT 鉴权
- CORS 跨域处理
- 登录白名单
- 请求日志
- IP 限流
- Sentinel 网关限流

路由示例：

```text
/api/user/**     -> hmtt-user
/api/article/**  -> hmtt-article
/api/media/**    -> hmtt-media
/api/admin/**    -> hmtt-admin
/api/search/**   -> hmtt-search
/api/file/**     -> hmtt-file
```

## 6. Redis 要求

Redis 用于缓存、登录状态、计数、限流、分布式锁等场景。

开发环境：

- Redis 单机

生产设计：

- 优先采用 Redis 哨兵模式：1 主 2 从 3 哨兵
- 后续可扩展为 Redis Cluster 分片集群

选择说明：

- 黑马头条的主要缓存场景是热点文章、登录 token、验证码、点赞状态、阅读量计数等。
- 初期更关注高可用和故障转移，因此哨兵模式比 Cluster 更适合第一版企业化设计。
- 如果后续数据量和缓存容量明显增大，再升级到 Redis Cluster。

使用场景：

- 用户登录 token 缓存
- 验证码缓存
- 热点文章缓存
- 文章详情缓存
- 频道列表缓存
- 点赞、收藏状态缓存
- 阅读量计数
- 防重复提交
- 接口限流
- 分布式锁

Key 设计示例：

```text
login:token:{userId}
captcha:phone:{phone}
article:detail:{articleId}
article:hot:{channelId}
article:read_count:{articleId}
user:like:article:{userId}
lock:article:publish:{articleId}
```

## 7. RabbitMQ 要求

RabbitMQ 用于业务解耦、异步处理、削峰和最终一致性。

开发环境：

- RabbitMQ 单机

生产设计：

- RabbitMQ 集群
- 核心业务队列优先使用 Quorum Queue
- 配置死信交换机和死信队列

使用场景：

- 文章发布后异步审核
- 文章审核通过后同步 Elasticsearch
- 文章审核通过后刷新文章缓存
- 阅读量异步统计
- 用户点赞、收藏、评论后异步记录行为数据
- 热点文章异步计算
- 通知类消息异步发送

交换机和队列建议：

```text
hmtt.article.exchange
hmtt.article.audit.queue
hmtt.article.es.sync.queue
hmtt.article.cache.refresh.queue
hmtt.article.read.queue
hmtt.user.behavior.queue
hmtt.dead.letter.exchange
hmtt.dead.letter.queue
```

路由 key 示例：

```text
article.audit
article.es.sync
article.cache.refresh
article.read
user.behavior
```

要求：

- 消费者必须保证幂等性
- 失败消息进入重试或死信队列
- 关键业务需要记录消息日志
- 阅读量等高频写操作优先异步处理，避免直接打满数据库

## 8. Sentinel 要求

Sentinel 用于微服务流量治理。

要求：

- Gateway 层配置接口级限流
- 服务内部对核心资源配置熔断降级
- OpenFeign 调用配置 fallback
- Sentinel 规则支持 Nacos 动态配置
- 登录、文章详情、文章列表、搜索等高频接口必须有限流设计

使用场景：

- 登录接口限流，防止暴力请求
- 文章列表接口限流，保护 article 服务
- 文章详情热点参数限流，防止热点文章压垮服务
- 搜索接口限流，保护 Elasticsearch
- Feign 调用失败时走 fallback

## 9. Seata 要求

Seata 不作为第一阶段核心要求。

设计原则：

- 单个服务内部使用本地事务
- 跨服务业务优先采用 RabbitMQ 实现最终一致性
- 只有强一致业务才考虑 Seata
- 不在文章浏览、搜索、点赞、收藏等高并发链路滥用分布式事务

可预留 Seata 的场景：

- 用户积分变更 + 积分流水
- 作者收益结算 + 账户余额 + 结算记录
- 其他明确需要强一致的账户类业务

项目要求：

- 第一阶段不实现 Seata
- 架构设计中保留 Seata 扩展点
- 后续可使用 Seata AT 或 Saga 模式做一个小型强一致业务演示

## 10. MySQL 要求

开发阶段可以使用单库多表，生产设计按业务拆库。

建议业务库：

```text
hmtt_user
hmtt_article
hmtt_media
hmtt_admin
```

要求：

- 使用 MyBatis Plus
- 表字段包含创建时间、更新时间、逻辑删除字段
- 重要字段建立合理索引
- 数据库脚本纳入版本管理
- 文章表按发布时间或文章 ID 预留分表扩展思路

第一阶段不强制实现：

- MySQL 主从
- 分库分表
- 读写分离

这些属于后续架构升级内容。

## 11. Elasticsearch 要求

Elasticsearch 用于文章全文搜索。

开发环境：

- Elasticsearch 单节点

生产设计：

- 3 节点 Elasticsearch 集群

要求：

- 文章审核通过后通过 RabbitMQ 异步写入 ES
- 文章下架或删除后同步更新 ES
- 支持标题搜索、正文搜索、关键词高亮
- 支持搜索历史和关键词联想

索引示例：

```text
hmtt_article
```

第一阶段可暂不实现搜索服务，第二阶段加入。

## 12. MinIO 要求

MinIO 用于文件和图片存储。

开发环境：

- MinIO 单机

生产设计：

- MinIO 分布式集群

使用场景：

- 用户头像
- 文章封面
- 自媒体素材图片
- 管理端上传资源

要求：

- 文件上传由 `hmtt-file` 服务统一处理
- 返回可访问 URL 或对象 key
- 限制文件类型和文件大小
- 图片上传接口需要鉴权

## 13. Docker 要求

Docker 用于开发环境中间件启动和后续容器化部署。

开发阶段：

- 使用 Docker Compose 启动中间件
- 微服务应用先通过 IntelliJ 本地运行

建议 Docker Compose 管理：

- Nacos
- MySQL
- Redis
- RabbitMQ
- Elasticsearch
- Kibana
- MinIO
- Sentinel Dashboard
- Zipkin 或 SkyWalking
- Prometheus
- Grafana

后期要求：

- 每个微服务提供 Dockerfile
- 支持构建服务镜像
- 支持通过 Docker Compose 启动完整系统

暂不建议第一阶段使用 Kubernetes。Kubernetes 成本较高，适合项目成熟后作为部署进阶内容。

## 14. Git 和 GitHub 要求

项目使用 Git 进行版本控制，代码托管到 GitHub 或 Gitee。

分支模型：

```text
main      稳定版本
dev       开发主分支
feature/* 功能分支
fix/*     修复分支
```

提交信息规范：

```text
feat: add user login api
fix: fix jwt token validation
docs: update nacos config guide
refactor: optimize article cache logic
test: add article service tests
```

要求：

- 每个阶段开发前创建功能分支
- 重要功能通过 Pull Request 合并
- README 记录启动方式
- 不提交本地敏感配置、密码、token
- 使用 `.gitignore` 忽略构建产物和 IDE 临时文件

## 15. Maven 要求

项目采用 Maven 多模块结构。

要求：

- 父工程统一管理版本
- 使用 `dependencyManagement` 管理依赖版本
- 各微服务只引入自己需要的依赖
- 公共模块避免过度膨胀
- 环境配置区分 `dev`、`test`、`prod`

父工程统一管理：

- Spring Boot
- Spring Cloud
- Spring Cloud Alibaba
- MyBatis Plus
- Knife4j
- Lombok
- Hutool
- JJWT 或 Spring Security 相关依赖

## 16. Vue 前端要求

前端采用 Vue 3 技术栈，前后端分离。

推荐技术栈：

- Vue 3
- Vite
- TypeScript
- Pinia
- Vue Router
- Axios
- Element Plus

前端拆分建议：

- 管理端：频道管理、文章审核、用户管理、敏感词管理
- 自媒体端：发布文章、素材管理、文章上下架、查看审核状态
- 用户端：文章列表、文章详情、搜索、评论、点赞、收藏

第一阶段建议优先做：

- 管理端基础页面
- 自媒体端发布文章页面

用户端可以先通过接口测试工具验证，不必一开始做完整页面。

要求：

- Axios 统一封装请求
- 统一处理 token
- 统一处理错误码
- 路由权限控制
- 登录失效自动跳转
- 前端通过 Gateway 访问后端接口

## 17. 认证与权限要求

认证方式：

- JWT + Redis

要求：

- 登录成功后生成 JWT
- Redis 保存登录态或 token 黑名单
- Gateway 统一校验 token
- 支持接口白名单
- 管理端、自媒体端、用户端权限隔离

后续可扩展：

- Spring Security
- RBAC 权限模型
- 菜单权限
- 按钮权限

第一阶段可以先实现简单角色控制。

## 18. 企业开发规范要求

后端规范：

- 统一返回结果
- 全局异常处理
- 参数校验
- 业务异常码
- 日志规范
- 接口鉴权
- 接口限流
- 幂等处理
- 敏感信息脱敏
- 配置分环境隔离
- 数据库脚本版本管理
- 服务健康检查

可观测性：

- 日志携带 traceId
- 使用 Micrometer Tracing + Zipkin，或 SkyWalking
- Prometheus + Grafana 做监控

测试要求：

- 核心 service 写单元测试
- 核心接口写接口测试
- MQ 消费者需要测试幂等和失败重试
- 登录、文章发布、文章审核、搜索同步为重点测试链路

## 19. 推荐开发阶段

### 第一阶段：最小可运行微服务版本

目标：先跑通微服务基础链路。

内容：

- Git 初始化
- Maven 多模块父工程
- Nacos 单机
- Gateway
- User 服务
- Article 服务
- MySQL
- Redis 单机
- RabbitMQ 单机
- JWT 登录
- Knife4j 接口文档
- 文章列表和文章详情

### 第二阶段：核心业务完善

内容：

- Media 服务
- Admin 服务
- 文章发布
- 草稿保存
- 文章审核
- RabbitMQ 异步审核
- RabbitMQ 阅读量异步统计
- Redis 热点文章缓存
- Sentinel 限流熔断

### 第三阶段：搜索与文件

内容：

- Search 服务
- Elasticsearch
- 审核通过后 MQ 同步 ES
- 搜索关键词高亮
- MinIO 文件上传
- 文章封面和素材管理

### 第四阶段：前端与工程化

内容：

- Vue 3 管理端
- Vue 3 自媒体端
- Axios 封装
- 路由权限
- Dockerfile
- Docker Compose
- GitHub 仓库
- GitHub Actions 基础 CI
- README 启动文档

### 第五阶段：进阶架构

内容：

- Redis 哨兵
- RabbitMQ Quorum Queue
- Nacos 集群
- MySQL 主从设计
- Sentinel Nacos 动态规则
- Seata 强一致小场景演示
- Prometheus + Grafana
- SkyWalking

## 20. 技术选型判断

必须使用：

- Java 17
- Maven
- Git
- Spring Boot
- Spring Cloud Alibaba
- Nacos
- Gateway
- OpenFeign
- MySQL
- Redis
- RabbitMQ

建议使用：

- Sentinel
- Elasticsearch
- MinIO
- Docker Compose
- Vue 3
- Knife4j / OpenAPI

谨慎使用：

- Seata
- Redis Cluster
- MySQL 分库分表
- Kubernetes
- Service Mesh

原因：

- Seata 只适合少量强一致场景，不适合高并发内容浏览链路。
- Redis Cluster 适合大容量和高吞吐缓存场景，第一版用哨兵更合理。
- MySQL 分库分表会明显增加复杂度，应先保留设计，不急于实现。
- Kubernetes 适合成熟系统部署，学习项目第一阶段没必要强上。

## 21. 第一阶段最终目标

第一阶段完成后，应达到以下效果：

- Nacos 正常启动
- Gateway 正常转发请求
- User 服务注册到 Nacos
- Article 服务注册到 Nacos
- 用户可以登录并获得 JWT
- Gateway 可以校验 JWT
- 可以查询文章列表
- 可以查询文章详情
- Redis 能缓存 token 或文章数据
- RabbitMQ 能处理至少一个异步任务
- Knife4j 能查看接口文档
- 项目可通过 IntelliJ 本地运行
- README 能说明本地启动步骤

第一阶段不追求功能多，而是要求链路完整、结构清晰、后续可扩展。
