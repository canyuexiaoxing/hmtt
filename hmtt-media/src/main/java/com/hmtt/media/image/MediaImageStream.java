package com.hmtt.media.image;

import java.io.InputStream;
import java.io.IOException;

/** 携带预览元数据并持有必须关闭的对象流。 */
public record MediaImageStream(InputStream body, String contentType, long size) implements AutoCloseable {
    /** 关闭底层 OSS 响应，释放连接。 */
    @Override public void close() throws IOException { body.close(); }
}
