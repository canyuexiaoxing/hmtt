package com.hmtt.media.security;

import com.hmtt.media.exception.MediaAccessDeniedException;

/**
 * 当前请求经网关确认后传入媒体服务的身份信息。
 *
 * @param userId 当前用户 ID
 * @param role   当前用户角色
 */
public record CurrentPrincipal(Long userId, CurrentUserRole role) {

    /**
     * 确认当前调用人具备人工审核权限。
     */
    public void requireAuditor() {
        if (role != CurrentUserRole.AUDITOR) {
            throw new MediaAccessDeniedException("当前用户没有审核权限");
        }
    }
}
