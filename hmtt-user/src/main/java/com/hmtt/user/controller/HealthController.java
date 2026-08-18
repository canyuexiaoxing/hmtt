package com.hmtt.user.controller;

import com.hmtt.common.web.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户服务健康检查接口。
 *
 * <p>用于人工检查、容器编排平台和监控系统判断服务是否可访问。</p>
 */
@RestController
public class HealthController {

    @GetMapping("/health")
    public Result<String> health() {
        return Result.success("hmtt-user ok");
    }
}
