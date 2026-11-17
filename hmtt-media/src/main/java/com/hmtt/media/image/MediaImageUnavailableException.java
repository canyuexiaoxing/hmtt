package com.hmtt.media.image;

/** 对象存储暂时不可用，响应不得包含底层异常或对象标识。 */
public class MediaImageUnavailableException extends RuntimeException {
    /** 创建可安全返回客户端的固定错误。 */
    public MediaImageUnavailableException() { super("图片暂时不可用"); }
}
