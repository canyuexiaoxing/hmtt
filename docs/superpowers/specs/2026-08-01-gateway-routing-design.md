# Gateway Routing Design

## Goal

建立 `hmtt-gateway` 作为黑马头条本地开发环境的唯一 HTTP 入口，并验证认证请求能通过 Nacos 服务发现转发到 `hmtt-user`。

## Scope

本期只交付网关启动、服务注册、显式认证路由和基础跨域支持。

不包含 JWT 全局鉴权、Sentinel 限流、验证码、注册、找回密码和灰度路由。这些能力将在路由链路稳定后独立实现。

## Architecture

```text
Apifox / frontend
        |
        v
hmtt-gateway :51800
        |
        |  lb://hmtt-user (Nacos discovery)
        v
hmtt-user :51801
        |
        +-- MySQL / Redis
```

网关和用户服务均注册到 Nacos 的 `dev` 命名空间、`HMTT_GROUP` 分组。网关不使用自动服务发现路由，避免未设计为外部接口的服务被意外暴露。

## Configuration

`hmtt-gateway` 本地 `application.yml` 只包含应用名、激活环境和 Nacos 连接信息。可变的端口、路由与 CORS 策略统一存放到 Nacos：

- Namespace: `dev`
- Group: `HMTT_GROUP`
- Data ID: `hmtt-gateway.yaml`
- Gateway port: `51800`

唯一公开路由：

```yaml
- id: hmtt-user-auth
  uri: lb://hmtt-user
  predicates:
    - Path=/api/v1/auth/**
```

`lb://hmtt-user` 通过 Spring Cloud LoadBalancer 从 Nacos 解析健康实例。未来用户服务扩容时，路由定义不变。

网关引入 Caffeine 作为 LoadBalancer 的生产缓存实现，避免使用仅适合开发与测试的默认缓存。

## CORS

本地开发允许 `http://localhost:*` 与 `http://127.0.0.1:*` 的浏览器请求，允许 `GET`、`POST`、`PUT`、`DELETE`、`OPTIONS`，允许 `Authorization` 与 `Content-Type` 请求头，并允许携带 Cookie。

生产环境不得使用通配来源与 Cookie 的组合，必须配置明确的前端域名。

## Error Handling

- Nacos 无可用 `hmtt-user` 实例时，网关返回 `503 Service Unavailable`。
- 未匹配任何路由时，网关保持 Spring Cloud Gateway 的 `404 Not Found` 行为。
- 本期认证路由不做 JWT 拦截；登录、刷新和登出接口必须能到达用户服务。

## Verification

1. `hmtt-user` 与 `hmtt-gateway` 均在 Nacos 的 `dev / HMTT_GROUP` 中显示为健康实例。
2. `POST http://localhost:51800/api/v1/auth/login` 使用本地联调账号返回 `200`、Access Token 和 `HttpOnly` Refresh Cookie。
3. 网关关闭时该入口不可访问；只关闭用户服务时网关请求返回 `503`。
4. 编译和网关路由测试通过。
