package com.hmtt.article.service;

import com.hmtt.article.domain.cache.CachedArticleDetail;
import com.hmtt.article.domain.vo.ArticleDetailVO;
import com.hmtt.article.exception.ArticleNotFoundException;
import com.hmtt.article.mapper.ArticleInfoMapper;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ArticleReadServiceTest {
    private final ArticleInfoMapper mapper = mock(ArticleInfoMapper.class);
    private final ArticleDetailCacheService cache = mock(ArticleDetailCacheService.class);
    private final ArticleReadCountService counter = mock(ArticleReadCountService.class);
    private final ArticleReadServiceImpl service = new ArticleReadServiceImpl(mapper, cache, counter);

    @Test
    void shouldCountOnlyAfterPublishedDetailIsResolved() {
        CachedArticleDetail detail = new CachedArticleDetail(1001L, 2001L, 1L, "标题", "正文",
                LocalDateTime.parse("2026-09-23T10:00:00"));
        when(cache.getPublishedDetail(1001L)).thenReturn(detail);
        when(counter.increment(1001L)).thenReturn(41L);

        ArticleDetailVO result = service.getPublishedDetail(1001L);

        assertThat(result.readCount()).isEqualTo(41L);
        InOrder order = inOrder(cache, counter);
        order.verify(cache).getPublishedDetail(1001L);
        order.verify(counter).increment(1001L);
    }

    @Test
    void shouldNotCountMissingArticle() {
        when(cache.getPublishedDetail(1001L))
                .thenThrow(new ArticleNotFoundException("文章不存在或暂不可阅读"));

        assertThatThrownBy(() -> service.getPublishedDetail(1001L))
                .isInstanceOf(ArticleNotFoundException.class);
        verifyNoInteractions(counter);
    }
}
