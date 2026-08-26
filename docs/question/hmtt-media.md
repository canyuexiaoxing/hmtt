# hmtt-media 面试题库

## 1. 媒体模块和文章模块为什么要分开？

`hmtt-media` 管理作者侧稿件生命周期：创建草稿、编辑、提交审核、人工通过或驳回。`hmtt-article` 管理读者侧的正式公开文章。两者状态和读写压力不同，拆开后作者未通过的草稿不会混进公开文章库。

当前 media 审核通过后发布事件，而不是直接跨库写 article 表。

## 2. 稿件状态机有哪些状态？为什么需要限制状态流转？

当前有 `DRAFT`、`PENDING`、`APPROVED`、`REJECTED` 等状态。作者编辑草稿并提交，规则审核通过才进入待人工审核；审核人员才能通过或驳回。

状态限制避免“已审核通过还被作者改正文”或“同一稿件反复审核”这种业务错误。Service 中每个动作都会检查当前状态，非法流转直接抛出 `MediaArticleException`。

## 3. 规则审核目前是怎么做的？AI 审核在哪里？

`MediaContentAuditor` 根据 `media_sensitive_word` 中启用的敏感词，对标题和正文进行规则匹配。命中时不允许提交审核，并记录相应结果；这是一个可控、可解释的基础审核能力。

当前没有接入 AI 审核。后续可以把 AI 审核作为新的审核策略或异步任务接入，而不会改变草稿、待审、通过、驳回这条核心状态机。

## 4. 为什么审核记录要单独建 `media_audit_record` 表？

稿件表保存当前最终状态，审核记录表保存每一次人工审核的结果、原因、审核人和时间。两者分开后，既能快速查询稿件现状，也能追踪“谁在什么时候因为什么驳回过”。

这类审计记录对内容平台很重要，不能只靠更新稿件表的一列 `audit_reason` 覆盖历史。

## 5. 什么是 Outbox，为什么审核通过后不直接发送 RabbitMQ？

审核通过既要更新 MySQL 中的稿件状态，又要发送“文章已发布”消息。如果先改数据库再直接发消息，进程可能在两者之间宕机；如果先发消息再改库，消费者可能看到不一致状态。

当前 `MediaArticleReviewServiceImpl.approve` 在同一个数据库事务中写审核结果和 `media_outbox_event`。事务提交后，`OutboxEventPublisher` 再异步投递 RabbitMQ。这样数据库事实和待投递事件要么同时成功，要么同时回滚。

## 6. Outbox 如何避免多个实例重复同时投递同一事件？

投递器先用带状态条件的更新把事件从 `PENDING` 或过期的 `PROCESSING` 占用为 `PROCESSING`，并写入 `locked_until`。只有抢到锁的实例会发送消息。

如果实例在发送过程中崩溃，锁过期后其他实例可以重新处理。这不保证绝对只投递一次，所以消费者仍然必须做幂等。

## 7. RabbitMQ 确认机制在这里如何使用？

配置开启 `publisher-confirm-type: correlated`、`publisher-returns` 和 `mandatory`。`OutboxEventPublisher` 发送后等待 broker confirm：确认成功且没有 returned 消息，才把 Outbox 事件标记为 `PUBLISHED`。

如果确认失败、没有匹配路由或发生异常，会记录 `last_error`，增加 `retry_count`，在 `next_retry_time` 后重试；超过最大次数标记为 `FAILED`，便于人工排查。

## 8. 为什么审核更新要带 `version` 条件？

两个审核人员可能同时打开同一篇待审稿件。`updateReviewStatus` 更新时同时校验 `status=PENDING` 和旧 `version`，只有一个请求能更新成功；另一个请求会收到“稿件状态已变更”。

这是一种乐观锁思路，不需要长时间持有数据库锁，也能避免后提交的审核结果覆盖先提交的结果。

## 9. MySQL 表结构为什么使用 Flyway 管理？

media 模块的 `V1__create_media_tables.sql` 和 `V2__add_outbox_delivery_lock.sql` 按版本记录了表和字段的演进。Flyway 启动时校验脚本并在数据库记录执行历史，团队成员可以复现相同结构。

实际开发时还看到 Flyway 对 MySQL 8.4 提示“版本高于已测试版本”的警告，但迁移和测试均可执行。它是兼容性提醒，不等同于迁移失败；生产环境应结合 Flyway 官方支持矩阵做版本评估。

## 10. 作者 ID 和审核员角色为什么不能从请求 JSON 传入？

创建、修改和提交接口不接受 `authorId`；审核接口也不接受角色字段。它们只从网关重写后的 `X-User-Id`、`X-User-Role` 读取当前调用者，再交给既有状态机处理。

如果允许客户端在 JSON 中提交 `authorId` 或 `role=AUDITOR`，攻击者就能冒充其他作者修改稿件或绕过审核权限。前提是生产网络必须阻止客户端直接访问 media 服务，可信身份头只能由网关写入。

## 11. 为什么审核通过后公开文章 ID 与稿件 ID 不同？

`media_article.id` 表示作者侧稿件，`article_info.id` 表示读者侧公开文章。article 服务消费发布事件时独立生成公开文章 ID，并在 `source_media_article_id` 中记录来源稿件，既保持两个服务独立，也能用来源稿件唯一索引保证消息幂等。

本地联调中曾用稿件 ID 调公开详情而得到 404，查询后确认 Outbox 已投递、article 表已有数据，问题只是误用了两类 ID。公开详情接口必须使用 `article_info.id`。

## 12. 作者查看自己的稿件，为什么还要按 authorId 过滤？

请求路径里只有稿件 ID，不能据此认为访问者有权限读取。作者列表查询固定追加当前网关身份对应的 `authorId`，详情查询复用同一套归属校验；即使调用者角色是审核员，也不会通过作者接口看到别人的草稿和驳回原因。

列表只返回摘要字段而不带正文，详情才返回完整内容。这样既避免列表接口传输大量文本，也符合“最小数据返回”的习惯。
