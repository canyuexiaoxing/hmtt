package com.hmtt.media.image;

import java.io.InputStream;

/** 隔离 OSS SDK 的上传、读取边界，自动化测试不访问真实 Bucket。 */
public interface MediaObjectStore {
    void put(String key, InputStream body, long size, String contentType);
    InputStream open(String key);
}
