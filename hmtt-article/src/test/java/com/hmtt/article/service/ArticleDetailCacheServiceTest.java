package com.hmtt.article.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmtt.article.config.ArticleCacheProperties;
import com.hmtt.article.domain.cache.CachedArticleDetail;
import com.hmtt.article.domain.entity.ArticleInfo;
import com.hmtt.article.exception.ArticleNotFoundException;
import com.hmtt.article.mapper.ArticleInfoMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ArticleDetailCacheServiceTest {
    private final ArticleInfoMapper mapper = mock(ArticleInfoMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private ArticleDetailCacheService service;

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
        service = new ArticleDetailCacheService(mapper, redis, new ObjectMapper().findAndRegisterModules(),
                new ArticleCacheProperties());
    }

    @Test
    void shouldReturnCachedDetailWithoutQueryingDatabase() throws Exception {
        String json = new ObjectMapper().findAndRegisterModules().writeValueAsString(
                new CachedArticleDetail(1001L, 2001L, 1L, "缓存文章", "正文", LocalDateTime.now()));
        when(values.get("hmtt:article:detail:1001")).thenReturn(json);

        assertThat(service.getPublishedDetail(1001L).title()).isEqualTo("缓存文章");
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldDeleteCorruptJsonAndReloadFromDatabase() {
        when(values.get("hmtt:article:detail:1001")).thenReturn("{broken", (String) null);
        when(values.setIfAbsent(eq("hmtt:article:detail:lock:1001"), anyString(), any())).thenReturn(true);
        when(mapper.selectOne(any())).thenReturn(published());

        assertThat(service.getPublishedDetail(1001L).title()).isEqualTo("回源文章");
        verify(redis).delete("hmtt:article:detail:1001");
        verify(values).set(eq("hmtt:article:detail:1001"), anyString(), any());
    }

    @Test
    void shouldReadDatabaseWhenRedisIsUnavailable() {
        when(values.get(anyString())).thenThrow(new RedisConnectionFailureException("offline"));
        when(mapper.selectOne(any())).thenReturn(published());

        assertThat(service.getPublishedDetail(1001L).id()).isEqualTo(1001L);
    }

    @Test
    void shouldRejectEmptyCacheMarker() {
        when(redis.hasKey("hmtt:article:detail:empty:1001")).thenReturn(true);
        assertThatThrownBy(() -> service.getPublishedDetail(1001L)).isInstanceOf(ArticleNotFoundException.class);
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldNotRetryDatabaseFailureAsRedisFailure() {
        when(values.setIfAbsent(eq("hmtt:article:detail:lock:1001"), anyString(), any())).thenReturn(true);
        when(mapper.selectOne(any())).thenThrow(new DataAccessResourceFailureException("mysql offline"));

        assertThatThrownBy(() -> service.getPublishedDetail(1001L))
                .isInstanceOf(DataAccessResourceFailureException.class);
        verify(mapper, times(1)).selectOne(any());
    }

    private ArticleInfo published() {
        ArticleInfo article = new ArticleInfo();
        article.setId(1001L);
        article.setAuthorId(2001L);
        article.setChannelId(1L);
        article.setTitle("回源文章");
        article.setContent("正文");
        article.setStatus("PUBLISHED");
        article.setPublishTime(LocalDateTime.now());
        return article;
    }
}
