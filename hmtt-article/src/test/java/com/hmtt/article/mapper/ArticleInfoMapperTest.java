package com.hmtt.article.mapper;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.article.domain.entity.ArticleInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** 验证阅读量持久化更新的幂等性。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ArticleInfoMapperTest {

    @Autowired
    private ArticleInfoMapper articleInfoMapper;

    @Test
    void shouldKeepGreatestReadCountWhenSnapshotIsRepeatedOrOlder() {
        ArticleInfo article = new ArticleInfo();
        article.setId(IdWorker.getId());
        article.setSourceMediaArticleId(IdWorker.getId());
        article.setAuthorId(2000000000000000001L);
        article.setChannelId(1L);
        article.setTitle("阅读量同步测试");
        article.setContent("正文");
        article.setStatus("PUBLISHED");
        article.setPublishTime(LocalDateTime.now());
        try {
            articleInfoMapper.insert(article);

            articleInfoMapper.updateReadCountMax(article.getId(), 120L);
            articleInfoMapper.updateReadCountMax(article.getId(), 120L);
            articleInfoMapper.updateReadCountMax(article.getId(), 110L);

            assertThat(articleInfoMapper.selectById(article.getId()).getReadCount()).isEqualTo(120L);
        } finally {
            articleInfoMapper.deleteById(article.getId());
        }
    }
}
