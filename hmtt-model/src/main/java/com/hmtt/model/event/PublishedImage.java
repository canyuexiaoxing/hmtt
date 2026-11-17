package com.hmtt.model.event;

/** 发布事件携带的不可变图片快照，不包含临时访问链接或凭据。 */
public record PublishedImage(Long imageId, String objectKey, String contentType, long sizeBytes) {
    public PublishedImage(Long imageId, String objectKey, String contentType) {
        this(imageId, objectKey, contentType, 0L);
    }
}
