package com.hmtt.article.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.article.domain.entity.ArticleInfo;
import com.hmtt.article.mapper.ArticleInfoMapper;
import com.hmtt.model.event.ArticlePublishedEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 将跨服务发布事件落为公开文章的应用服务。
 */
@Service
public class ArticlePublicationService {

    private final ArticleInfoMapper articleInfoMapper;

    /** 注入公开文章的数据访问接口。 */
    public ArticlePublicationService(ArticleInfoMapper articleInfoMapper) {
        this.articleInfoMapper = articleInfoMapper;
    }

    /** 幂等地创建正式文章；来源稿件重复时不重复写入。 */
    @Transactional
    public void publish(ArticlePublishedEvent event) {
        ArticleInfo article = new ArticleInfo();
        article.setId(IdWorker.getId());
        article.setSourceMediaArticleId(event.sourceMediaArticleId());
        article.setAuthorId(event.authorId());
        article.setChannelId(event.channelId());
        article.setTitle(event.title());
        article.setContent(event.content());
        article.setStatus("PUBLISHED");
        article.setPublishTime(event.publishedTime());
        articleInfoMapper.insertIfAbsent(article);
    }
}
