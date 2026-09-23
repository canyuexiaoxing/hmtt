package com.hmtt.article.service;

import com.hmtt.article.mapper.ArticleInfoMapper;
import com.hmtt.article.repository.ArticleReadCountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** 记录文章 PV，并在 Redis 不可用时退化到持久化总数。 */
@Service
public class ArticleReadCountService {
    private static final Logger log = LoggerFactory.getLogger(ArticleReadCountService.class);
    private final ArticleReadCountRepository repository;
    private final ArticleInfoMapper mapper;

    /** 注入实时计数仓储与数据库基线读取接口。 */
    public ArticleReadCountService(ArticleReadCountRepository repository, ArticleInfoMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    /** 为一次成功的文章详情访问增加一个 PV，返回当前总数。 */
    public long increment(Long articleId) {
        Long count;
        try {
            count = repository.incrementIfPresent(articleId);
        } catch (DataAccessException exception) {
            log.warn("Article PV unavailable: articleId={}, cause={}",
                    articleId, exception.getClass().getSimpleName());
            return persistedCount(articleId);
        }
        if (count != null) {
            return count;
        }
        long baseline = persistedCount(articleId);
        try {
            return repository.initializeAndIncrement(articleId, baseline);
        } catch (DataAccessException exception) {
            log.warn("Article PV unavailable: articleId={}, cause={}",
                    articleId, exception.getClass().getSimpleName());
            return baseline;
        }
    }

    private long persistedCount(Long articleId) {
        Long count = mapper.selectReadCountById(articleId);
        return count == null ? 0L : count;
    }
}
