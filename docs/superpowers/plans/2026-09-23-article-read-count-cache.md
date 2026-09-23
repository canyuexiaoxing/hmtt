# Article Read Count And Detail Cache Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为公开文章详情增加 Redis 缓存和实时 PV 计数，并将阅读总数幂等地定时同步到 MySQL。

**Architecture:** `hmtt-article` 使用 Cache Aside 缓存已发布文章静态详情，使用 Redis String 保存实时总阅读量、Redis Set 保存待同步文章 ID。定时任务分批扫描 dirty 集合，通过 `GREATEST` 将总数幂等写入 MySQL；Redis 故障时详情降级到 MySQL，阅读计数允许少量丢失。

**Tech Stack:** Java 17、Spring Boot 3.5、Spring Data Redis、MyBatis-Plus 3.5.12、MySQL 8.4、Flyway、JUnit 5、Mockito、AssertJ

**Spec:** `docs/superpowers/specs/2026-09-22-article-read-count-cache-design.md`

## Global Constraints

- 直接在当前 `main` 分支实施，不创建新 worktree；每个任务保持独立提交。
- 已执行的 `V1__create_article_tables.sql` 不得修改，字段变更必须使用 `V2__add_article_read_count.sql`。
- 详情缓存 TTL 为 30 分钟加 0～5 分钟随机抖动，空值 TTL 为 2 分钟，重建锁 TTL 为 10 秒。
- 阅读计数 Key TTL 为 7 天并在每次阅读时续期；同步周期默认 30 秒，单批最多 200 篇文章。
- 阅读口径为 PV；同一调用方重复打开文章重复计数，匿名访问也计数。
- 不为每次阅读发送 RabbitMQ 消息，不缓存分页列表，不实现 UV 或计数分桶。
- Redis 异常不能阻断文章读取；未同步 PV 可以少量丢失。
- 自动化测试只连接 `hmtt_article_test` 和独立 Redis 逻辑库，不清理开发库或执行无范围 `FLUSHDB`。
- 新增类和公开方法使用简短中文注释，日志不得输出文章正文或基础设施密码。

## Review Focus

- Redis 中的详情 JSON 损坏时，应删除坏缓存并回源 MySQL，不能直接返回 `500` 或把坏内容继续缓存。
- Redis 整体不可用时，已发布文章仍应从 MySQL 返回，阅读量退化为持久化值。
- 多请求同时遇到计数 Key 不存在时，每个成功请求只能贡献一次 PV，不能互相覆盖初始化基线。
- 同步快照写入 MySQL 后如果出现新阅读，清理脚本必须保留 dirty 成员供下一轮处理。
- dirty 成员存在但计数 Key 已过期时，任务应清除孤立成员并继续处理同批其他文章。

---

### Task 1: 独立测试环境与阅读量迁移

**Files:**
- Create: `hmtt-article/src/test/resources/application.yml`
- Create: `hmtt-article/src/main/resources/db/migration/V2__add_article_read_count.sql`
- Modify: `docker/mysql/init/01-init-databases.sql`
- Modify: `docker/mysql/README.md`
- Modify: `docs/db/README.md`
- Modify: `hmtt-article/src/test/java/com/hmtt/article/ArticleApplicationContextTest.java`
- Modify: `hmtt-article/src/test/java/com/hmtt/article/controller/ArticleControllerTest.java`
- Modify: `hmtt-article/src/test/java/com/hmtt/article/consumer/ArticlePublishedEventConsumerTest.java`

**Interfaces:**
- Consumes: 本地 MySQL `localhost:3306`、Redis `localhost:6379`、RabbitMQ `localhost:5672`。
- Produces: 空库可执行的 Flyway V1+V2、`hmtt_article_test` 测试数据源和 Redis DB 2 测试配置。

- [ ] **Step 1: 写测试库与迁移失败断言**

将 `ArticleApplicationContextTest` 的测试改为同时验证数据库名称、V1/V2 和 `read_count`：

```java
@Test
void shouldUseDedicatedDatabaseAndApplyAllFlywayMigrations() {
    String database = jdbcTemplate.queryForObject("SELECT DATABASE()", String.class);
    Integer migrationCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM flyway_schema_history WHERE version IN ('1', '2') AND success = 1",
            Integer.class
    );
    Integer readCountColumn = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM information_schema.columns
            WHERE table_schema = DATABASE()
              AND table_name = 'article_info'
              AND column_name = 'read_count'
            """,
            Integer.class
    );

    assertThat(database).isEqualTo("hmtt_article_test");
    assertThat(migrationCount).isEqualTo(2);
    assertThat(readCountColumn).isEqualTo(1);
}
```

删除三个文章模块 Spring 测试类中的内联 datasource/Nacos/RabbitMQ properties，使其统一读取测试配置。

- [ ] **Step 2: 运行测试并确认失败**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleApplicationContextTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: FAIL，原因是 `hmtt_article_test` 尚不存在、测试配置尚未建立或 V2 尚未提供。

- [ ] **Step 3: 建立测试环境和迁移**

新增测试配置：

```yaml
spring:
  profiles:
    active: test
  cloud:
    nacos:
      config:
        enabled: false
      discovery:
        enabled: false
  datasource:
    url: jdbc:mysql://localhost:3306/hmtt_article_test?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true
    username: hmtt
    password: hmtt123456
  data:
    redis:
      host: localhost
      port: 6379
      password: hmtt123456
      database: 2
  flyway:
    enabled: true
  rabbitmq:
    host: localhost
    port: 5672
    username: hmtt
    password: hmtt123456

hmtt:
  article:
    read-count:
      sync-delay: 1h
```

V2 内容：

```sql
ALTER TABLE article_info
    ADD COLUMN read_count BIGINT NOT NULL DEFAULT 0
        COMMENT '累计阅读次数'
        AFTER publish_time;
```

在 MySQL 初始化脚本中创建并授权：

```sql
CREATE DATABASE IF NOT EXISTS hmtt_article_test
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

GRANT ALL PRIVILEGES ON hmtt_article_test.* TO 'hmtt'@'%';
```

对已经初始化的本地容器执行一次：

```powershell
docker exec hmtt-mysql mysql -uroot -proot123456 -e "CREATE DATABASE IF NOT EXISTS hmtt_article_test DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; GRANT ALL PRIVILEGES ON hmtt_article_test.* TO 'hmtt'@'%'; FLUSH PRIVILEGES;"
```

- [ ] **Step 4: 运行测试并确认通过**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleApplicationContextTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: PASS，日志显示连接 `hmtt_article_test`，Flyway 成功执行 V1 和 V2。

- [ ] **Step 5: 提交**

```powershell
git add docker/mysql/init/01-init-databases.sql docker/mysql/README.md docs/db/README.md hmtt-article/src/main/resources/db/migration/V2__add_article_read_count.sql hmtt-article/src/test/resources/application.yml hmtt-article/src/test/java/com/hmtt/article/ArticleApplicationContextTest.java hmtt-article/src/test/java/com/hmtt/article/controller/ArticleControllerTest.java hmtt-article/src/test/java/com/hmtt/article/consumer/ArticlePublishedEventConsumerTest.java
git commit -m "test: isolate article database and add read count migration"
```

### Task 2: 持久化阅读量与 API 契约

**Files:**
- Modify: `hmtt-article/src/main/java/com/hmtt/article/domain/entity/ArticleInfo.java`
- Modify: `hmtt-article/src/main/java/com/hmtt/article/domain/vo/ArticleDetailVO.java`
- Modify: `hmtt-article/src/main/java/com/hmtt/article/domain/vo/ArticleSummaryVO.java`
- Modify: `hmtt-article/src/main/java/com/hmtt/article/mapper/ArticleInfoMapper.java`
- Modify: `hmtt-article/src/main/java/com/hmtt/article/service/ArticleReadServiceImpl.java`
- Modify: `hmtt-article/src/test/java/com/hmtt/article/controller/ArticleControllerTest.java`
- Create: `hmtt-article/src/test/java/com/hmtt/article/mapper/ArticleInfoMapperTest.java`

**Interfaces:**
- Consumes: `article_info.read_count BIGINT NOT NULL DEFAULT 0`。
- Produces: `ArticleInfo.getReadCount()`、VO 的 `long readCount`、`ArticleInfoMapper.updateReadCountMax(Long articleId, long readCount)`。

- [ ] **Step 1: 写 API 和 Mapper 失败测试**

在 Controller 测试持久化 `readCount=25`，断言列表和详情响应：

```java
.andExpect(jsonPath("$.data.records[0].readCount").value(25));
```

```java
.andExpect(jsonPath("$.data.readCount").value(25));
```

新增 Mapper 测试，验证旧快照不会覆盖新值：

```java
@Test
void shouldKeepGreatestReadCountWhenSnapshotIsRepeatedOrOlder() {
    ArticleInfo article = persistArticle(100L);

    articleInfoMapper.updateReadCountMax(article.getId(), 120L);
    articleInfoMapper.updateReadCountMax(article.getId(), 120L);
    articleInfoMapper.updateReadCountMax(article.getId(), 110L);

    assertThat(articleInfoMapper.selectById(article.getId()).getReadCount()).isEqualTo(120L);
}
```

- [ ] **Step 2: 运行测试并确认失败**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleControllerTest,ArticleInfoMapperTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: FAIL，因为实体、VO 和 Mapper 方法尚不存在。

- [ ] **Step 3: 实现字段和幂等更新**

实体新增：

```java
private Long readCount;

/** 获取累计阅读次数。 */
public Long getReadCount() { return readCount; }

/** 设置累计阅读次数。 */
public void setReadCount(Long readCount) { this.readCount = readCount; }
```

两个 VO 在 `publishTime` 后增加：

```java
long readCount
```

Mapper 新增：

```java
@Update("""
        UPDATE article_info
        SET read_count = GREATEST(read_count, #{readCount})
        WHERE id = #{articleId}
        """)
int updateReadCountMax(@Param("articleId") Long articleId,
                       @Param("readCount") long readCount);

@Select("SELECT read_count FROM article_info WHERE id = #{articleId}")
Long selectReadCountById(@Param("articleId") Long articleId);
```

此任务暂时让 `ArticleReadServiceImpl` 直接使用实体中的持久化值组装列表和详情，空值按 `0L` 处理。

- [ ] **Step 4: 运行测试并确认通过**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleControllerTest,ArticleInfoMapperTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: PASS。

- [ ] **Step 5: 提交**

```powershell
git add hmtt-article/src/main/java/com/hmtt/article/domain/entity/ArticleInfo.java hmtt-article/src/main/java/com/hmtt/article/domain/vo/ArticleDetailVO.java hmtt-article/src/main/java/com/hmtt/article/domain/vo/ArticleSummaryVO.java hmtt-article/src/main/java/com/hmtt/article/mapper/ArticleInfoMapper.java hmtt-article/src/main/java/com/hmtt/article/service/ArticleReadServiceImpl.java hmtt-article/src/test/java/com/hmtt/article/controller/ArticleControllerTest.java hmtt-article/src/test/java/com/hmtt/article/mapper/ArticleInfoMapperTest.java
git commit -m "feat: expose persisted article read count"
```

### Task 3: Redis 依赖与运行参数

**Files:**
- Modify: `hmtt-article/pom.xml`
- Modify: `hmtt-article/src/main/java/com/hmtt/article/ArticleApplication.java`
- Create: `hmtt-article/src/main/java/com/hmtt/article/config/ArticleCacheProperties.java`
- Create: `hmtt-article/src/main/java/com/hmtt/article/config/ArticleCacheConfiguration.java`
- Create: `hmtt-article/src/test/java/com/hmtt/article/config/ArticleCachePropertiesTest.java`
- Modify: `docs/nacos/dev/hmtt-article.yaml`

**Interfaces:**
- Consumes: Spring Boot 的 Redis 自动配置和 `Duration` 配置绑定。
- Produces: `ArticleCacheProperties`，供缓存、计数和同步任务使用；启用调度能力。

- [ ] **Step 1: 写配置绑定失败测试**

使用 `ApplicationContextRunner` 加载以下属性并断言：

```java
new ApplicationContextRunner()
        .withUserConfiguration(ArticleCacheConfiguration.class)
        .withPropertyValues(
                "hmtt.article.cache.detail-ttl=30m",
                "hmtt.article.cache.detail-ttl-jitter=5m",
                "hmtt.article.cache.empty-ttl=2m",
                "hmtt.article.cache.rebuild-lock-ttl=10s",
                "hmtt.article.read-count.counter-ttl=7d",
                "hmtt.article.read-count.sync-delay=30s",
                "hmtt.article.read-count.sync-batch-size=200"
        )
        .run(context -> {
            ArticleCacheProperties properties = context.getBean(ArticleCacheProperties.class);
            assertThat(properties.getCache().getDetailTtl()).isEqualTo(Duration.ofMinutes(30));
            assertThat(properties.getReadCount().getSyncBatchSize()).isEqualTo(200);
        });
```

- [ ] **Step 2: 运行测试并确认失败**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleCachePropertiesTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: FAIL，因为配置类尚不存在。

- [ ] **Step 3: 实现依赖和配置类**

`pom.xml` 增加：

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>
```

`ArticleCacheProperties` 使用前缀：

```java
@ConfigurationProperties(prefix = "hmtt.article")
public class ArticleCacheProperties {
    private final Cache cache = new Cache();
    private final ReadCount readCount = new ReadCount();

    public Cache getCache() { return cache; }
    public ReadCount getReadCount() { return readCount; }
}
```

`Cache` 和 `ReadCount` 的默认字段为：

```java
public static class Cache {
    private Duration detailTtl = Duration.ofMinutes(30);
    private Duration detailTtlJitter = Duration.ofMinutes(5);
    private Duration emptyTtl = Duration.ofMinutes(2);
    private Duration rebuildLockTtl = Duration.ofSeconds(10);
}

public static class ReadCount {
    private Duration counterTtl = Duration.ofDays(7);
    private Duration syncDelay = Duration.ofSeconds(30);
    private int syncBatchSize = 200;
}
```

两个嵌套类为全部字段提供 getter/setter。配置类使用：

```java
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ArticleCacheProperties.class)
public class ArticleCacheConfiguration {
}
```

在 `ArticleApplication` 增加 `@EnableScheduling`。在 Nacos 仓库镜像中加入：

```yaml
spring:
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6379}
      password: ${REDIS_PASSWORD:hmtt123456}
      database: 0
      timeout: 3s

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

- [ ] **Step 4: 运行测试并确认通过**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleCachePropertiesTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: PASS。

- [ ] **Step 5: 提交**

```powershell
git add hmtt-article/pom.xml hmtt-article/src/main/java/com/hmtt/article/ArticleApplication.java hmtt-article/src/main/java/com/hmtt/article/config/ArticleCacheProperties.java hmtt-article/src/main/java/com/hmtt/article/config/ArticleCacheConfiguration.java hmtt-article/src/test/java/com/hmtt/article/config/ArticleCachePropertiesTest.java docs/nacos/dev/hmtt-article.yaml
git commit -m "feat: configure article cache and read count runtime"
```

### Task 4: 文章详情 Cache Aside

**Files:**
- Create: `hmtt-article/src/main/java/com/hmtt/article/domain/cache/CachedArticleDetail.java`
- Create: `hmtt-article/src/main/java/com/hmtt/article/service/ArticleDetailCacheService.java`
- Create: `hmtt-article/src/test/java/com/hmtt/article/service/ArticleDetailCacheServiceTest.java`

**Interfaces:**
- Consumes: `ArticleInfoMapper`、`StringRedisTemplate`、`ObjectMapper`、`ArticleCacheProperties`。
- Produces: `CachedArticleDetail ArticleDetailCacheService.getPublishedDetail(Long articleId)`。

- [ ] **Step 1: 写缓存命中、回源和降级失败测试**

覆盖以下明确行为：

```java
@Test
void shouldReturnCachedDetailWithoutQueryingDatabase() {
    when(valueOperations.get("hmtt:article:detail:1001")).thenReturn(validJson());

    CachedArticleDetail result = service.getPublishedDetail(1001L);

    assertThat(result.id()).isEqualTo(1001L);
    verifyNoInteractions(articleInfoMapper);
}
```

```java
@Test
void shouldDeleteCorruptJsonAndReloadFromDatabase() {
    when(valueOperations.get("hmtt:article:detail:1001")).thenReturn("{broken");
    when(articleInfoMapper.selectOne(any())).thenReturn(publishedArticle());

    CachedArticleDetail result = service.getPublishedDetail(1001L);

    assertThat(result.title()).isEqualTo("缓存回源文章");
    verify(stringRedisTemplate).delete("hmtt:article:detail:1001");
}
```

```java
@Test
void shouldReadDatabaseWhenRedisIsUnavailable() {
    when(valueOperations.get(anyString())).thenThrow(new RedisConnectionFailureException("offline"));
    when(articleInfoMapper.selectOne(any())).thenReturn(publishedArticle());

    assertThat(service.getPublishedDetail(1001L).id()).isEqualTo(1001L);
}
```

另测空值标记返回 `ArticleNotFoundException`、正常回源写入随机 TTL、锁释放只能删除自己的 token。

- [ ] **Step 2: 运行测试并确认失败**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleDetailCacheServiceTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: FAIL，因为缓存对象和服务尚不存在。

- [ ] **Step 3: 实现 Cache Aside 服务**

缓存对象固定为：

```java
public record CachedArticleDetail(
        Long id,
        Long authorId,
        Long channelId,
        String title,
        String content,
        LocalDateTime publishTime
) {
}
```

公开方法：

```java
public CachedArticleDetail getPublishedDetail(Long articleId)
```

实现正常 Key、空值 Key、UUID 锁 token 和随机 TTL：

```java
long jitterSeconds = properties.getCache().getDetailTtlJitter().toSeconds();
long randomSeconds = ThreadLocalRandom.current().nextLong(jitterSeconds + 1);
Duration ttl = properties.getCache().getDetailTtl().plusSeconds(randomSeconds);
```

锁使用 `setIfAbsent(lockKey, token, lockTtl)`；释放锁必须通过以下 Lua 校验 token，不能直接 `DELETE`：

```lua
if redis.call('GET', KEYS[1]) == ARGV[1] then
    return redis.call('DEL', KEYS[1])
end
return 0
```

未取得锁时最多等待 3 次，每次 25ms；每次先重读正常缓存和空值标记，仍未命中则直接回源 MySQL。数据库查询必须同时带 `id` 和 `status='PUBLISHED'`；MySQL 异常不得写入空值标记。JSON 解析失败时删除损坏 Key，记录 Key 和异常类型，不记录正文内容，然后回源 MySQL。

- [ ] **Step 4: 运行测试并确认通过**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleDetailCacheServiceTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: PASS。

- [ ] **Step 5: 提交**

```powershell
git add hmtt-article/src/main/java/com/hmtt/article/domain/cache/CachedArticleDetail.java hmtt-article/src/main/java/com/hmtt/article/service/ArticleDetailCacheService.java hmtt-article/src/test/java/com/hmtt/article/service/ArticleDetailCacheServiceTest.java
git commit -m "feat: cache published article details"
```

### Task 5: Redis 实时阅读计数

**Files:**
- Create: `hmtt-article/src/main/java/com/hmtt/article/repository/ArticleReadCountRepository.java`
- Create: `hmtt-article/src/main/java/com/hmtt/article/service/ArticleReadCountService.java`
- Create: `hmtt-article/src/test/java/com/hmtt/article/repository/ArticleReadCountRepositoryTest.java`
- Create: `hmtt-article/src/test/java/com/hmtt/article/service/ArticleReadCountServiceTest.java`
- Create: `hmtt-article/src/test/java/com/hmtt/article/service/ArticleReadCountIntegrationTest.java`

**Interfaces:**
- Consumes: `StringRedisTemplate`、`ArticleInfoMapper.selectReadCountById`、`ArticleCacheProperties.ReadCount`。
- Produces: `long ArticleReadCountService.increment(Long articleId)`；Repository 提供计数与 dirty 集合原子操作。

- [ ] **Step 1: 写原子初始化、并发和降级失败测试**

Repository 单元测试验证 Lua 的 Key 和参数；Service 测试验证：

```java
@Test
void shouldInitializeFromDatabaseOnlyWhenCounterIsMissing() {
    when(repository.incrementIfPresent(1001L)).thenReturn(null);
    when(articleInfoMapper.selectReadCountById(1001L)).thenReturn(40L);
    when(repository.initializeAndIncrement(1001L, 40L)).thenReturn(41L);

    assertThat(service.increment(1001L)).isEqualTo(41L);
    verify(repository).initializeAndIncrement(1001L, 40L);
}
```

```java
@Test
void shouldReturnPersistedCountWhenRedisIncrementFails() {
    when(repository.incrementIfPresent(1001L)).thenThrow(new RedisConnectionFailureException("offline"));
    when(articleInfoMapper.selectReadCountById(1001L)).thenReturn(40L);

    assertThat(service.increment(1001L)).isEqualTo(40L);
}
```

在 `ArticleReadCountIntegrationTest` 增加连接真实测试 Redis 的并发测试：清理单个测试文章的 total Key 和 dirty member，以 MySQL 基线 `0` 启动 20 个并发调用，断言返回完成后 Redis 总数为 `20` 且 dirty 集合只有一个文章 ID。

- [ ] **Step 2: 运行测试并确认失败**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleReadCountRepositoryTest,ArticleReadCountServiceTest,ArticleReadCountIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: FAIL，因为 Repository 和 Service 尚不存在。

- [ ] **Step 3: 实现 Lua Repository 和计数服务**

Repository 签名：

```java
public Long incrementIfPresent(Long articleId)
public long initializeAndIncrement(Long articleId, long persistedCount)
public Long getTotal(Long articleId)
public List<Long> scanDirty(int limit)
public boolean clearDirtyIfUnchanged(Long articleId, long snapshot)
public void removeDirty(Long articleId)
```

已初始化累加脚本：

```lua
if redis.call('EXISTS', KEYS[1]) == 0 then
    return false
end
local total = redis.call('INCR', KEYS[1])
redis.call('EXPIRE', KEYS[1], ARGV[1])
redis.call('SADD', KEYS[2], ARGV[2])
return total
```

初始化并累加脚本：

```lua
if redis.call('EXISTS', KEYS[1]) == 0 then
    redis.call('SET', KEYS[1], ARGV[1])
end
local total = redis.call('INCR', KEYS[1])
redis.call('EXPIRE', KEYS[1], ARGV[2])
redis.call('SADD', KEYS[2], ARGV[3])
return total
```

清理 dirty 成员脚本：

```lua
if redis.call('GET', KEYS[1]) == ARGV[1] then
    return redis.call('SREM', KEYS[2], ARGV[2])
end
return 0
```

`scanDirty` 使用 `opsForSet().scan(dirtyKey, ScanOptions.scanOptions().count(limit).build())`，最多收集 `limit` 个成员并关闭 Cursor。三个脚本分别传入总数 Key 和 dirty Set Key，保证并发初始化不覆盖已经产生的新计数。

`ArticleReadCountService.increment` 先调用 `incrementIfPresent`；返回 `null` 时查询 MySQL 基线并调用 `initializeAndIncrement`。Redis 数据访问异常时记录告警并返回 MySQL 持久化值；文章正文、Redis 密码不得进入日志。

- [ ] **Step 4: 运行测试并确认通过**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleReadCountRepositoryTest,ArticleReadCountServiceTest,ArticleReadCountIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: PASS，包括并发用例最终总数 `20`、dirty 集合成员数 `1`。

- [ ] **Step 5: 提交**

```powershell
git add hmtt-article/src/main/java/com/hmtt/article/repository/ArticleReadCountRepository.java hmtt-article/src/main/java/com/hmtt/article/service/ArticleReadCountService.java hmtt-article/src/test/java/com/hmtt/article/repository/ArticleReadCountRepositoryTest.java hmtt-article/src/test/java/com/hmtt/article/service/ArticleReadCountServiceTest.java hmtt-article/src/test/java/com/hmtt/article/service/ArticleReadCountIntegrationTest.java
git commit -m "feat: count article reads in redis"
```

### Task 6: 幂等阅读量同步任务

**Files:**
- Create: `hmtt-article/src/main/java/com/hmtt/article/job/ArticleReadCountSyncJob.java`
- Create: `hmtt-article/src/test/java/com/hmtt/article/job/ArticleReadCountSyncJobTest.java`

**Interfaces:**
- Consumes: `ArticleReadCountRepository.scanDirty/getTotal/clearDirtyIfUnchanged/removeDirty`、`ArticleInfoMapper.updateReadCountMax`。
- Produces: `int ArticleReadCountSyncJob.syncDirtyCounts()` 和默认每 30 秒触发的调度入口。

- [ ] **Step 1: 写重复同步、并发新增和孤立成员失败测试**

```java
@Test
void shouldKeepDirtyMemberWhenCounterChangesDuringSync() {
    when(repository.scanDirty(200)).thenReturn(List.of(1001L));
    when(repository.getTotal(1001L)).thenReturn(120L);
    when(repository.clearDirtyIfUnchanged(1001L, 120L)).thenReturn(false);

    assertThat(job.syncDirtyCounts()).isEqualTo(1);
    verify(articleInfoMapper).updateReadCountMax(1001L, 120L);
    verify(repository).clearDirtyIfUnchanged(1001L, 120L);
}
```

```java
@Test
void shouldRemoveOrphanDirtyMemberAndContinueBatch() {
    when(repository.scanDirty(200)).thenReturn(List.of(1001L, 1002L));
    when(repository.getTotal(1001L)).thenReturn(null);
    when(repository.getTotal(1002L)).thenReturn(8L);

    assertThat(job.syncDirtyCounts()).isEqualTo(1);
    verify(repository).removeDirty(1001L);
    verify(articleInfoMapper).updateReadCountMax(1002L, 8L);
}
```

另测单篇 SQL 异常不会终止同批后续文章，且失败文章不清理 dirty。

- [ ] **Step 2: 运行测试并确认失败**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleReadCountSyncJobTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: FAIL，因为同步任务尚不存在。

- [ ] **Step 3: 实现同步任务**

任务入口：

```java
@Scheduled(
        initialDelayString = "${hmtt.article.read-count.sync-delay:30s}",
        fixedDelayString = "${hmtt.article.read-count.sync-delay:30s}"
)
public void syncScheduled() {
    syncDirtyCounts();
}

public int syncDirtyCounts()
```

`syncDirtyCounts` 扫描 `syncBatchSize` 个 ID，逐篇读取快照并调用 `updateReadCountMax`。只有 SQL 成功后才能执行 `clearDirtyIfUnchanged`；单篇失败记录 articleId 和异常类型后继续下一篇。返回值表示成功写入 MySQL 的文章数，便于测试和运行日志观测。

- [ ] **Step 4: 运行测试并确认通过**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleReadCountSyncJobTest,ArticleInfoMapperTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: PASS；Mapper 重复写 `120` 和旧值 `110` 后仍保持 `120`。

- [ ] **Step 5: 提交**

```powershell
git add hmtt-article/src/main/java/com/hmtt/article/job/ArticleReadCountSyncJob.java hmtt-article/src/test/java/com/hmtt/article/job/ArticleReadCountSyncJobTest.java
git commit -m "feat: sync article read counts idempotently"
```

### Task 7: 读取链路集成、文档与完整验证

**Files:**
- Modify: `hmtt-article/src/main/java/com/hmtt/article/service/ArticleReadServiceImpl.java`
- Modify: `hmtt-article/src/test/java/com/hmtt/article/controller/ArticleControllerTest.java`
- Create: `hmtt-article/src/test/java/com/hmtt/article/service/ArticleReadServiceTest.java`
- Modify: `docs/api/hmtt-api.md`
- Modify: `docs/development/article-publication-flow.md`
- Modify: `docs/question/hmtt-article.md`
- Modify: `http/media-publication.http`

**Interfaces:**
- Consumes: `ArticleDetailCacheService.getPublishedDetail`、`ArticleReadCountService.increment`、持久化列表查询。
- Produces: 详情实时 `readCount`、列表持久化 `readCount`、可执行联调请求和面试说明。

- [ ] **Step 1: 写读取编排失败测试**

```java
@Test
void shouldCountOnlyAfterPublishedDetailIsResolved() {
    CachedArticleDetail cached = new CachedArticleDetail(
            1001L, 2001L, 1L, "标题", "正文", LocalDateTime.parse("2026-09-23T10:00:00")
    );
    when(articleDetailCacheService.getPublishedDetail(1001L)).thenReturn(cached);
    when(articleReadCountService.increment(1001L)).thenReturn(41L);

    ArticleDetailVO result = service.getPublishedDetail(1001L);

    assertThat(result.readCount()).isEqualTo(41L);
    InOrder order = inOrder(articleDetailCacheService, articleReadCountService);
    order.verify(articleDetailCacheService).getPublishedDetail(1001L);
    order.verify(articleReadCountService).increment(1001L);
}
```

```java
@Test
void shouldNotCountMissingArticle() {
    when(articleDetailCacheService.getPublishedDetail(1001L))
            .thenThrow(new ArticleNotFoundException("文章不存在或暂不可阅读"));

    assertThatThrownBy(() -> service.getPublishedDetail(1001L))
            .isInstanceOf(ArticleNotFoundException.class);
    verifyNoInteractions(articleReadCountService);
}
```

Controller 测试连续请求详情两次，断言第二次 `readCount` 比第一次大 `1`；列表断言使用 MySQL 持久化值而非 Redis 实时值。

- [ ] **Step 2: 运行测试并确认失败**

Run:

```powershell
mvn -pl hmtt-article -am -Dtest=ArticleReadServiceTest,ArticleControllerTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: FAIL，因为读取服务尚未编排详情缓存和实时计数。

- [ ] **Step 3: 集成读取服务并更新文档**

构造器改为注入：

```java
public ArticleReadServiceImpl(ArticleInfoMapper articleInfoMapper,
                              ArticleDetailCacheService articleDetailCacheService,
                              ArticleReadCountService articleReadCountService)
```

详情方法固定顺序：

```java
CachedArticleDetail article = articleDetailCacheService.getPublishedDetail(articleId);
long readCount = articleReadCountService.increment(articleId);
return new ArticleDetailVO(
        article.id(), article.authorId(), article.channelId(), article.title(),
        article.content(), article.publishTime(), readCount
);
```

列表继续查询 MySQL，并从 `ArticleInfo.readCount` 填充 `ArticleSummaryVO`。API 文档为列表和详情示例增加 `readCount`；开发文档记录 Redis Key、同步延迟和降级语义；面试文档增加缓存穿透/击穿/雪崩、`GREATEST` 幂等和最终一致问题；HTTP 文件增加连续读取详情和查询列表的请求。

- [ ] **Step 4: 运行文章模块完整测试**

Run:

```powershell
mvn -pl hmtt-article -am test
```

Expected: `BUILD SUCCESS`，所有 `hmtt-article` 测试 Failures/Errors 为 `0`。

- [ ] **Step 5: 执行端到端联调**

启动 Docker 基础设施和 `hmtt-local` 四服务后，通过网关执行：

```http
GET http://localhost:51800/api/v1/articles/{publicArticleId}
GET http://localhost:51800/api/v1/articles/{publicArticleId}
GET http://localhost:51800/api/v1/articles?page=1&size=20
```

验证：第二次详情的 `readCount` 比第一次增加 `1`；约 30 秒后 `article_info.read_count` 不小于详情中的已同步快照；重复调用 `syncDirtyCounts` 不会再次增加相同总数；停止 Redis 后已发布详情仍可从 MySQL 返回。

- [ ] **Step 6: 提交**

```powershell
git add hmtt-article/src/main/java/com/hmtt/article/service/ArticleReadServiceImpl.java hmtt-article/src/test/java/com/hmtt/article/controller/ArticleControllerTest.java hmtt-article/src/test/java/com/hmtt/article/service/ArticleReadServiceTest.java docs/api/hmtt-api.md docs/development/article-publication-flow.md docs/question/hmtt-article.md http/media-publication.http
git commit -m "feat: integrate cached article reads and pv counting"
```

### Task 8: 最终质量检查

**Files:**
- Verify: all files changed by Tasks 1-7

**Interfaces:**
- Consumes: 完整 Spec、所有任务提交和运行中的本地基础设施。
- Produces: 可评审、可推送且工作区干净的 `main` 分支。

- [ ] **Step 1: 运行格式和差异检查**

```powershell
git diff --check HEAD~7..HEAD
git status --short
```

Expected: `git diff --check` 无错误；`git status --short` 无未提交文件。

- [ ] **Step 2: 运行相关模块回归测试**

```powershell
mvn -pl hmtt-article,hmtt-gateway -am test
```

Expected: `BUILD SUCCESS`，Failures/Errors 为 `0`。

- [ ] **Step 3: 对照 Spec 复核验收项**

逐项核对 `docs/superpowers/specs/2026-09-22-article-read-count-cache-design.md` 第 16 节：缓存命中、并发重建、PV 累加、列表/详情计数差异、幂等同步、Redis 降级、测试隔离和原有链路回归均有自动化测试或端到端记录。

- [ ] **Step 4: 进行代码审查**

重点检查：Redis Key 是否集中定义、Lua 是否保持原子性、锁释放是否校验 token、异常降级是否只捕获 Redis 异常、定时任务是否会遗漏 dirty 标记、测试是否可能删除联调数据。

- [ ] **Step 5: 最终提交检查**

```powershell
git log --oneline -8
git status --short
```

Expected: 计划中的功能提交全部存在，工作区干净；未经用户明确要求不执行 `git push`。
