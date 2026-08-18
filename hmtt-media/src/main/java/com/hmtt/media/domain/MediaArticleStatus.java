package com.hmtt.media.domain;

/**
 * 稿件的有限状态集合，禁止使用任意字符串绕过状态机。
 */
public enum MediaArticleStatus {
    DRAFT,
    PENDING,
    REJECTED,
    APPROVED
}
