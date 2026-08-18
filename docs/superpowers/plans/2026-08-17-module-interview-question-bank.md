# 模块面试题库 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为黑马头条现有六个代码模块生成与真实实现一致的中文面试题库。

**Architecture:** 在 `docs/question/` 下按 Maven 模块建立独立 Markdown 文档。每份文档按高频面试问题组织，回答关联模块的类、配置、数据流与真实排查经历；涉及基础设施的内容归入对应的业务模块。

**Tech Stack:** Markdown、Spring Boot、Spring Cloud Alibaba、MyBatis-Plus、MySQL、Redis、RabbitMQ、Flyway、Docker Compose。

## Global Constraints

- 只覆盖当前已实现的能力，不把规划中的功能写成已完成事实。
- 每个模块优先收录 8 到 15 道高频问题。
- 每题回答为一到三段，说明设计原因和项目实践；仅在有价值时提供追问或排查记录。
- 文档语言为中文，类名、配置键、路径等技术标识保持原样。
- 基础设施内容归入实际使用该能力的模块，不额外创建基础设施题库。

---

### Task 1: 建立题库目录与基础模块题库

**Files:**
- Create: `docs/question/hmtt-common.md`
- Create: `docs/question/hmtt-model.md`

**Interfaces:**
- Consumes: `hmtt-common` 的统一响应与异常处理实现，`hmtt-model` 的跨服务模型和发布事件定义。
- Produces: 两份可独立阅读的基础模块面试题库。

- [x] **Step 1: 读取两个模块的源码、POM 与已有测试**

运行：

```powershell
rg --files hmtt-common hmtt-model
```

预期：确认公共返回体、异常、DTO 与事件模型的真实名称和职责。

- [x] **Step 2: 编写 `hmtt-common.md`**

覆盖统一返回体、异常边界、泛型、公共模块边界、单元测试与代码复用等问题。

- [x] **Step 3: 编写 `hmtt-model.md`**

覆盖跨服务模型、事件契约、为什么不互相依赖业务模块、模型演进与兼容性等问题。

- [x] **Step 4: 人工核对文档中的类名和模块边界**

运行：

```powershell
rg "Result|ArticlePublishedEvent" hmtt-common hmtt-model
```

预期：文档引用均能在对应模块中找到。

### Task 2: 编写用户与网关模块题库

**Files:**
- Create: `docs/question/hmtt-user.md`
- Create: `docs/question/hmtt-gateway.md`

**Interfaces:**
- Consumes: 用户登录、JWT、Refresh Token、Redis 会话、Nacos 注册与网关鉴权实现。
- Produces: 认证和流量入口相关面试题库。

- [x] **Step 1: 读取认证、网关过滤器、Nacos 配置与测试**

运行：

```powershell
rg --files hmtt-user hmtt-gateway docs/nacos/dev
```

预期：确认认证令牌、Redis 会话、路由和白名单的真实实现。

- [x] **Step 2: 编写 `hmtt-user.md`**

覆盖 BCrypt、JWT 签发验签、Access Token 与 Refresh Token 分工、Redis 会话、登出、密钥管理、Flyway 与真实端口排查问题。

- [x] **Step 3: 编写 `hmtt-gateway.md`**

覆盖网关职责、Nacos 服务发现、`lb://` 路由、全局过滤器、白名单、CORS、用户身份透传和路由测试。

- [x] **Step 4: 核对 API 路径、配置键和类名**

运行：

```powershell
rg "GatewayAuthenticationFilter|JwtTokenService|/api/v1/auth" hmtt-user hmtt-gateway docs/nacos/dev
```

预期：题库描述与运行配置一致。

### Task 3: 编写媒体与文章模块题库

**Files:**
- Create: `docs/question/hmtt-media.md`
- Create: `docs/question/hmtt-article.md`

**Interfaces:**
- Consumes: 草稿审核、Outbox、RabbitMQ、Flyway、文章事件消费、幂等写入与公开读取实现。
- Produces: 内容生产、异步发布和公开阅读相关面试题库。

- [x] **Step 1: 读取媒体、文章模块源码、迁移脚本和测试**

运行：

```powershell
rg --files hmtt-media hmtt-article | Sort-Object
```

预期：确认状态机、Outbox、发布事件、消费者、文章查询和分页的实际边界。

- [x] **Step 2: 编写 `hmtt-media.md`**

覆盖草稿和审核状态、敏感词规则审核、Outbox 可靠投递、消息确认、失败重试、Flyway 和 MySQL 8.4 警告等问题。

- [x] **Step 3: 编写 `hmtt-article.md`**

覆盖消费媒体发布事件、消息幂等、唯一索引、事务边界、公开文章查询、分页、网关公开路径和异常处理等问题。

- [x] **Step 4: 核对事件名称、表名与迁移脚本**

运行：

```powershell
rg "ArticlePublishedEvent|media_outbox_event|article_info|article_channel" hmtt-media hmtt-article
```

预期：题库中的事件和数据表名称可从源码或 SQL 脚本中验证。

### Task 4: 完整性检查

**Files:**
- Verify: `docs/question/*.md`

**Interfaces:**
- Consumes: 前三个任务生成的六份题库。
- Produces: 覆盖全部模块、无占位符、可用于面试复盘的文档集。

- [x] **Step 1: 检查六个文档均已生成**

运行：

```powershell
Get-ChildItem docs\question\*.md
```

预期：恰好包含六个模块题库文件。

- [x] **Step 2: 检查是否存在无效占位内容**

运行：

```powershell
rg -n "TODO|TBD|待补充|待完善" docs\question
```

预期：无匹配结果。

- [x] **Step 3: 阅读抽样并确认题目数量和长度**

运行：

```powershell
rg -n "^## " docs\question
```

预期：每份文档有 8 到 15 个问题，回答均包含实际设计或实践信息。
