package com.hmtt.article.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.article.domain.entity.ArticleInfo;
import com.hmtt.article.mapper.ArticleInfoMapper;
import com.hmtt.article.repository.ArticleReadCountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ArticleReadCountIntegrationTest {
    @Autowired private ArticleReadCountService service;
    @Autowired private ArticleReadCountRepository repository;
    @Autowired private ArticleInfoMapper mapper;
    @Autowired private StringRedisTemplate redis;

    @Test
    void shouldCountConcurrentFirstReadsExactlyOnceEach() throws Exception {
        ArticleInfo article = new ArticleInfo();
        article.setId(IdWorker.getId());
        article.setSourceMediaArticleId(IdWorker.getId());
        article.setAuthorId(2001L);
        article.setChannelId(1L);
        article.setTitle("并发计数测试");
        article.setContent("正文");
        article.setStatus("PUBLISHED");
        article.setPublishTime(LocalDateTime.now());
        mapper.insert(article);
        long id = article.getId();
        try {
            redis.delete(repository.totalKey(id));
            repository.removeDirty(id);
            int workers = 20;
            CountDownLatch gate = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(workers);
            try {
                List<Future<Long>> results = new ArrayList<>();
                for (int i = 0; i < workers; i++) {
                    results.add(executor.submit(() -> {
                        gate.await();
                        return service.increment(id);
                    }));
                }
                gate.countDown();
                for (Future<Long> result : results) {
                    assertThat(result.get()).isBetween(1L, 20L);
                }
            } finally {
                executor.shutdownNow();
            }
            assertThat(repository.getTotal(id)).isEqualTo(20L);
            assertThat(redis.opsForSet().isMember(repository.dirtyKey(), Long.toString(id))).isTrue();
        } finally {
            redis.delete(repository.totalKey(id));
            repository.removeDirty(id);
            mapper.deleteById(id);
        }
    }
}
