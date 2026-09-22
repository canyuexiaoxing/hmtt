# 文章阅读量与详情缓存设计

## 1. 背景

`hmtt-article` 已提供公开文章分页列表和详情接口。当前每次读取详情都访问 MySQL，文章也没有阅读量字段。随着访问量增长，热点文章会反复读取相同正文；如果每次阅读都直接更新 MySQL，同一文章行还会产生频繁写入和锁竞争。

本设计为公开文章读取链路增加两项能力：

- 使用 Redis 缓存已发布文章详情，降低热点正文对 MySQL 的读取压力。
- 按 PV 统计阅读量，使用 Redis 实时累加并定时同步到 MySQL。

## 2. 目标

1. 公开文章详情优先从 Redis 读取，Redis 异常时仍可降级到 MySQL。
2. 每次成功打开公开文章详情记为一次 PV，同一用户重复打开重复计数，匿名访问也参与统计。
3. 阅读请求不直接更新 MySQL，避免热点文章产生高频行更新。
4. 阅读量最终同步到 MySQL；任务重复执行、多个实例并发执行时不能重复累计或把新值覆盖为旧值。
5. Redis 故障不能阻止文章正常阅读；阅读量允许在极端故障下出现少量误差。
6. 自动化测试使用独立数据库，不污染开发和手动联调数据。

## 3. 非目标

本期不实现以下能力：

- UV、按用户或设备去重、阅读时长和机器人识别。
- 分页列表缓存、热点榜单和个性化推荐。
- Redis Cluster、计数分桶和跨机房容灾。
- 使用 RabbitMQ 为每次阅读发送消息。
- 文章修改、下架以及由此产生的主动缓存失效流程。
- 完全不丢失的精确统计和跨 Redis、MySQL 的分布式事务。

## 4. 一致性选择

阅读量属于统计数据，不是余额、库存等强一致数据。本期采用最终一致：

- Redis 保存实时总阅读量。
- MySQL 保存最近一次成功同步的持久化总阅读量。
- 详情返回 Redis 中的实时值。
- 列表返回 MySQL 中的持久化值，通常比详情最多延迟一个同步周期。
- Redis 整体故障或数据丢失时，尚未同步的少量 PV 可以丢失，文章读取功能必须继续可用。

## 5. 数据模型

通过新的 Flyway 迁移脚本为 `article_info` 增加字段，不能修改已经执行的 `V1`：

```sql
ALTER TABLE article_info
    ADD COLUMN read_count BIGINT NOT NULL DEFAULT 0
        COMMENT '累计阅读次数'
        AFTER publish_time;
```

迁移文件命名为：

```text
V2__add_article_read_count.sql
```

`read_count` 只允许非负数。MySQL 是阅读量的持久化基线，Redis 计数 Key 不存在时以该字段初始化。

## 6. Redis 数据设计

| Key | Type | TTL | Purpose |
| --- | --- | --- | --- |
| `hmtt:article:detail:{articleId}` | String(JSON) | 30 分钟 + 0～5 分钟随机值 | 已发布文章详情静态数据 |
| `hmtt:article:detail:empty:{articleId}` | String | 2 分钟 | 不存在或不可公开文章的空值标记 |
| `hmtt:article:detail:lock:{articleId}` | String | 10 秒 | 缓存重建互斥锁 |
| `hmtt:article:read:total:{articleId}` | String(Long) | 7 天，阅读时续期 | 实时总阅读量 |
| `hmtt:article:read:dirty` | Set | 不设置整体 TTL | 需要同步阅读量的文章 ID |

详情缓存不保存实时 `readCount`。响应时分别取得静态详情和实时计数，再组装 `ArticleDetailVO`，避免每次阅读后重建整篇文章缓存。

空值缓存使用独立 Key，避免把特殊字符串混入正常 JSON 类型。正常详情写入成功时删除对应空值标记。

## 7. 详情缓存流程

详情读取采用 Cache Aside：

```text
GET /api/v1/articles/{id}
  -> 查询正常详情缓存
  -> 命中：取得静态详情
  -> 未命中：检查空值标记
  -> 空值命中：返回 404
  -> 两者均未命中：尝试取得重建锁
       -> 取得锁：查询 MySQL，回填正常缓存或空值标记
       -> 未取得锁：短暂重试缓存；仍未命中则直接查询 MySQL
  -> 对公开文章累加 PV
  -> 合并详情和实时阅读量
  -> 返回响应
```

缓存规则：

- 只有状态为 `PUBLISHED` 的文章可以写入正常详情缓存。
- TTL 增加随机抖动，降低大量 Key 同时过期造成缓存雪崩的概率。
- 空值缓存降低随机不存在 ID 对数据库造成的缓存穿透压力。
- 重建锁降低热点 Key 过期瞬间大量请求同时查询 MySQL 的缓存击穿风险。
- 锁等待必须有短超时；拿不到锁时允许直接查询 MySQL，不能无限等待。
- 缓存内容使用 JSON 和明确的数据对象，不使用 Java 原生序列化。

当前文章发布后不可编辑，因此依靠 TTL 到期即可。后续增加修改或下架时，必须在数据库事务提交后删除详情缓存和空值标记。

## 8. 阅读量实时累加

只有成功取得 `PUBLISHED` 文章详情后才累计 PV。不存在、未发布或读取失败的文章不累计。

计数服务先读取 `hmtt:article:read:total:{articleId}`。Key 已存在时，使用 Lua 原子完成：

1. `INCR` 阅读总数。
2. 刷新计数 Key 的 7 天 TTL。
3. `SADD` 文章 ID 到 `hmtt:article:read:dirty`。
4. 返回累加后的实时总数。

Key 不存在时，计数服务先读取 MySQL 的 `read_count` 作为基线，再通过 Lua 使用“仅在不存在时初始化 + 累加”的方式处理。即使多个实例同时初始化，Redis 中也只能建立一个基线，随后每个真实请求各自增加一次。

Lua 将累加、续期和写入 dirty 集合放在一次 Redis 原子执行中，避免出现计数已经增加但文章没有进入待同步集合的半完成状态。

## 9. 定时同步流程

同步周期默认 30 秒，批量大小默认 200，均通过配置类管理。任务使用 `SSCAN` 分批扫描 dirty 集合，不能使用 `SMEMBERS` 一次加载全部成员。

每篇文章按以下步骤同步：

1. 读取 Redis 实时总阅读量，保存为本轮快照 `snapshot`。
2. 执行幂等 SQL：

```sql
UPDATE article_info
SET read_count = GREATEST(read_count, #{snapshot})
WHERE id = #{articleId};
```

3. MySQL 更新成功后，通过 Lua 比较 Redis 当前值和 `snapshot`：
   - 相等：说明同步期间没有新阅读，执行 `SREM` 移出 dirty 集合。
   - 不相等：说明出现新阅读，保留 dirty 标记，下一轮继续同步。
4. MySQL 更新失败时保留 dirty 标记并记录错误日志，等待下一轮重试。
5. dirty 成员存在但计数 Key 已不存在时，移除无效成员并记录告警。

`GREATEST` 同步的是总数而不是增量，具有以下性质：

- 同一快照重复执行不会重复增加。
- 较旧任务晚于较新任务执行时不会把阅读量写小。
- 多个 `hmtt-article` 实例同时执行定时任务仍能得到单调不减的结果。
- 服务在 MySQL 提交后、清理 dirty 标记前宕机时，下一次重复同步仍然安全。

本设计不要求为同步任务增加全局分布式锁。允许多个实例做少量重复工作，以幂等更新换取更简单的故障恢复行为。

## 10. API 变化

详情响应 `ArticleDetailVO` 增加：

```json
{
  "readCount": 121
}
```

该值来自 Redis 实时总数；Redis 累加失败时退化为当前可取得的持久化值。

列表摘要 `ArticleSummaryVO` 也增加 `readCount`，直接使用 MySQL 已同步值，不为每页文章逐个查询 Redis，避免列表接口产生 N+1 次 Redis 请求。列表阅读量允许最多延迟一个同步周期。

现有路径、分页参数、鉴权策略和统一 `Result` 格式保持不变。

## 11. 组件边界

| Component | Responsibility |
| --- | --- |
| `ArticleReadServiceImpl` | 编排公开文章查询、缓存读取和响应组装 |
| `ArticleDetailCacheService` | 详情缓存、空值缓存、TTL 抖动和缓存重建锁 |
| `ArticleReadCountService` | 计数初始化、Lua 原子累加和 dirty 标记 |
| `ArticleReadCountSyncJob` | 定时扫描并同步 MySQL |
| `ArticleInfoMapper` | 读取持久化计数并执行 `GREATEST` 更新 |
| `ArticleCacheProperties` | 缓存 TTL、计数 TTL、同步周期和批量大小 |

缓存和计数逻辑不直接放入 Controller。Controller 继续只负责 HTTP 参数校验和统一响应。

## 12. 配置设计

配置前缀使用：

```yaml
hmtt:
  article:
    cache:
      detail-ttl: 30m
      detail-ttl-jitter: 5m
      empty-ttl: 2m
      rebuild-lock-ttl: 10s
    read-count:
      counter-ttl: 7d
      sync-delay: 30s
      sync-batch-size: 200
```

开发环境配置记录在 Nacos 对应 Data ID 的仓库镜像文档中。测试环境使用独立配置，不依赖 Nacos。

## 13. 异常与降级

- Redis 详情读取失败：记录告警，直接查询 MySQL。
- Redis 详情写入失败：文章正常返回，不阻断请求。
- Redis 阅读量累加失败：文章正常返回，记录告警，本次 PV 允许丢失。
- MySQL 详情查询失败：返回 HTTP `500`，不能写入空值缓存，也不能伪装成 `404`。
- 文章不存在或状态不是 `PUBLISHED`：返回 HTTP `404`，写入短期空值标记。
- 定时同步 MySQL 失败：保留 dirty 标记，下一轮重试。
- 单篇文章同步异常不能阻止同批其他文章继续处理，任务结束后汇总错误日志。

降级只捕获 Redis 基础设施异常。参数错误、JSON 模型错误和业务异常不能被统一吞掉。

## 14. 测试环境

新增独立数据库 `hmtt_article_test`，由 MySQL 初始化脚本创建并授权给项目账号。`hmtt-article` 测试配置固定连接测试库，并关闭 Nacos 配置和服务发现。

Redis 测试使用独立逻辑库，不与运行中的开发服务共用 Key。每个测试只清理自己创建的前缀或文章 ID，不能执行无范围的 `FLUSHDB`。

Flyway 在测试启动时自动创建 `article_channel`、`article_info` 并执行阅读量迁移，用于同时验证迁移脚本可以从空库完整执行。

## 15. 测试策略

### 15.1 单元与组件测试

1. 正常详情缓存命中时不查询 MySQL。
2. 缓存未命中时查询 MySQL并回填带抖动 TTL 的 JSON。
3. 不存在和非公开文章写入空值标记并返回 `404`。
4. 同一文章并发累加时，每个成功请求恰好贡献一次 PV。
5. 首次计数初始化不会在并发请求下重复覆盖。
6. 相同总数重复同步时 MySQL 不会重复增加。
7. 旧快照晚到时不能覆盖较新的 MySQL 计数。
8. 同步期间出现新阅读时保留 dirty 标记。
9. Redis 异常时详情回退 MySQL并正常返回。
10. Redis 累加异常时文章正常返回且记录日志。

### 15.2 接口测试

1. 详情响应包含实时 `readCount`。
2. 每次成功访问公开详情后阅读量增加。
3. 不存在或未发布文章不增加阅读量。
4. 列表响应包含持久化 `readCount`，且不逐篇访问 Redis。
5. 原有分页、频道筛选和匿名访问行为不回归。

### 15.3 端到端验证

```text
审核通过稿件
  -> Outbox 投递
  -> article 消费并创建公开文章
  -> 连续请求公开详情
  -> Redis 总阅读量按请求次数增长
  -> 等待同步任务
  -> MySQL read_count 更新
  -> 重复触发同步后数值不重复增加
```

## 16. 验收标准

1. 公开文章详情在缓存命中时不查询 MySQL 正文。
2. 文章详情缓存过期时不会因并发重建产生大批相同 MySQL 查询。
3. 每次成功详情访问按 PV 增加一次实时阅读量。
4. 列表显示持久化阅读量，详情显示实时阅读量，差异不超过正常同步延迟。
5. 同步任务重复执行、并发执行和故障重试时，MySQL 阅读量保持单调不减且不重复累加。
6. Redis 不可用时文章仍可读取，系统明确记录缓存和计数降级日志。
7. 自动化测试不读写开发数据库中的真实联调数据。
8. 原有文章发布、列表、详情和网关匿名访问测试全部通过。

## 17. 后续演进

当真实流量证明有必要时，再按独立需求设计：

- 单篇超级热点文章使用多个 Redis 计数桶分散热点 Key。
- 频道首页第一页和热点榜单缓存。
- Redis Cluster 与跨节点批量读取策略。
- UV、按日去重和反作弊。
- 使用 Kafka 等日志系统沉淀完整阅读行为，供推荐和数据分析消费。
