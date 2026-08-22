package com.hmtt.user.domain.vo;

/**
 * 用户服务提供给内部调用方的当前角色信息。
 *
 * @param userId 用户主键
 * @param role   当前角色名称
 */
public record InternalUserRoleVO(Long userId, String role) {
}
