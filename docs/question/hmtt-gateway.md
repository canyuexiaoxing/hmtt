# hmtt-gateway 面试题库

## 1. 网关在当前项目里承担什么职责？

`hmtt-gateway` 是前端进入后端的统一入口。它根据路径把请求转发到 Nacos 中注册的服务，并在转发前完成 Access Token 校验、Redis 会话检查、公开接口白名单和 CORS 处理。

业务规则仍然属于 user、media、article 服务。网关负责横向能力，不能变成承载所有业务逻辑的“大服务”。

## 2. `uri: lb://hmtt-user` 中的 `lb://` 是什么意思？

`lb://` 表示通过 Spring Cloud LoadBalancer 按服务名选择实例，不是一个普通 URL。`hmtt-user` 启动后向 Nacos 注册，网关从 Nacos 的服务列表中找到一个可用实例并转发。

本地通常只有一个实例；线上有多个 `hmtt-user` 实例时，它们会以同一服务名出现，网关再从中做负载均衡。

## 3. 路由的 `Path=/api/v1/auth/**` 是不是和 `lb://hmtt-user` 冲突？

不冲突。`Path` 是“什么请求匹配这条规则”，`lb://hmtt-user` 是“匹配后转发给谁”。例如 `/api/v1/auth/login` 先匹配路径，再由服务发现找到 user 服务实例。

当前还配置了 `/api/v1/articles` 和 `/api/v1/articles/**` 转发到 `hmtt-article`。

## 4. 网关如何做鉴权？

`GatewayAuthenticationFilter` 先判断请求是否匹配公开端点；非公开请求必须携带 Bearer Token。`GatewayAccessTokenVerifier` 用 RSA 公钥验签并解析用户 ID、会话 ID，之后 `GatewayLoginSessionRepository` 到 Redis 检查会话是否存在且用户一致。

校验通过后，网关才将身份信息作为内部请求头透传给下游服务。下游信任的是经过网关校验的身份，而不是让客户端随意传一个用户 ID。

## 5. 为什么只校验 JWT 签名不够，还要查 Redis？

JWT 在有效期内签名正确就会通过，但用户登出、管理员禁用会话或发现凭证泄露时，服务端无法修改已经签发的 JWT。Redis 会话是服务端可撤销状态；网关查不到会话就拒绝请求。

这是“短期无状态 Token + 可撤销服务端会话”的组合，牺牲一次 Redis 查询，换来即时登出能力。

## 6. 白名单是如何配置的？为什么 GET 文章接口可以公开？

`hmtt.gateway.auth.public-endpoints` 中维护请求方法和路径，例如登录、刷新 Token 以及 `GET /api/v1/articles/**`。过滤器使用 `AntPathMatcher` 匹配路径，避免只做字符串完全相等而漏掉文章详情页。

文章阅读本身是公开场景，因此放行 GET；写操作不在白名单中，仍要经过鉴权。这也是为什么不能简单按“/articles 路径全部公开”。

## 7. `globalcors` 解决什么问题？

浏览器前端和网关端口不同，就属于跨域请求。`globalcors` 允许本地 `localhost`、`127.0.0.1` 前端来源访问，并显式允许 `Authorization`、`Content-Type` 等请求头以及 `OPTIONS` 预检请求。

它处理的是浏览器安全策略，不负责路由；路由由 `routes` 配置负责。生产环境不能保留过宽的 `localhost:*` 规则，应改成明确前端域名。

## 8. `OPTIONS` 预检请求和 `max-age: 3600` 是什么？

浏览器在发送带 Authorization 等非简单请求前，可能先发一个 `OPTIONS`，询问服务器是否允许方法、来源和请求头。`max-age: 3600` 表示这个预检结果可以缓存一小时，减少每次请求前的额外往返。

## 9. Nacos 的 namespace、group、服务名分别解决什么问题？

服务名例如 `hmtt-user` 用于发现和负载均衡；namespace 例如 `dev` 隔离开发、测试、生产环境；group 例如 `HMTT_GROUP` 用于同一 namespace 内进一步组织配置。三者不是一回事，配错 namespace 或 group 时，服务可能启动了但彼此发现不到。

## 10. 网关启动时遇到过什么实际问题？

网关读取 JWT 公钥路径使用环境变量 `HMTT_AUTH_JWT_PUBLIC_KEY_PATH`。在 IntelliJ 运行配置里设置过变量，不代表独立终端启动 Maven 时也自动拥有这个变量；终端缺失时会把占位符当作路径，最终报文件不存在。

解决方式是在对应启动环境显式设置变量，并保持公钥文件在本机私密目录中。这个问题说明配置要区分“IDE 运行配置”和“系统或进程环境变量”。

## 11. 为什么网关内部调用 user 服务要使用 `@LoadBalanced WebClient.Builder`？

网关需要访问 `http://hmtt-user/internal/users/{userId}/role`，其中 `hmtt-user` 是 Nacos 服务名，不是可由 DNS 直接解析的真实主机。Spring Cloud LoadBalancer 会在 `WebClient.Builder` 阶段加上服务实例选择能力，再由 Builder 构建 WebClient。

项目曾错误地把 `@LoadBalanced` 标在已构建的 `WebClient` 上。单元测试 Mock 了角色客户端，未覆盖真实服务名解析；联调前检查后改为注入 `@LoadBalanced WebClient.Builder`。这个问题说明涉及服务发现的代码必须既测业务分支，也测真实基础设施边界。
