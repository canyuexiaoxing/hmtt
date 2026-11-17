package com.hmtt.article.controller;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.article.domain.entity.ArticleInfo;
import com.hmtt.article.mapper.ArticleInfoMapper;
import com.hmtt.article.repository.ArticleReadCountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 验证公开文章查询接口只返回允许对外展示的文章。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ArticleControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ArticleInfoMapper articleInfoMapper;

    @Autowired
    private ArticleReadCountRepository readCountRepository;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> articleIds = new ArrayList<>();
    private Long testChannelId;

    /** 每个用例创建独立频道，避免列表总数依赖测试库中其他历史记录。 */
    @BeforeEach
    void createIsolatedChannel() {
        assertThat(jdbcTemplate.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("hmtt_article_test");
        testChannelId = IdWorker.getId();
        jdbcTemplate.update("INSERT INTO article_channel(id, name, enabled) VALUES (?, ?, 1)",
                testChannelId, "test-" + testChannelId);
    }

    @AfterEach
    void cleanUp() {
        for (Long id : articleIds) {
            redis.delete(readCountRepository.totalKey(id));
            readCountRepository.removeDirty(id);
            redis.delete("hmtt:article:detail:" + id);
            redis.delete("hmtt:article:detail:empty:" + id);
        }
        if (!articleIds.isEmpty()) {
            articleInfoMapper.deleteByIds(articleIds);
        }
        if (testChannelId != null) {
            jdbcTemplate.update("DELETE FROM article_channel WHERE id = ?", testChannelId);
        }
    }

    @Test
    void shouldListOnlyPublishedArticles() throws Exception {
        persistArticle("PUBLISHED", "可公开阅读的文章");
        persistArticle("DRAFT", "不应出现在公开列表的文章");

        mockMvc.perform(get("/api/v1/articles")
                        .param("page", "1")
                        .param("size", "10")
                        .param("channelId", testChannelId.toString())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].title").value("可公开阅读的文章"))
                .andExpect(jsonPath("$.data.records[0].readCount").value(25));
    }

    @Test
    void shouldGetPublishedArticleDetail() throws Exception {
        ArticleInfo article = persistArticle("PUBLISHED", "公开文章详情");

        mockMvc.perform(get("/api/v1/articles/{id}", article.getId())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(article.getId()))
                .andExpect(jsonPath("$.data.content").value("用于接口测试的文章正文。"))
                .andExpect(jsonPath("$.data.readCount").value(26));

        mockMvc.perform(get("/api/v1/articles/{id}", article.getId())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.readCount").value(27));
    }

    @Test
    void shouldReturnNotFoundForMissingArticle() throws Exception {
        mockMvc.perform(get("/api/v1/articles/{id}", 8800000000000000009L)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    /** 创建一条受当前测试管理的文章数据。 */
    private ArticleInfo persistArticle(String status, String title) {
        ArticleInfo article = new ArticleInfo();
        article.setId(IdWorker.getId());
        article.setSourceMediaArticleId(IdWorker.getId());
        article.setAuthorId(2000000000000000001L);
        article.setChannelId(testChannelId);
        article.setTitle(title);
        article.setContent("用于接口测试的文章正文。");
        article.setStatus(status);
        article.setPublishTime(LocalDateTime.now());
        article.setReadCount(25L);
        articleInfoMapper.insert(article);
        articleIds.add(article.getId());
        return article;
    }
}
