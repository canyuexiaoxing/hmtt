package com.hmtt.article.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hmtt.article.image.ArticleImage;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 幂等写入图片关联，并按文章发布状态限制公开图片查询。 */
public interface ArticleImageMapper extends BaseMapper<ArticleImage> {
    @Insert("""
            INSERT INTO article_image(id, article_id, image_id, object_key, content_type, size_bytes)
            VALUES (#{id}, #{articleId}, #{imageId}, #{objectKey}, #{contentType}, #{sizeBytes})
            ON DUPLICATE KEY UPDATE article_id = article_image.article_id
            """)
    int insertIfAbsent(ArticleImage image);

    @Select("""
            SELECT ai.* FROM article_image ai
            JOIN article_info a ON a.id = ai.article_id
            WHERE ai.image_id = #{imageId} AND a.status = 'PUBLISHED'
            LIMIT 1
            """)
    ArticleImage findPublished(@Param("imageId") Long imageId);
}
