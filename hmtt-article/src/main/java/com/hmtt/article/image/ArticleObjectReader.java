package com.hmtt.article.image;

import java.io.InputStream;

/** 图片读取的存储边界，测试可以替换为本地桩。 */
public interface ArticleObjectReader {
    /** 打开私有对象，返回的流由调用方负责关闭。 */
    InputStream open(String key);
}
