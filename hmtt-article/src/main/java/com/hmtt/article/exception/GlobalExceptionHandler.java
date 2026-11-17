package com.hmtt.article.exception;

import com.hmtt.common.web.Result;
import com.hmtt.article.image.ArticleImageUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 将文章服务异常转换为统一 API 响应。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 处理不存在或不可公开读取的文章。 */
    @ExceptionHandler(ArticleNotFoundException.class)
    public ResponseEntity<Result<Void>> handleNotFound(ArticleNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Result.failure(HttpStatus.NOT_FOUND.value(), exception.getMessage()));
    }

    @ExceptionHandler(ArticleImageUnavailableException.class)
    public ResponseEntity<Result<Void>> handleImageUnavailable(ArticleImageUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Result.failure(HttpStatus.SERVICE_UNAVAILABLE.value(), exception.getMessage()));
    }

    /** 处理客户端提供的非法分页参数。 */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Result<Void>> handleBadRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(Result.failure(HttpStatus.BAD_REQUEST.value(), exception.getMessage()));
    }

    /** 处理未预期系统异常，并避免向调用方泄露内部信息。 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnexpected(Exception exception) {
        LOGGER.error("未处理的文章服务异常", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.failure(HttpStatus.INTERNAL_SERVER_ERROR.value(), "系统繁忙，请稍后重试"));
    }
}
