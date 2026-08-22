package com.hmtt.media.security;

import com.hmtt.media.exception.UnauthenticatedPrincipalException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 从网关覆盖后的可信请求头解析当前身份。
 */
@Component
public class CurrentPrincipalResolver {

    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String USER_ROLE_HEADER = "X-User-Role";

    /**
     * 读取并校验用户 ID 与角色；缺失或格式非法时拒绝请求。
     *
     * @param request 当前 HTTP 请求
     * @return 可供业务层使用的可信身份
     */
    public CurrentPrincipal resolve(HttpServletRequest request) {
        Long userId = parseUserId(request.getHeader(USER_ID_HEADER));
        CurrentUserRole role = parseRole(request.getHeader(USER_ROLE_HEADER));
        return new CurrentPrincipal(userId, role);
    }

    private Long parseUserId(String value) {
        if (!StringUtils.hasText(value)) {
            throw new UnauthenticatedPrincipalException("缺少可信用户身份");
        }
        try {
            long userId = Long.parseLong(value);
            if (userId <= 0) {
                throw new NumberFormatException("用户 ID 必须为正数");
            }
            return userId;
        } catch (NumberFormatException exception) {
            throw new UnauthenticatedPrincipalException("可信用户身份非法");
        }
    }

    private CurrentUserRole parseRole(String value) {
        if (!StringUtils.hasText(value)) {
            throw new UnauthenticatedPrincipalException("缺少可信用户角色");
        }
        try {
            return CurrentUserRole.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw new UnauthenticatedPrincipalException("可信用户角色非法");
        }
    }
}
