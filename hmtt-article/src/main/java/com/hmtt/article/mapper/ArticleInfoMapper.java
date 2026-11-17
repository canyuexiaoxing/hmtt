package com.hmtt.article.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hmtt.article.domain.entity.ArticleInfo;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 公开文章的数据访问接口。
 */
public interface ArticleInfoMapper extends BaseMapper<ArticleInfo> {

    @Select("SELECT id FROM article_info WHERE source_media_article_id = #{sourceId}")
    Long findIdBySource(@Param("sourceId") Long sourceId);

    /**
     * 基于来源稿件唯一索引创建文章；重复事件仅保持原记录，其他数据错误仍会抛出。
     */
    @Insert("""
            INSERT INTO article_info
                (id, source_media_article_id, author_id, channel_id, title, content, content_format, status, publish_time)
            VALUES
                (#{id}, #{sourceMediaArticleId}, #{authorId}, #{channelId}, #{title}, #{content}, #{contentFormat}, #{status}, #{publishTime})
            ON DUPLICATE KEY UPDATE source_media_article_id = article_info.source_media_article_id
            """)
    int insertIfAbsent(ArticleInfo articleInfo);

    /** 以总数快照幂等更新阅读量，较旧的快照不能覆盖新值。 */
    @Update("""
            UPDATE article_info
            SET read_count = GREATEST(read_count, #{readCount})
            WHERE id = #{articleId}
            """)
    int updateReadCountMax(@Param("articleId") Long articleId,
                           @Param("readCount") long readCount);

    /** 读取持久化的阅读量基线。 */
    @Select("SELECT read_count FROM article_info WHERE id = #{articleId}")
    Long selectReadCountById(@Param("articleId") Long articleId);
}
