package com.hmtt.user.controller;

import com.hmtt.common.web.Result;
import com.hmtt.user.domain.UserRole;
import com.hmtt.user.domain.entity.UserAccount;
import com.hmtt.user.domain.vo.InternalUserRoleVO;
import com.hmtt.user.exception.UserNotFoundException;
import com.hmtt.user.mapper.UserAccountMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仅供网关查询当前用户角色的内部接口。
 */
@RestController
@RequestMapping("/internal/users")
public class InternalUserRoleController {

    private final UserAccountMapper userAccountMapper;

    public InternalUserRoleController(UserAccountMapper userAccountMapper) {
        this.userAccountMapper = userAccountMapper;
    }

    /**
     * 查询可用用户的当前角色。
     *
     * @param userId 用户主键
     * @return 用户主键和已验证的角色名称
     */
    @GetMapping("/{userId}/role")
    public Result<InternalUserRoleVO> findRole(@PathVariable("userId") Long userId) {
        UserAccount user = userAccountMapper.selectById(userId);
        if (user == null || user.getStatus() != 1 || user.getDeleted() != 0) {
            throw new UserNotFoundException("用户不存在或不可用");
        }

        UserRole role = UserRole.fromValue(user.getRole());
        return Result.success(new InternalUserRoleVO(user.getId(), role.name()));
    }
}
