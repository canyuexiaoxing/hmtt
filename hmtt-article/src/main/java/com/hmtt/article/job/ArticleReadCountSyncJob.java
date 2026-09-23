package com.hmtt.article.job;

import com.hmtt.article.config.ArticleCacheProperties;
import com.hmtt.article.mapper.ArticleInfoMapper;
import com.hmtt.article.repository.ArticleReadCountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 定期将 Redis 阅读总数作为快照幂等同步到数据库。 */
@Component
public class ArticleReadCountSyncJob {
    private static final Logger log = LoggerFactory.getLogger(ArticleReadCountSyncJob.class);
    private final ArticleReadCountRepository repository;
    private final ArticleInfoMapper mapper;
    private final ArticleCacheProperties properties;

    /** 注入待同步集合、数据库访问接口及批量参数。 */
    public ArticleReadCountSyncJob(ArticleReadCountRepository repository, ArticleInfoMapper mapper,
                                   ArticleCacheProperties properties) {
        this.repository = repository;
        this.mapper = mapper;
        this.properties = properties;
    }

    /** 按配置间隔执行一次批量同步。 */
    @Scheduled(initialDelayString = "${hmtt.article.read-count.sync-delay:30s}",
            fixedDelayString = "${hmtt.article.read-count.sync-delay:30s}")
    public void syncScheduled() {
        syncDirtyCounts();
    }

    /** 同步当前批次，返回成功写入数据库的文章数。 */
    public int syncDirtyCounts() {
        int count = 0;
        for (Long articleId : repository.scanDirty(properties.getReadCount().getSyncBatchSize())) {
            try {
                Long snapshot = repository.getTotal(articleId);
                if (snapshot == null) {
                    repository.removeDirty(articleId);
                    log.warn("Removed orphan article read count marker: articleId={}", articleId);
                    continue;
                }
                mapper.updateReadCountMax(articleId, snapshot);
                count++;
                repository.clearDirtyIfUnchanged(articleId, snapshot);
            } catch (RuntimeException exception) {
                log.warn("Article read count sync failed: articleId={}, cause={}",
                        articleId, exception.getClass().getSimpleName());
            }
        }
        return count;
    }
}
