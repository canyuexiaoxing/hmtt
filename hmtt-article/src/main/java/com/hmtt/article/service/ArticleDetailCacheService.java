package com.hmtt.article.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmtt.article.config.ArticleCacheProperties;
import com.hmtt.article.domain.cache.CachedArticleDetail;
import com.hmtt.article.domain.entity.ArticleInfo;
import com.hmtt.article.exception.ArticleNotFoundException;
import com.hmtt.article.mapper.ArticleInfoMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** 对已发布文章详情进行缓存旁路读取，并在 Redis 故障时回源数据库。 */
@Service
public class ArticleDetailCacheService {
    private static final Logger log = LoggerFactory.getLogger(ArticleDetailCacheService.class);
    private static final String DETAIL_PREFIX = "hmtt:article:detail:";
    private static final String EMPTY_PREFIX = "hmtt:article:detail:empty:";
    private static final String LOCK_PREFIX = "hmtt:article:detail:lock:";
    private static final DefaultRedisScript<Long> UNLOCK = new DefaultRedisScript<>(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end return 0",
            Long.class);

    private final ArticleInfoMapper mapper;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final ArticleCacheProperties properties;

    /** 注入数据库、Redis 和缓存配置。 */
    public ArticleDetailCacheService(ArticleInfoMapper mapper, StringRedisTemplate redis,
                                     ObjectMapper objectMapper, ArticleCacheProperties properties) {
        this.mapper = mapper;
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    /** 获取已发布文章的静态详情；不存在或未发布时返回 404。 */
    public CachedArticleDetail getPublishedDetail(Long articleId) {
        String detailKey = DETAIL_PREFIX + articleId;
        String emptyKey = EMPTY_PREFIX + articleId;
        try {
            CachedArticleDetail cached = readCached(detailKey);
            if (cached != null) {
                return cached;
            }
            if (Boolean.TRUE.equals(redis.hasKey(emptyKey))) {
                throw new ArticleNotFoundException("文章不存在或暂不可阅读");
            }
        } catch (DataAccessException exception) {
            logCacheFailure(articleId, exception);
            return loadFromDatabase(articleId, detailKey, emptyKey, false);
        }

        String lockKey = LOCK_PREFIX + articleId;
        String token = UUID.randomUUID().toString();
        boolean locked;
        try {
            locked = Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(
                    lockKey, token, properties.getCache().getRebuildLockTtl()));
        } catch (DataAccessException exception) {
            logCacheFailure(articleId, exception);
            return loadFromDatabase(articleId, detailKey, emptyKey, false);
        }
        if (locked) {
            try {
                CachedArticleDetail secondRead;
                try {
                    secondRead = readCached(detailKey);
                } catch (DataAccessException exception) {
                    logCacheFailure(articleId, exception);
                    return loadFromDatabase(articleId, detailKey, emptyKey, false);
                }
                if (secondRead != null) {
                    return secondRead;
                }
                return loadFromDatabase(articleId, detailKey, emptyKey, true);
            } finally {
                try {
                    redis.execute(UNLOCK, List.of(lockKey), token);
                } catch (DataAccessException exception) {
                    log.warn("Failed to release article cache lock: articleId={}, cause={}",
                            articleId, exception.getClass().getSimpleName());
                }
            }
        }

        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                Thread.sleep(25);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                break;
            }
            try {
                CachedArticleDetail cachedAfterWait = readCached(detailKey);
                if (cachedAfterWait != null) {
                    return cachedAfterWait;
                }
                if (Boolean.TRUE.equals(redis.hasKey(emptyKey))) {
                    throw new ArticleNotFoundException("文章不存在或暂不可阅读");
                }
            } catch (DataAccessException exception) {
                logCacheFailure(articleId, exception);
                return loadFromDatabase(articleId, detailKey, emptyKey, false);
            }
        }
        return loadFromDatabase(articleId, detailKey, emptyKey, false);
    }

    private void logCacheFailure(Long articleId, DataAccessException exception) {
        log.warn("Article cache unavailable: articleId={}, cause={}",
                articleId, exception.getClass().getSimpleName());
    }

    private CachedArticleDetail readCached(String key) {
        String json = redis.opsForValue().get(key);
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, CachedArticleDetail.class);
        } catch (JsonProcessingException exception) {
            log.warn("Invalid article cache JSON: key={}, cause={}", key,
                    exception.getClass().getSimpleName());
            redis.delete(key);
            return null;
        }
    }

    private CachedArticleDetail loadFromDatabase(Long articleId, String detailKey,
                                                 String emptyKey, boolean cacheResult) {
        ArticleInfo article = mapper.selectOne(new LambdaQueryWrapper<ArticleInfo>()
                .eq(ArticleInfo::getId, articleId)
                .eq(ArticleInfo::getStatus, "PUBLISHED"));
        if (article == null) {
            if (cacheResult) {
                try {
                    redis.opsForValue().set(emptyKey, "1", properties.getCache().getEmptyTtl());
                } catch (DataAccessException exception) {
                    log.warn("Cannot write article empty marker: articleId={}", articleId);
                }
            }
            throw new ArticleNotFoundException("文章不存在或暂不可阅读");
        }
        CachedArticleDetail detail = new CachedArticleDetail(article.getId(), article.getAuthorId(),
                article.getChannelId(), article.getTitle(), article.getContent(), article.getPublishTime(),
                article.getContentFormat());
        if (cacheResult) {
            try {
                long jitter = properties.getCache().getDetailTtlJitter().toSeconds();
                Duration ttl = properties.getCache().getDetailTtl()
                        .plusSeconds(ThreadLocalRandom.current().nextLong(jitter + 1));
                redis.opsForValue().set(detailKey, objectMapper.writeValueAsString(detail), ttl);
            } catch (JsonProcessingException | DataAccessException exception) {
                log.warn("Cannot write article detail cache: articleId={}, cause={}",
                        articleId, exception.getClass().getSimpleName());
            }
        }
        return detail;
    }
}
