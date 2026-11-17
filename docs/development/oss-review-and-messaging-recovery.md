# OSS 图片审查与消息失败治理

日期：2026-11-17。原始设计见 `docs/superpowers/specs/2026-09-25-oss-rich-text-images-design.md`；主链路证据见 `oss-rich-text-images-e2e.md`。本次在已有 OSS 工作树内收尾，不修改旧 Flyway 脚本，不清空开发库、OSS 对象或业务队列。

## 问题与修复边界

独立审查发现：Outbox 测试发送缺少 authorId 的事件，临时队列和持久化业务队列绑定同一交换机与 routing key，因此会各收到一个副本。后台调度只设置 60 秒间隔也不能禁止启动扫描。生产者的 broker ACK 仅代表 RabbitMQ 接收，不代表消费者落库成功。

运行态核查：默认 vhost `/` 的 `hmtt.article.published` 队列参数为空，无 broker policy、无失败队列，队列当前已空。历史异常与测试缺陷吻合，但不能断言所有历史消息都来自该测试，也不能恢复已被拒绝且无副本的消息。

只读检查保留的 4 条开发 Outbox 记录，均为 PUBLISHED 且包含 authorId；测试库当前也未保留缺少 authorId 的 Outbox。因此没有足够历史记录逐条追溯先前失败消息，不进行猜测式补写或盲目重放。

本次复用现有 Outbox、事件 DTO、Spring AMQP、Spring Retry 和图片接口，不引入新的消息中间件。测试 vhost 与开发 vhost 共用同一容器，不增加端口。业务队列保留原有声明参数，失败消息采用应用端确认后重投至独立持久化队列，避免为了增加队列参数而删除已有队列。

图片部分处理已确认的五类问题：真实图片解析、同步流式响应的资源关闭、存储故障脱敏 503、清理后正文长度限制、图片 ID 规范化。同步转发适用于当前开发阶段；高流量阶段仍需评估有界线程、网关限流和 CDN，不以此声称已完成容量验证。

## 验收标准

消息处理职责如下。失败队列是应用端确认重投的隔离位置，不会自动无限重放。

```mermaid
flowchart TD
    A[OutboxEventScheduler 定时触发] --> B[OutboxEventPublisher 等待 broker 确认]
    B --> C[业务队列 hmtt.article.published]
    C --> D[ArticlePublishedEventConsumer 校验契约]
    D --> E[ArticlePublicationService 本地事务与幂等落库]
    E -->|事务成功| F[确认原消息]
    D -->|永久非法| G[ConfirmedArticleEventRecoverer]
    E -->|有限重试仍失败| G
    G -->|失败副本获得确认| H[失败队列 hmtt.article.published.failed]
    H --> F
    G -->|副本未确认或无法路由| I[原消息重新入队]
```

生产者 Outbox 状态 `PUBLISHED` 与消费者的业务成功是两个不同边界；前者不能代替后者。失败队列记录需由运维或开发核查，修复原因后受控重放，不能因为有幂等就反复盲目重投。

| 编号 | 触发与预期行为 |
| --- | --- |
| MQ-1 | 自动测试连接 `hmtt_test`；默认 vhost 的队列参数、消息和开发数据不因测试发送而变化 |
| MQ-2 | 测试关闭自动 Outbox 投递时不注册该调度任务；默认开发配置继续注册任务 |
| MQ-3 | 缺字段、非法 JSON、空事件在 SQL 前拒绝；旧事件仅缺格式/图片字段仍兼容 |
| MQ-4 | 暂时失败有限重试；永久非法事件不反复重试；失败消息保留原文，重投必须获 broker 确认，重投失败要求原消息重新入队 |
| MQ-5 | 坏消息后正常消息仍能处理；重复投递及重放不重复建立文章和图片关联；关联写入失败时文章事务回滚 |
| IMG-1 | 有效 JPEG/PNG/WebP 可上传；截断、伪造格式、超出资源限制的图片在入库和 OSS 上传前拒绝 |
| IMG-2 | 草稿预览和公开读图在成功、读流失败、输出失败时均关闭资源，且保持分块写出和大小上限 |
| IMG-3 | OSS 上传/预览暂时不可用返回脱敏 503，不错误归类为客户端 400 |
| HTML-1 | 清理后的规范化正文不超过 50000 字符；保存与提审规则一致，图片 ID 规范化后与阅读渲染一致 |
| E2E-1 | 修复后再次通过网关完成真实上传、投稿、审核、公开读取，旧纯文本文章仍可读 |

## 测试与进度

- 隔离与调度的初始失败测试：4 个测试中 3 个断言失败，分别证明测试 vhost 未配置、自动调度未关闭、禁用属性未阻止调度注册。
- 修复后：`OutboxTestEnvironmentTest`、`OutboxSchedulingTest`、`OutboxEventPublisherTest` 共 5 个测试通过；投递器集成测试连接 `hmtt_media_test` 与 `hmtt_test`。
- 独立 vhost 可用 `docker/rabbitmq/init-test-vhost.ps1` 重复准备。
- 其余修复和最终验证结果完成后在本文追加；当前不能把原计划中所有未执行场景标记为通过。

### 消息侧红绿验证

- 非法事件校验先出现 22 个失败；追加严格 JSON 数字与尾随内容用例后再出现 4 个失败，修复后共 27 个校验测试通过。
- 重试与恢复先出现 10 个失败，修复后 10 个通过。
- 独立 `hmtt_test` 内 4 个真实 broker 测试通过，包括恢复重投被退回后原消息再次送达并具有 redelivered 标记。
- 完整图片 JSON、重复消息幂等和图片写入失败后文章事务回滚的 4 个测试通过。
- 消息侧定向汇总：45 个测试，0 失败、0 错误、0 跳过；最终整合回归结果另记。

### 图片与接口修复结果

- 不再仅检查文件头，上传前真实解码 JPEG/PNG/WebP；补充容器完整性检查和 1600 万像素限制。新增 `com.twelvemonkeys.imageio:imageio-webp:3.15.0` 支持纯 Java WebP 解码，版本依据为[官方发布说明](https://github.com/haraldk/TwelveMonkeys/releases/tag/twelvemonkeys-3.15.0)，含 WebP 解码及内存分配保护修复。
- 草稿预览、公开读图改为同步、8 KiB 分块输出，统一覆盖读失败、写失败和关闭；避免异步任务还未开始就超时导致提前打开的流泄漏。
- HTML 保存前检查最终规范化长度，并将 `+42`、`042` 等合法正数 ID 写回为 `42`，保持发布后渲染一致。
- 上传和预览存储失败返回脱敏 503；上传阶段的日志仅包含 imageId、阶段及异常类型，FAILED 状态更新失败也有安全记录。
- 新增超限异常映射：413 使用统一 Result。初始测试证明原响应没有 code；独立 MockMvc 需明确 Accept 为 application/json，避免其 XML 转换器默认协商干扰断言。最终真实 HTTP 也已验证 413 的 code 字段。

### 整合回归结果

列表测试曾因假设全库只有本次文章而失败（预期 1，实际 5）。修复为每个用例创建独立频道、按频道验证列表，仅清理本次文章与频道，不清空已有测试数据。

交叉复审随后发现提前 EOF 未核对声明长度，已补充写出前的长度上界校验及 EOF 后的精确长度校验。两端新增空流、短流、超长流和已提交响应测试，先各出现 6 个失败，再各 13 个通过；真实 OSS 的已有正常图片也经两端读取复验通过。

最终在工作树执行全项目测试，模块报告合计 237 个测试，Failures=0、Errors=0、Skipped=0：

| 模块 | 测试数 |
| --- | --- |
| hmtt-common | 2 |
| hmtt-gateway | 19 |
| hmtt-user | 55 |
| hmtt-media | 77 |
| hmtt-article | 84 |

实际分批执行：

```powershell
$env:JAVA_TOOL_OPTIONS='-Djdk.net.unixdomain.tmpdir=E:/workp/hmsc/target/nio'
mvn -pl hmtt-user,hmtt-gateway -am test
mvn -pl hmtt-media,hmtt-article -am '-Dhmtt.article.broker-test=true' package dependency:build-classpath '-Dmdep.outputFile=target/runtime-classpath.txt' '-DincludeScope=runtime'
# 追加 413 统一响应后再完整回归媒体模块：
mvn -pl hmtt-media -am package
# 追加流长度校验后，对最终代码再次执行全项目测试：
mvn '-Dhmtt.article.broker-test=true' test
```

四个 broker 测试有显式开关，未传开关会跳过；不能把默认跳过视为已验证。消息与数据库集成测试只使用独立测试资源。对比回归前后的五张开发表数量均保持一致，默认 vhost 的原业务队列仍为空且参数未变。

### 修复后的真实 OSS 复验

2026-11-17 10:05（Asia/Shanghai）再次经网关完成有效 69 字节 PNG 上传、私有预览、富文本投稿、提审、审核、异步发布、匿名文章与图片读取；缓存读取正文保持一致，图片字节相等。再检查上传格式、MIME、空文件、超限、未知引用、外部图片与跨作者权限，均符合接口预期。

- 图片 ID：`2122511429392453634`。
- 作者稿件 ID：`2122511432471072770`。
- 公开文章 ID：`2122511434584985601`。
- 最终数据库：图片 READY/69 字节，Outbox PUBLISHED/retry_count=0，文章 PUBLISHED/RICH_HTML，图片关联为 1。
- 已有 PLAIN_TEXT 文章匿名读取通过；四个服务本轮运行日志 ERROR 数为 0。
- 默认 vhost 新增失败队列为空，原业务队列为空且 arguments 仍为空；没有向开发队列投放坏消息验证。
- 在同一环境中，最终 413 统一结构已通过真实超限请求验证。
- 最后追加长度校验后，复用了同一张已上传图片，作者预览和匿名读图再次返回 200、字节一致，不重复创建稿件或上传对象。

仍未验证前端编辑器页面、CDN、真实 OSS 网络中断、压力容量和生产集群故障。单元测试中的 JPEG/WebP 解码通过不代表已用这两种格式做真实 OSS 远程联调。失败队列当前提供保留与诊断能力，没有自动重放管理 API；历史无副本消息无法恢复。
