package com.hmtt.common.web;

/**
 * 统一 API 响应对象。
 *
 * <p>所有服务通过相同的 code、message 和 data 结构返回结果，
 * 便于前端统一处理成功响应和业务异常。</p>
 *
 * @param <T> 响应数据类型
 */
public class Result<T> {

    private static final int SUCCESS_CODE = 0;
    private static final String SUCCESS_MESSAGE = "success";

    private final int code;
    private final String message;
    private final T data;

    private Result(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    /**
     * 创建成功响应。
     *
     * @param data 响应数据
     * @param <T>  响应数据类型
     * @return 成功响应
     */
    public static <T> Result<T> success(T data) {
        return new Result<>(SUCCESS_CODE, SUCCESS_MESSAGE, data);
    }

    /**
     * 创建失败响应。
     *
     * @param code    业务错误码
     * @param message 可向调用方展示的错误信息
     * @param <T>     响应数据类型
     * @return 不携带业务数据的失败响应
     */
    public static <T> Result<T> failure(int code, String message) {
        return new Result<>(code, message, null);
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public T getData() {
        return data;
    }
}
