package com.hmtt.article.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hmtt.article.domain.entity.ArticleInfo;
import org.apache.ibatis.annotations.Insert;

/**
 * 公开文章的数据访问接口。
 */
public interface ArticleInfoMapper extends BaseMapper<ArticleInfo> {

    /**
     * 基于来源稿件唯一索引创建文章；重复事件仅保持原记录，其他数据错误仍会抛出。
     */
    @Insert("""
            INSERT INTO article_info
                (id, source_media_article_id, author_id, channel_id, title, content, status, publish_time)
            VALUES
                (#{id}, #{sourceMediaArticleId}, #{authorId}, #{channelId}, #{title}, #{content}, #{status}, #{publishTime})
            ON DUPLICATE KEY UPDATE source_media_article_id = article_info.source_media_article_id
            """)
    int insertIfAbsent(ArticleInfo articleInfo);
}
