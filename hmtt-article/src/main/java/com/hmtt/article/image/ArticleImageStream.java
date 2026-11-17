package com.hmtt.article.image;

import java.io.InputStream;
import java.io.IOException;

/** 已发布图片的元数据及可关闭对象流。 */
public record ArticleImageStream(InputStream body, String contentType, long size) implements AutoCloseable {
    /** 关闭底层 OSS 响应，释放连接。 */
    @Override public void close() throws IOException { body.close(); }
}
