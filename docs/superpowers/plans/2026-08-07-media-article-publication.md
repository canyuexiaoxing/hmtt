# 自媒体稿件与公开文章发布实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax for tracking.

**目标：** 建立作者稿件、人工审核与公开文章的可测试发布链路。

**架构：** `hmtt-media` 持有草稿和审核状态，并在审批事务中写入 Outbox 事件；`hmtt-article` 持有只读公开文章。Outbox 投递器通过 `hmtt.article.published` 事件异步创建公开文章，并用来源稿件唯一索引保证幂等。

**技术栈：** Java 17、Spring Boot 3.5、MySQL 8.4、Flyway、MyBatis-Plus、Nacos、RabbitMQ、JUnit 5。

## 全局约束

- 数据库结构只能由 Flyway 迁移管理。
- 草稿和公开文章禁止跨库直连。
- 未审核通过的稿件不得被公开查询。
- 事件消费者必须按 `source_media_article_id` 幂等。
- 审核状态变更与待发布事件必须在同一个本地事务中提交，禁止直接在业务事务中调用 RabbitMQ 发送。
- 仅 `GET /api/v1/articles/**` 可匿名访问；网关必须以路径模式精确匹配，绝不能放开稿件或审核写接口。
- AI 审核不在本期实现，只保留可扩展审核结果。

---

### 任务 1：创建自媒体模块与 Flyway 基础设施

**Files:**
- Create: `hmtt-media/pom.xml`, `hmtt-media/src/main/java/com/hmtt/media/MediaApplication.java`
- Modify: root `pom.xml`, `docker/mysql/init/01-init-databases.sql`, `docker/mysql/README.md`
- Create: `docs/nacos/dev/hmtt-media.yaml`, `hmtt-media/src/main/resources/db/migration/V1__create_media_tables.sql`

- [ ] Add `hmtt-media` to root modules and use the same Spring Boot, Nacos, JDBC, Flyway, MyBatis-Plus, MySQL and RabbitMQ dependency pattern as `hmtt-user`.
- [ ] Add `hmtt_media` database and least-privilege `hmtt` grant to Docker initialization documentation and SQL.
- [ ] Write a failing context test asserting `MediaApplication` starts with Nacos disabled and Flyway migration resources are present.
- [ ] Implement `media_article`, `media_sensitive_word`, `media_audit_record` and `media_outbox_event` Flyway tables with state, owner and lookup indexes.
- [ ] Add Nacos mirror configuration for MySQL, Redis, Flyway and RabbitMQ; start once and verify `flyway_schema_history` contains V1.

### 任务 2：创建公开文章表与阅读服务基础

**Files:**
- Modify: `hmtt-article/pom.xml`
- Create: `hmtt-article/src/main/java/com/hmtt/article/ArticleApplication.java`
- Create: `hmtt-article/src/main/resources/db/migration/V1__create_article_tables.sql`
- Create: `docs/nacos/dev/hmtt-article.yaml`

- [ ] Write a failing context test for article startup with Nacos disabled.
- [ ] Add JDBC, Flyway, MyBatis-Plus, MySQL and RabbitMQ dependencies.
- [ ] Create `article_channel` and `article_info`; add a unique `source_media_article_id` index and list/detail indexes.
- [ ] Seed only stable initial channels through V1 and verify Flyway history in `hmtt_article`.

### 任务 3：实现草稿与审核状态机

**Files:**
- Create: media entities, mapper, command DTOs, `MediaArticleService`, rule/sensitive-word auditors and controller tests.

- [ ] Write failing service tests for author-only edit, DRAFT to PENDING, rejected re-edit and PENDING edit rejection.
- [ ] Implement optimistic-lock state transitions and audit records.
- [ ] Implement title/body/contact/link rules plus enabled sensitive-word matching, returning structured reject reasons.
- [ ] Add internal manual approve/reject commands; verify a rejected draft can be corrected and resubmitted.

### 任务 4：发布和消费文章事件

**Files:**
- Create: shared publication event contract in `hmtt-model`, media publisher, article consumer and consumer tests.

- [ ] Write a failing consumer test for duplicate publication event delivery.
- [ ] 在审批事务中写入 Outbox 事件；由独立投递器确认发送 `hmtt.article.published` 后更新投递状态。
- [ ] Consume idempotently into `article_info` using the source draft unique key.
- [ ] Verify approved content is publicly listable, while DRAFT/PENDING/REJECTED content is not.

### 任务 5：验证与文档

- [ ] 扩展网关公开路径匹配，严格只放行 `GET /api/v1/articles/**`；为匿名读取和未登录写入请求分别添加测试。
- [ ] Add HTTP Client requests for draft, submit, manual approve and public list/detail.
- [ ] Run module tests, then full `mvn test` with required local key variables.
- [ ] Run local Docker MySQL/RabbitMQ/Nacos integration: create draft -> submit -> approve -> event -> public article.
- [ ] Document state transitions, database ownership and local verification in `docs/development/article-publication-flow.md`.
