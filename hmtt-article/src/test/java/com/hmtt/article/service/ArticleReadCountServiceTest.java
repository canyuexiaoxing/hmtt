package com.hmtt.article.service;

import com.hmtt.article.mapper.ArticleInfoMapper;
import com.hmtt.article.repository.ArticleReadCountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ArticleReadCountServiceTest {
    private final ArticleReadCountRepository repository = mock(ArticleReadCountRepository.class);
    private final ArticleInfoMapper mapper = mock(ArticleInfoMapper.class);
    private final ArticleReadCountService service = new ArticleReadCountService(repository, mapper);

    @Test
    void shouldInitializeFromDatabaseOnlyWhenCounterIsMissing() {
        when(repository.incrementIfPresent(1001L)).thenReturn(null);
        when(mapper.selectReadCountById(1001L)).thenReturn(40L);
        when(repository.initializeAndIncrement(1001L, 40L)).thenReturn(41L);

        assertThat(service.increment(1001L)).isEqualTo(41L);
        verify(repository).initializeAndIncrement(1001L, 40L);
    }

    @Test
    void shouldReturnPersistedCountWhenRedisIncrementFails() {
        when(repository.incrementIfPresent(1001L)).thenThrow(new RedisConnectionFailureException("offline"));
        when(mapper.selectReadCountById(1001L)).thenReturn(40L);

        assertThat(service.increment(1001L)).isEqualTo(40L);
    }

    @Test
    void shouldNotRetryDatabaseFailureAsRedisFailure() {
        when(repository.incrementIfPresent(1001L)).thenReturn(null);
        when(mapper.selectReadCountById(1001L))
                .thenThrow(new DataAccessResourceFailureException("mysql offline"));

        assertThatThrownBy(() -> service.increment(1001L))
                .isInstanceOf(DataAccessResourceFailureException.class);
        verify(mapper, times(1)).selectReadCountById(1001L);
    }
}
