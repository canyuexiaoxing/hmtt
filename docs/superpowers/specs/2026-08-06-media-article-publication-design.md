# 自媒体稿件与公开文章发布设计

## 目标

建立作者稿件、审核与公开文章的服务边界：`hmtt-media` 管理草稿和审核流程，`hmtt-article` 只提供审核通过后的公开文章阅读数据。

## 范围

第一期实现草稿保存、提交审核、规则与敏感词检查、人工通过或驳回，以及通过 RabbitMQ 创建公开文章。

不包含 Vue 页面、图片素材、评论、点赞、搜索、推荐和 AI 审核调用。

## 服务边界

| Service | Responsibility | Database |
| --- | --- | --- |
| `hmtt-media` | 作者稿件、敏感词、审核记录、发布申请 | `hmtt_media` |
| `hmtt-article` | 频道、公开文章列表和详情 | `hmtt_article` |

`hmtt-article` 不读取或修改 `hmtt_media` 的草稿表；跨服务发布仅通过 RabbitMQ 事件完成。

## 状态模型

`media_article.status` 仅允许以下状态：

```text
DRAFT -> PENDING -> APPROVED
                 -> REJECTED -> DRAFT
```

- `DRAFT`：作者可编辑、删除或再次提交。
- `PENDING`：已提交审核，作者不可修改。
- `REJECTED`：审核驳回，作者可修改后再次提交。
- `APPROVED`：审核通过，公开文章事件已创建或正在投递。

## 数据模型

`hmtt_media`：

- `media_article`：作者 ID、标题、正文、频道 ID、状态、提交时间、审核时间、版本号和审计字段。
- `media_sensitive_word`：词语、匹配级别、启用状态、审计字段。
- `media_audit_record`：稿件 ID、审核结果、审核原因、审核人 ID、审核时间。

`hmtt_article`：

- `article_channel`：频道名称、排序、启用状态。
- `article_info`：公开文章 ID、来源稿件 ID、作者 ID、频道 ID、标题、正文、发布时间、状态和审计字段。

公开文章对 `source_media_article_id` 建唯一索引，保证 RabbitMQ 重复投递不会生成重复公开文章。

## 审核与发布

提交审核先执行：标题与正文长度、空内容、联系方式和外链数量等规则检查；再执行启用敏感词匹配。

明确违规直接记录驳回原因并进入 `REJECTED`。其余内容保持 `PENDING`，由人工审核接口决定通过或驳回。

人工通过时，`hmtt-media` 在同一个本地事务中写审核记录、更新为 `APPROVED`，并向 `media_outbox_event` 写入待投递的 `hmtt.article.published` 事件。独立投递任务只发送已提交的 Outbox 事件，RabbitMQ 确认后再将事件标记为已投递。这样即使服务在事务提交后立刻故障，事件也不会丢失。

`hmtt-article` 消费事件后按来源稿件 ID 幂等创建 `article_info`。RabbitMQ 的“至少一次投递”和消费者的唯一索引一起保证不会漏发或重复生成文章。

公开文章只允许 `GET /api/v1/articles/**` 通过网关匿名访问；稿件创建、提交、审核等写接口必须继续经过网关的 Access Token 与 Redis 会话校验。网关现有公开路径匹配能力需要扩展为支持受限的路径模式，不能通过配置把整组写接口误设为公开。

## 公开文章读取设计

### 目标与边界

公开读取由 `hmtt-article` 独立负责，客户端统一通过 `hmtt-gateway` 访问。读取接口只展示已经落入 `article_info` 且状态为 `PUBLISHED` 的正式文章，不跨库查询 `hmtt_media.media_article`，也不暴露草稿、待审核或驳回稿件。

第一期提供文章列表和文章详情，不包含个性化推荐、搜索、浏览量、评论、点赞和缓存。这些能力后续可以围绕公开文章 ID 扩展，不改变当前发布事件和文章主表的职责。

### 接口契约

| Method | Path | Purpose | Authentication |
| --- | --- | --- | --- |
| `GET` | `/api/v1/articles` | 分页读取已发布文章，可按频道筛选 | 匿名 |
| `GET` | `/api/v1/articles/{id}` | 按公开文章 ID 读取详情 | 匿名 |

列表接口接受以下查询参数：

- `page`：页码，从 `1` 开始，默认 `1`。
- `size`：每页条数，默认 `20`，范围为 `1` 到 `100`。
- `channelId`：可选频道 ID；未提供时查询全部频道。

列表响应只返回 `id`、`channelId`、`title`、正文摘要和 `publishTime`，不返回完整正文，避免列表接口传输大量内容。摘要由正文前 `120` 个字符生成，超出时追加省略号。详情响应返回 `authorId`、标题、完整正文、频道和发布时间。

### 查询与排序规则

列表查询固定增加 `status = 'PUBLISHED'` 条件；提供 `channelId` 时再增加频道条件。结果先按 `publish_time` 倒序，再按 `id` 倒序，保证发布时间相同时顺序仍然稳定。

分页由 MyBatis-Plus 的 MySQL 分页拦截器生成 `LIMIT` 查询。`size` 最大限制为 `100`，防止匿名接口一次读取过多数据。当前使用页码分页，适合第一期数据规模；当文章量和深分页压力明显增长时，再演进为基于 `publish_time + id` 的游标分页。

`article_info` 现有索引支持主要读取路径：

- `idx_article_info_channel_publish(channel_id, publish_time)`：支持按频道和发布时间查询。
- `idx_article_info_status_publish(status, publish_time)`：支持全部频道下按公开状态和发布时间查询。

### 请求链路

```text
客户端
  -> hmtt-gateway 匹配 /api/v1/articles/**
  -> 公开端点跳过 Access Token 校验
  -> lb://hmtt-article 通过 Nacos 选择实例
  -> ArticleController 校验分页参数
  -> ArticleReadService 查询 article_info
  -> 返回统一 Result 响应
```

网关只对 `GET /api/v1/articles/**` 配置匿名访问。相同路径下如果以后增加写操作，默认仍需鉴权，不能仅依据路径把所有 HTTP 方法全部放行。

### 异常处理

- `page < 1`、`size < 1` 或 `size > 100`：返回 HTTP `400`。
- 文章 ID 不存在：返回 HTTP `404`。
- 文章存在但状态不是 `PUBLISHED`：同样返回 HTTP `404`，避免向匿名调用方暴露非公开文章是否存在。
- 数据库等未预期异常：返回 HTTP `500`，服务端记录异常，响应中不暴露数据库细节。

审核通过到公开可读是异步过程。审核接口成功表示稿件和 Outbox 事件已经可靠保存，不保证公开文章立即可查；Outbox 投递和 RabbitMQ 消费完成后，文章才会出现在公开接口中。

### 测试策略

1. 列表只返回 `PUBLISHED` 文章，且正文使用摘要而不是全文。
2. 频道筛选、发布时间倒序和分页参数边界符合接口约定。
3. 详情接口能读取已发布文章，未发布或不存在的文章返回 `404`。
4. 网关允许匿名 `GET` 请求访问公开文章，其他需要身份的接口仍返回 `401`。
5. 发布事件重复消费时，`source_media_article_id` 唯一约束保证只生成一篇公开文章。
6. 端到端联调覆盖“审核通过 -> Outbox -> RabbitMQ -> article 落库 -> 匿名读取列表和详情”。

## 后续 AI 审核

后续 AI 审核实现为独立审核器，输出统一的通过、拒绝或人工复核结果与原因；不改变状态机、表结构主关系或 RabbitMQ 事件契约。

## 验收标准

1. 作者只能修改自己的 `DRAFT` 或 `REJECTED` 稿件。
2. 提交后的 `PENDING` 稿件不可修改。
3. 敏感词或规则违规会产生可追踪的驳回原因。
4. 人工审核通过仅产生一条公开文章，即使事件重复投递。
5. 未审核通过的稿件不会出现在 `hmtt-article` 的公开接口中。
6. 审核通过的数据库事务提交后，即使 RabbitMQ 暂时不可用，待发布事件仍可从 Outbox 表恢复投递。
7. 仅公开文章读取接口可匿名访问，稿件和审核接口必须鉴权。
