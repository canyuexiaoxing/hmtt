package com.hmtt.article.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.article.domain.entity.ArticleInfo;
import com.hmtt.article.mapper.ArticleInfoMapper;
import com.hmtt.article.mapper.ArticleImageMapper;
import com.hmtt.article.image.ArticleImage;
import com.hmtt.model.event.PublishedImage;
import com.hmtt.model.event.ArticlePublishedEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 将跨服务发布事件落为公开文章的应用服务。
 */
@Service
public class ArticlePublicationService {

    private final ArticleInfoMapper articleInfoMapper;
    private final ArticleImageMapper articleImageMapper;

    /** 注入公开文章的数据访问接口。 */
    public ArticlePublicationService(ArticleInfoMapper articleInfoMapper, ArticleImageMapper articleImageMapper) {
        this.articleInfoMapper = articleInfoMapper;
        this.articleImageMapper = articleImageMapper;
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
        article.setContentFormat("RICH_HTML".equals(event.contentFormat()) ? "RICH_HTML" : "PLAIN_TEXT");
        article.setStatus("PUBLISHED");
        article.setPublishTime(event.publishedTime());
        articleInfoMapper.insertIfAbsent(article);
        Long persistedId = articleInfoMapper.findIdBySource(event.sourceMediaArticleId());
        if (event.images() != null) {
            for (PublishedImage snapshot : event.images()) {
                ArticleImage image = new ArticleImage();
                image.setId(IdWorker.getId());
                image.setArticleId(persistedId);
                image.setImageId(snapshot.imageId());
                image.setObjectKey(snapshot.objectKey());
                image.setContentType(snapshot.contentType());
                image.setSizeBytes(snapshot.sizeBytes());
                articleImageMapper.insertIfAbsent(image);
            }
        }
    }
}
