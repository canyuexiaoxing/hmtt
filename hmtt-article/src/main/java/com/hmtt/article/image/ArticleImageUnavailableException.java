package com.hmtt.article.image;

/** 向调用方提供不含对象路径和凭据的图片不可用错误。 */
public class ArticleImageUnavailableException extends RuntimeException {
    public ArticleImageUnavailableException() { super("图片暂时不可用"); }
}
