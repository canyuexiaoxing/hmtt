package com.hmtt.article.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** 文章详情缓存与阅读量同步的运行参数。 */
@ConfigurationProperties(prefix = "hmtt.article")
public class ArticleCacheProperties {

    private final Cache cache = new Cache();
    private final ReadCount readCount = new ReadCount();

    public Cache getCache() {
        return cache;
    }

    public ReadCount getReadCount() {
        return readCount;
    }

    /** 详情缓存和重建锁的有效期。 */
    public static class Cache {
        private Duration detailTtl = Duration.ofMinutes(30);
        private Duration detailTtlJitter = Duration.ofMinutes(5);
        private Duration emptyTtl = Duration.ofMinutes(2);
        private Duration rebuildLockTtl = Duration.ofSeconds(10);

        public Duration getDetailTtl() { return detailTtl; }
        public void setDetailTtl(Duration detailTtl) { this.detailTtl = detailTtl; }
        public Duration getDetailTtlJitter() { return detailTtlJitter; }
        public void setDetailTtlJitter(Duration detailTtlJitter) { this.detailTtlJitter = detailTtlJitter; }
        public Duration getEmptyTtl() { return emptyTtl; }
        public void setEmptyTtl(Duration emptyTtl) { this.emptyTtl = emptyTtl; }
        public Duration getRebuildLockTtl() { return rebuildLockTtl; }
        public void setRebuildLockTtl(Duration rebuildLockTtl) { this.rebuildLockTtl = rebuildLockTtl; }
    }

    /** 阅读计数过期与批量同步参数。 */
    public static class ReadCount {
        private Duration counterTtl = Duration.ofDays(7);
        private Duration syncDelay = Duration.ofSeconds(30);
        private int syncBatchSize = 200;

        public Duration getCounterTtl() { return counterTtl; }
        public void setCounterTtl(Duration counterTtl) { this.counterTtl = counterTtl; }
        public Duration getSyncDelay() { return syncDelay; }
        public void setSyncDelay(Duration syncDelay) { this.syncDelay = syncDelay; }
        public int getSyncBatchSize() { return syncBatchSize; }
        public void setSyncBatchSize(int syncBatchSize) { this.syncBatchSize = syncBatchSize; }
    }
}
