package com.hmtt.article.job;

import com.hmtt.article.config.ArticleCacheProperties;
import com.hmtt.article.mapper.ArticleInfoMapper;
import com.hmtt.article.repository.ArticleReadCountRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ArticleReadCountSyncJobTest {
    private final ArticleReadCountRepository repository = mock(ArticleReadCountRepository.class);
    private final ArticleInfoMapper mapper = mock(ArticleInfoMapper.class);
    private final ArticleReadCountSyncJob job = new ArticleReadCountSyncJob(repository, mapper,
            new ArticleCacheProperties());

    @Test
    void shouldKeepDirtyMemberWhenCounterChangesDuringSync() {
        when(repository.scanDirty(200)).thenReturn(List.of(1001L));
        when(repository.getTotal(1001L)).thenReturn(120L);
        when(repository.clearDirtyIfUnchanged(1001L, 120L)).thenReturn(false);

        assertThat(job.syncDirtyCounts()).isEqualTo(1);
        verify(mapper).updateReadCountMax(1001L, 120L);
        verify(repository).clearDirtyIfUnchanged(1001L, 120L);
    }

    @Test
    void shouldRemoveOrphanDirtyMemberAndContinueBatch() {
        when(repository.scanDirty(200)).thenReturn(List.of(1001L, 1002L));
        when(repository.getTotal(1001L)).thenReturn(null);
        when(repository.getTotal(1002L)).thenReturn(8L);

        assertThat(job.syncDirtyCounts()).isEqualTo(1);
        verify(repository).removeDirty(1001L);
        verify(mapper).updateReadCountMax(1002L, 8L);
    }

    @Test
    void shouldContinueAfterOneDatabaseFailureAndKeepItsDirtyMember() {
        when(repository.scanDirty(200)).thenReturn(List.of(1001L, 1002L));
        when(repository.getTotal(1001L)).thenReturn(5L);
        when(repository.getTotal(1002L)).thenReturn(8L);
        when(mapper.updateReadCountMax(1001L, 5L)).thenThrow(new IllegalStateException("db unavailable"));

        assertThat(job.syncDirtyCounts()).isEqualTo(1);
        verify(repository, never()).clearDirtyIfUnchanged(1001L, 5L);
        verify(mapper).updateReadCountMax(1002L, 8L);
    }
}
