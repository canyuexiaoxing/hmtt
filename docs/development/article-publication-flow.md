# 文章投稿与发布联调说明

## 1. 目的

本文记录作者投稿到公开文章可读的本地端到端链路。所有客户端请求经 `hmtt-gateway:51800` 进入，不直接请求 user、media 或 article 服务端口。

## 2. 前置条件

- Docker Desktop 已启动，Nacos、MySQL、Redis、RabbitMQ 容器正常运行。
- IntelliJ 复合运行配置 `hmtt-local` 已启动 user、gateway、media、article 四个服务。
- Nacos 使用 `dev` namespace 与 `HMTT_GROUP` group。
- IntelliJ HTTP Client 选择 `dev` 环境；账号密码只配置在 `http-client.private.env.json`。

## 3. 请求顺序

请求文件为 [media-publication.http](../../http/media-publication.http)。

```text
作者登录
  -> 创建 DRAFT 稿件
  -> 提交审核，变为 PENDING
  -> 审核员登录
  -> 审核通过，变为 APPROVED 且写入 Outbox
  -> Outbox 投递 RabbitMQ
  -> article 消费事件并创建 PUBLISHED 公开文章
  -> 匿名读取公开列表与详情
```

作者接口只携带 `Authorization: Bearer <Access Token>`，不接受 `authorId`。网关校验 JWT、Redis 会话和用户当前角色后，才写入内部可信身份头。审核接口只有 `AUDITOR` 角色可调用。

## 4. ID 边界

`media_article.id` 是作者稿件 ID；article 消费发布事件后会生成新的 `article_info.id`，它才是公开详情接口 `/api/v1/articles/{id}` 使用的 ID。

两者不能混用。`article_info.source_media_article_id` 保存来源稿件 ID，用于消费幂等，但当前公开详情接口只接受公开文章 ID。

## 5. 本次本地验证记录

验证时间：2026-08-25 01:17（Asia/Shanghai）。

| 验证点 | 结果 |
| --- | --- |
| 作者创建稿件 | 成功，稿件状态为 `DRAFT` |
| 作者提交审核 | 成功 |
| 审核员通过 | 成功 |
| Outbox | 事件状态为 `PUBLISHED`，`retry_count=0` |
| article 消费 | 成功创建公开文章 |
| 匿名详情读取 | 成功返回 `PUBLISHED` 文章 |

验证中不记录密码、Access Token、Refresh Token、Cookie 或私钥。

## 6. 排查要点

- `ECONNREFUSED 127.0.0.1:51800`：网关未启动或未监听，先检查 `hmtt-local` 的 gateway 控制台。
- `Access Token 无效或已过期`：Access Token 有效期为 30 分钟；调用 `/api/v1/auth/refresh` 换取新 Token，Apifox/浏览器需要携带已保存的 Refresh Cookie。
- 审核通过后立即读取返回 404：Outbox 与 RabbitMQ 消费是异步过程，稍后从公开列表读取，并使用公开文章 ID 查询详情。
- Outbox 长期为 `PENDING` 或 `FAILED`：检查 media 服务日志、RabbitMQ 连接和 `media_outbox_event.last_error`。
- Outbox 已 `PUBLISHED` 但 article 没有数据：检查 article 服务的 RabbitMQ 消费日志和 `article_info` 表。

## 7. 补充端到端验收记录

验证时间：2026-08-25（Asia/Shanghai）。以下请求均通过网关执行，数据库查询仅用于核对服务间的异步状态。

| 验证项 | 预期结果 | 实际结果 |
| --- | --- | --- |
| 未登录创建稿件 | 网关返回 HTTP `401` | 通过 |
| 人工驳回 | 稿件变为 `REJECTED` 并保存驳回原因 | 通过 |
| 驳回后修改、重新提交、审核通过 | 状态机允许 `REJECTED -> PENDING -> APPROVED` | 通过 |
| 规则审核 | 正文出现手机号时自动变为 `REJECTED`，记录“正文不能包含联系方式” | 通过 |
| 普通用户审核 | 返回 HTTP `403` | 通过 |
| Refresh Token | Refresh Cookie 可换取新的 Access Token | 通过 |
| 退出登录 | 删除 Redis 会话后，刚签发的旧 Access Token 被网关返回 HTTP `401` | 通过 |
| RabbitMQ 重复投递 | 同一来源稿件在 `article_info` 中始终只有一条公开文章 | 通过 |

重复消息验证方式：将已发布稿件对应的同一条 Outbox payload 再投递到 `hmtt.article.events` 交换机，路由键为 `article.published`。投递前后按 `source_media_article_id` 查询 `article_info`，记录数均为 `1`。

## 8. 阅读量与详情缓存联调

公开详情使用 Cache Aside 缓存已发布文章静态字段，正常缓存 Key 为 `hmtt:article:detail:{id}`，空值标记为 `hmtt:article:detail:empty:{id}`，重建锁为 `hmtt:article:detail:lock:{id}`。详情有效期 30～35 分钟，空值 2 分钟，锁 10 秒。Redis 故障时回源 MySQL，不阻断阅读。

每次成功读取详情后，用 Redis `hmtt:article:read:total:{id}` 累加一次 PV，并将文章 ID 加入 `hmtt:article:read:dirty`。总数 Key 每次阅读续期 7 天。默认每 30 秒最多同步 200 篇文章，MySQL 用 `GREATEST(read_count, 快照)` 避免重复任务增加计数；只有快照同步后总数未变化才清除 dirty 成员。

在网关连续请求两次 `GET /api/v1/articles/{publicArticleId}`，第二次响应的 `readCount` 应比第一次多 1。列表 `GET /api/v1/articles?page=1&size=20` 读取 MySQL 持久化值，可能暂时落后；约 30 秒后查看 `article_info.read_count` 确认同步。自动化测试使用 `hmtt_article_test` 和 Redis DB 2，不清空开发库。

本地验证记录（2026-09-23）：文章服务启动后，两次直接 HTTP 读取同一已有文章得到 `readCount=1、2`；经网关再读两次得到 `3、4`，列表正常返回 2 篇文章。等待同步周期后，MySQL 该文章 `read_count=4`。本次读取会真实增加这篇文章的 PV，没有删除或重建开发数据。Redis 断连降级和并发首次阅读由自动化测试覆盖，未停止共享 Redis 容器进行破坏性联调。
