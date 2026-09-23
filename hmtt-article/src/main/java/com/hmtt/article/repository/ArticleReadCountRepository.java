package com.hmtt.article.repository;

import com.hmtt.article.config.ArticleCacheProperties;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

/** 以 Redis 原子脚本维护文章阅读总数和待同步集合。 */
@Repository
public class ArticleReadCountRepository {
    private static final String TOTAL_PREFIX = "hmtt:article:read:total:";
    private static final String DIRTY_KEY = "hmtt:article:read:dirty";
    private static final DefaultRedisScript<Long> INCREMENT = new DefaultRedisScript<>(
            "if redis.call('EXISTS', KEYS[1]) == 0 then return false end "
                    + "local total = redis.call('INCR', KEYS[1]) "
                    + "redis.call('EXPIRE', KEYS[1], ARGV[1]) "
                    + "redis.call('SADD', KEYS[2], ARGV[2]) return total", Long.class);
    private static final DefaultRedisScript<Long> INITIALIZE = new DefaultRedisScript<>(
            "if redis.call('EXISTS', KEYS[1]) == 0 then redis.call('SET', KEYS[1], ARGV[1]) end "
                    + "local total = redis.call('INCR', KEYS[1]) "
                    + "redis.call('EXPIRE', KEYS[1], ARGV[2]) "
                    + "redis.call('SADD', KEYS[2], ARGV[3]) return total", Long.class);
    private static final DefaultRedisScript<Long> CLEAR_IF_UNCHANGED = new DefaultRedisScript<>(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then "
                    + "return redis.call('SREM', KEYS[2], ARGV[2]) end return 0", Long.class);
    private static final DefaultRedisScript<Long> CLEAR_IF_MISSING = new DefaultRedisScript<>(
            "if redis.call('EXISTS', KEYS[1]) == 0 then "
                    + "return redis.call('SREM', KEYS[2], ARGV[1]) end return 0", Long.class);

    private final StringRedisTemplate redis;
    private final ArticleCacheProperties properties;

    /** 注入 Redis 客户端及计数有效期。 */
    public ArticleReadCountRepository(StringRedisTemplate redis, ArticleCacheProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    /** 仅在总数 Key 已存在时原子递增；不存在返回 null。 */
    public Long incrementIfPresent(Long articleId) {
        return redis.execute(INCREMENT, List.of(totalKey(articleId), DIRTY_KEY),
                Long.toString(properties.getReadCount().getCounterTtl().toSeconds()), articleId.toString());
    }

    /** 从数据库基线初始化缺失的 Key，并为本次阅读递增一次。 */
    public long initializeAndIncrement(Long articleId, long persistedCount) {
        Long result = redis.execute(INITIALIZE, List.of(totalKey(articleId), DIRTY_KEY),
                Long.toString(persistedCount),
                Long.toString(properties.getReadCount().getCounterTtl().toSeconds()), articleId.toString());
        if (result == null) {
            throw new IllegalStateException("Redis returned no article read count");
        }
        return result;
    }

    /** 读取当前 Redis 总数；Key 过期时返回 null。 */
    public Long getTotal(Long articleId) {
        String raw = redis.opsForValue().get(totalKey(articleId));
        return raw == null ? null : Long.parseLong(raw);
    }

    /** 扫描最多 limit 个待同步文章 ID。 */
    public List<Long> scanDirty(int limit) {
        if (limit <= 0) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>(limit);
        try (Cursor<String> cursor = redis.opsForSet().scan(DIRTY_KEY,
                ScanOptions.scanOptions().count(limit).build())) {
            while (cursor.hasNext() && ids.size() < limit) {
                ids.add(Long.parseLong(cursor.next()));
            }
        }
        return ids;
    }

    /** 仅当总数仍等于已持久化的快照时移除 dirty 标记。 */
    public boolean clearDirtyIfUnchanged(Long articleId, long snapshot) {
        Long result = redis.execute(CLEAR_IF_UNCHANGED, List.of(totalKey(articleId), DIRTY_KEY),
                Long.toString(snapshot), articleId.toString());
        return Long.valueOf(1).equals(result);
    }

    /** 清理计数 Key 已过期的孤立 dirty 成员。 */
    public void removeDirty(Long articleId) {
        redis.execute(CLEAR_IF_MISSING, List.of(totalKey(articleId), DIRTY_KEY), articleId.toString());
    }

    /** 返回文章总数 Key，供独立测试数据清理使用。 */
    public String totalKey(Long articleId) {
        return TOTAL_PREFIX + articleId;
    }

    /** 返回 dirty 集合 Key，供受限测试断言使用。 */
    public String dirtyKey() {
        return DIRTY_KEY;
    }
}
