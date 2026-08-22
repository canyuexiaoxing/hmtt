package com.hmtt.media.exception;

/**
 * 当前身份已确认但不具备目标操作权限。
 */
public class MediaAccessDeniedException extends RuntimeException {

    public MediaAccessDeniedException(String message) {
        super(message);
    }
}
