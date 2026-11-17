package com.hmtt.media.exception;

import com.hmtt.common.web.Result;
import com.hmtt.media.image.MediaImageUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * 将媒体服务可预期的身份、权限和业务错误统一转换为 API 响应。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 统一 multipart 解析阶段的文件或请求超限响应，避免返回另一种错误结构。 */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Result<Void>> handleOversizeUpload(MaxUploadSizeExceededException exception) {
        return failure(HttpStatus.PAYLOAD_TOO_LARGE, "图片文件或上传请求超过大小限制");
    }

    /**
     * 返回缺失或非法可信身份导致的未认证响应。
     */
    @ExceptionHandler(UnauthenticatedPrincipalException.class)
    public ResponseEntity<Result<Void>> handleUnauthenticated(UnauthenticatedPrincipalException exception) {
        return failure(HttpStatus.UNAUTHORIZED, exception.getMessage());
    }

    /**
     * 返回角色不足导致的禁止访问响应。
     */
    @ExceptionHandler(MediaAccessDeniedException.class)
    public ResponseEntity<Result<Void>> handleAccessDenied(MediaAccessDeniedException exception) {
        return failure(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    /**
     * 返回稿件状态、归属等业务规则拒绝响应。
     */
    @ExceptionHandler(MediaArticleException.class)
    public ResponseEntity<Result<Void>> handleMediaArticle(MediaArticleException exception) {
        return failure(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    private ResponseEntity<Result<Void>> failure(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Result.failure(status.value(), message));
    }

    /** 将存储故障转换为脱敏的可重试响应。 */
    @ExceptionHandler(MediaImageUnavailableException.class)
    public ResponseEntity<Result<Void>> handleImageUnavailable(MediaImageUnavailableException exception) {
        return failure(HttpStatus.SERVICE_UNAVAILABLE, "图片暂时不可用");
    }
}
