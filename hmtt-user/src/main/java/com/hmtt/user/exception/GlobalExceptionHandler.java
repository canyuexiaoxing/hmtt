package com.hmtt.user.exception;

import com.hmtt.common.web.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 用户服务统一异常处理器。
 *
 * <p>将可预期的业务异常和参数校验异常转换为统一 API 响应，
 * 避免向调用方暴露服务内部异常堆栈。</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 处理认证失败。
     *
     * @param exception 认证业务异常
     * @return HTTP 401 统一失败响应
     */
    @ExceptionHandler(AuthException.class)
    public ResponseEntity<Result<Void>> handleAuthException(AuthException exception) {
        return ResponseEntity
                .status(HttpStatus.UNAUTHORIZED)
                .body(Result.failure(HttpStatus.UNAUTHORIZED.value(), exception.getMessage()));
    }

    /**
     * 处理验证码发送频率限制。
     */
    @ExceptionHandler(SmsCodeRateLimitException.class)
    public ResponseEntity<Result<Void>> handleSmsCodeRateLimitException(SmsCodeRateLimitException exception) {
        return ResponseEntity
                .status(HttpStatus.TOO_MANY_REQUESTS)
                .body(Result.failure(HttpStatus.TOO_MANY_REQUESTS.value(), exception.getMessage()));
    }

    /**
     * 处理验证码无效、过期等客户端可以修正的失败。
     */
    @ExceptionHandler(SmsVerificationException.class)
    public ResponseEntity<Result<Void>> handleSmsVerificationException(SmsVerificationException exception) {
        return ResponseEntity
                .badRequest()
                .body(Result.failure(HttpStatus.BAD_REQUEST.value(), exception.getMessage()));
    }

    /**
     * 处理手机号已注册等注册冲突。
     */
    @ExceptionHandler(RegistrationException.class)
    public ResponseEntity<Result<Void>> handleRegistrationException(RegistrationException exception) {
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(Result.failure(HttpStatus.CONFLICT.value(), exception.getMessage()));
    }

    /**
     * 处理内部角色查询中不可用的用户。
     *
     * @param exception 用户不可用异常
     * @return HTTP 404 统一失败响应
     */
    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<Result<Void>> handleUserNotFoundException(UserNotFoundException exception) {
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(Result.failure(HttpStatus.NOT_FOUND.value(), exception.getMessage()));
    }

    /**
     * 处理请求参数校验失败。
     *
     * @param exception 参数校验异常
     * @return HTTP 400 统一失败响应
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleValidationException(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .findFirst()
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .orElse("请求参数不正确");

        return ResponseEntity
                .badRequest()
                .body(Result.failure(HttpStatus.BAD_REQUEST.value(), message));
    }

    /**
     * 处理未预期的系统异常。
     *
     * <p>完整异常只记录在服务端日志中，对外返回固定提示，避免泄露内部实现和敏感信息。</p>
     *
     * @param exception 未预期异常
     * @return HTTP 500 统一失败响应
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnexpectedException(Exception exception) {
        LOGGER.error("未处理的系统异常", exception);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.failure(
                        HttpStatus.INTERNAL_SERVER_ERROR.value(),
                        "系统繁忙，请稍后重试"
                ));
    }
}
