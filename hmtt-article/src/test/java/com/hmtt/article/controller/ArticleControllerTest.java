package com.hmtt.article.controller;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.article.domain.entity.ArticleInfo;
import com.hmtt.article.mapper.ArticleInfoMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 验证公开文章查询接口只返回允许对外展示的文章。
 */
@SpringBootTest(properties = {
        "spring.cloud.nacos.config.enabled=false",
        "spring.cloud.nacos.discovery.enabled=false",
        "spring.datasource.url=jdbc:mysql://localhost:3306/hmtt_article?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
        "spring.datasource.username=hmtt",
        "spring.datasource.password=hmtt123456",
        "spring.rabbitmq.host=localhost",
        "spring.rabbitmq.port=5672",
        "spring.rabbitmq.username=hmtt",
        "spring.rabbitmq.password=hmtt123456"
})
@AutoConfigureMockMvc
class ArticleControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ArticleInfoMapper articleInfoMapper;

    private final List<Long> articleIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        if (!articleIds.isEmpty()) {
            articleInfoMapper.deleteByIds(articleIds);
        }
    }

    @Test
    void shouldListOnlyPublishedArticles() throws Exception {
        persistArticle("PUBLISHED", "可公开阅读的文章");
        persistArticle("DRAFT", "不应出现在公开列表的文章");

        mockMvc.perform(get("/api/v1/articles")
                        .param("page", "1")
                        .param("size", "10")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].title").value("可公开阅读的文章"));
    }

    @Test
    void shouldGetPublishedArticleDetail() throws Exception {
        ArticleInfo article = persistArticle("PUBLISHED", "公开文章详情");

        mockMvc.perform(get("/api/v1/articles/{id}", article.getId())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(article.getId()))
                .andExpect(jsonPath("$.data.content").value("用于接口测试的文章正文。"));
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
        article.setChannelId(1L);
        article.setTitle(title);
        article.setContent("用于接口测试的文章正文。");
        article.setStatus(status);
        article.setPublishTime(LocalDateTime.now());
        articleInfoMapper.insert(article);
        articleIds.add(article.getId());
        return article;
    }
}
