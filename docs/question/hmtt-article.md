# hmtt-article 面试题库

## 1. article 模块如何接收一篇审核通过的稿件？

`ArticlePublishedEventConsumer` 监听 RabbitMQ 队列，收到 JSON 后反序列化为 `ArticlePublishedEvent`，再交给 `ArticlePublicationService.publish`。服务将事件内容转换成 `article_info` 的正式公开文章。

消费者只处理发布事件，不知道 media 服务的数据库和实体结构，因此两个服务可以独立演进。

## 2. 为什么消息消费一定要做幂等？

消息系统通常至少一次投递：发送方重试、网络超时或消费者重启都可能让同一消息再次到达。若每次都直接 insert，就会出现重复文章。

当前 `article_info.source_media_article_id` 有唯一约束，`ArticleInfoMapper.insertIfAbsent` 使用 `ON DUPLICATE KEY UPDATE`。同一来源稿件再次消费时保持原记录，其他数据库错误不会被静默吞掉。

## 3. 为什么不使用 `INSERT IGNORE` 做幂等？

`INSERT IGNORE` 会把很多非重复错误也降级成警告，例如部分数据问题可能被掩盖。当前改为 `ON DUPLICATE KEY UPDATE source_media_article_id = article_info.source_media_article_id`，只把唯一键冲突按幂等处理，其他错误仍然抛出，排查更可靠。

## 4. 公开文章查询为什么只查 `PUBLISHED` 状态？

`ArticleReadServiceImpl` 的列表和详情查询都带 `status=PUBLISHED`。这是一道服务端数据边界，避免未来存在草稿、下线或删除状态时，仅靠前端隐藏而导致未公开内容被 URL 直接访问。

找不到已发布文章时抛出 `ArticleNotFoundException`，由 `GlobalExceptionHandler` 返回 404。

## 5. 列表接口为什么不直接返回全文？

列表页只需要标题、频道、发布时间和摘要。`ArticleReadServiceImpl` 截取正文前 120 个字符生成摘要，避免一页文章列表传输大量正文，降低数据库查询后的网络传输与前端渲染负担。

详情接口才返回完整正文。这是列表和详情分开 DTO 的原因。

## 6. 分页是如何实现的？

使用 MyBatis-Plus 的 `PaginationInnerInterceptor`，数据库类型配置为 MySQL。读取服务使用 `Page.of(page, size)` 查询，接口限制页码至少 1、每页大小 1 到 100，避免客户端传一个极大 size 把数据库和网络拖慢。

排序按 `publish_time` 倒序，再按 ID 倒序，保证发布时间相同时分页顺序仍然稳定。

## 7. 为什么要单独引入 `mybatis-plus-jsqlparser`？

MyBatis-Plus 的分页拦截器依赖 JSqlParser 解析和改写分页 SQL。在当前版本中该能力已经拆成独立依赖，只引入 MyBatis-Plus starter 不一定能满足分页插件运行要求。

发现缺少该依赖后，项目明确引入与 MyBatis-Plus 相同版本的 `mybatis-plus-jsqlparser`，并用 `ArticleControllerTest` 验证分页查询。

## 8. 文章公开接口如何通过网关访问？

article 服务提供 `/api/v1/articles` 列表和 `/api/v1/articles/{id}` 详情。网关配置 `hmtt-article-read` 路由，将这两个路径通过 `lb://hmtt-article` 转发；同时白名单仅放行 `GET /api/v1/articles/**`。

因此阅读不需要登录，未来的文章写操作即使路径相近，也不会因 GET 白名单而被放行。

## 9. 文章模块数据库如何初始化和演进？

`V1__create_article_tables.sql` 创建频道表和文章表，频道是固定基础数据；文章表含 `source_media_article_id` 唯一索引及频道关联。Flyway 负责启动时执行并记录版本，避免团队成员手工建表结果不同。

数据源、Flyway、RabbitMQ 等连接配置通过 Nacos 的 `hmtt-article.yaml` 管理，本地配置使用环境变量默认值支持开发启动。

## 10. 消费失败后为什么配置 `default-requeue-rejected: false`？

非法 JSON 或无法处理的事件如果无限重新入队，会导致同一坏消息不断消费、报错并占满队列。当前关闭默认重新入队，避免无限循环。

单独设为 false 也有问题：没有死信路由时，失败消息会被直接拒绝。因此现在在消费前校验契约，永久非法事件不反复重试，暂时失败最多执行 3 次；耗尽后由确认式恢复器把原文持久化到失败队列。失败副本获 broker ACK 且未被退回，才允许确认原消息；失败保留本身失败时明确要求原消息重新入队，优先避免丢失。

新增失败拓扑而不修改原队列参数，避免重声明已有队列导致 PRECONDITION_FAILED。已无副本的历史坏消息仍无法自动找回；失败队列也不自动无限重放，需要核查原因后受控处理。

## 11. 为什么公开详情不直接使用 media 稿件 ID？

公开详情查询的是 `article_info.id`，而不是 `media_article.id`。article 服务从发布事件创建自己的公开文章记录，因此它有独立主键；来源稿件 ID 只用于追踪和幂等，不是公开读接口的主键。

这样读者侧文章可以独立演进，例如未来增加转载来源、推荐统计或下线记录，而不会把作者侧稿件表变成跨服务共享数据表。联调时应先从公开列表取得公开文章 ID，再请求详情。

## 12. 为什么详情用 Redis 缓存而列表没有缓存？

热门文章的详情会被反复读取，静态正文适合用 Cache Aside 缓存，减少数据库压力。列表有频道、页码、排序等组合，缓存键和失效管理复杂；当前先保留 MySQL 分页查询。阅读量独立于静态详情缓存，每次访问仍可实时累加。

## 13. 如何处理缓存穿透、击穿和雪崩？

不存在或未发布文章用 2 分钟空值标记防穿透；重建时用带随机 token 的短锁减少击穿，释放锁时 Lua 比对 token，防止误删别人的锁。正常详情 TTL 在 30 分钟上增加 0～5 分钟抖动，避免大量 Key 同时过期。锁竞争等待有限次数，超时后直接查数据库。

## 14. 阅读量为何用 Redis 总数和 MySQL `GREATEST`？

Redis 的 Lua 脚本把递增、续期和 dirty 标记放在同一次原子操作，避免并发首次阅读覆盖新值。同步任务写入的是总数快照，而非增量；`GREATEST(read_count, 快照)` 使相同或更旧快照重复写入也不会重复增加。同步后若又产生新阅读，Lua 不清 dirty，留给下一轮。

## 15. Redis 故障时会怎样？

文章详情回源 MySQL；阅读计数返回数据库已持久化值，本次 PV 可以丢失，但不影响读文章。列表本来就读数据库，因此它与详情的数字可能短暂不同。这个取舍让阅读可用性优先于 PV 的强一致性。

## 16. 私有图片为什么要经文章服务读取？

公开正文的图片地址固定为 `/api/v1/articles/images/{imageId}`。文章服务先查询图片关联是否属于已发布文章，再从私有 OSS 取对象并流式返回；未发布图片不能通过猜 ID 读取。缓存正文只保存图片 ID 和格式，不缓存 OSS 临时签名。重复发布消息按来源稿件和 `(article_id,image_id)` 唯一键幂等写入。

## 17. Outbox 已经 PUBLISHED，为什么消费还可能失败？

Outbox 的 PUBLISHED 只表示生产者获得 RabbitMQ 接收确认，不代表文章服务已经完成数据库事务。消费者仍可能因数据库短暂不可用、消息缺字段等原因失败。我们分别处理两条边界：生产者投递失败留在 Outbox 重试，消费者失败进行分类、有限重试和确认式失败保留。

重新投递或消费成功后 ACK 丢失，都可能导致消息再次到达。因此文章按来源稿件唯一键幂等落库，图片按文章和图片 ID 唯一键去重，并用本地事务保证文章与图片关联同时成功或回滚。
