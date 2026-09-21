# hmtt-user 面试题库

## 1. 用户模块当前完成了哪些认证能力？

当前完成手机号密码登录、短信验证码登录、手机号验证码注册、手机号验证码重置密码、刷新 Access Token 和退出登录。入口在 `AuthController`，业务编排在 `AuthServiceImpl` 或对应的注册、重置服务，账号数据来自 `user_account` 表，表结构由 Flyway 的 `V1__create_user_account.sql` 管理。

登录成功后返回短期 Access Token 和公开用户信息，Refresh Token 不直接放在响应 JSON，而是写入浏览器 Cookie。

## 2. 为什么密码使用 BCrypt，不使用 MD5 或普通 SHA-256？

密码是低熵输入，常见密码可以被字典和 GPU 快速尝试。`PasswordService` 使用 `BCryptPasswordEncoder`，它是专门为密码设计的慢哈希，并且每次编码都会带盐；同样的密码也会生成不同摘要。

数据库只保存 `password_hash`，登录时调用 `matches` 校验，绝不保存或返回明文密码。SHA-256 在这里用于 Refresh Token 摘要，不用于用户密码。

## 3. Access Token 和 Refresh Token 为什么要分开？

Access Token 是 RS256 签名的 JWT，默认有效期 30 分钟，放在前端运行内存并通过 `Authorization: Bearer` 发送，方便网关快速校验。Refresh Token 有效期 7 天，随机性更强，放到 `HttpOnly` Cookie，主要用来换取新的短期 Token。

这样即使 Access Token 泄露，暴露窗口也受 30 分钟限制；长期凭证不会被前端 JavaScript 直接读取。代价是需要多一套刷新与会话管理逻辑，但这是更常见的企业 Web 认证折中。

## 4. JWT 中实际放了什么？为什么不放手机号、角色等更多信息？

`JwtTokenService.issue` 当前只放用户 ID 到 `sub`、会话 ID 到 `jti`，以及 `iat` 和 `exp` 两个时间字段，并用 RSA 私钥按 RS256 签名。字段越多，泄露时暴露的信息越多，也会让权限变更后的旧 Token 更难处理。

网关用公钥校验签名与有效期，然后再查 Redis 会话，真正把“Token 还没过期但用户已退出”这种情况拦住。

## 5. 为什么选择 RS256，而不是对称密钥 HS256？

RS256 中用户服务用私钥签发，网关只持有公钥验证。这样网关被攻破时，攻击者不能用公钥伪造 Token。对于多服务架构，签发权和验签权分离比把同一份对称密钥散落到多个服务更合适。

本地私钥路径通过 `HMTT_AUTH_JWT_PRIVATE_KEY_PATH` 注入，不能写进 Git；网关配置的是对应公钥路径。

## 6. Refresh Token 为什么要存在 Redis 中，还要保存哈希？

Redis 会话以 `hmtt:auth:session:{sessionId}` 保存用户 ID、Refresh Token 哈希、创建时间和绝对过期时间。服务端因此能主动删除会话，实现立即登出；而只用 JWT 做不到立即失效。

Redis 不保存完整 Refresh Token，只保存其 SHA-256 摘要。即使 Redis 内容意外暴露，也不能直接拿到可用的长期凭证。

## 7. 刷新 Token 时为什么要轮换，而不是一直使用同一个？

`AuthServiceImpl.refresh` 在校验旧 Token 后生成新 Token，并通过 Redis Lua 脚本原子替换旧摘要。旧 Token 随即失效，能缩短被窃取的 Refresh Token 被重复利用的时间。

Lua 条件更新还避免两个并发刷新请求都成功，导致同一会话出现两个有效 Refresh Token。

## 8. 退出登录代码实际上做了什么？旧 Access Token 为什么可能还能被解析？

`logout` 先解析 Access Token 得到 `sessionId`，然后删除对应 Redis 会话。JWT 本身无法被服务端“删除”，所以如果某处只校验 JWT 签名，它在到期前仍能被解析。

本项目由网关在验签后继续检查 Redis 会话，因此退出后旧 Token 再经过网关会因会话不存在而立即返回 401。

## 9. 为什么“账号不存在”和“密码错误”要返回相同提示？

`validatePasswordLogin` 对账号不存在、已删除、密码为空和密码不匹配统一返回“账号或密码错误”。这样攻击者不能利用提示批量枚举哪些手机号已经注册。

账号已禁用则单独返回“账号已禁用”，因为此时用户已经完成身份校验，业务上需要给出可理解的状态反馈。

## 10. 用户服务如何管理数据库变更？

使用 Flyway，在服务启动时读取 `classpath:db/migration` 的迁移脚本，并将执行历史记录在数据库的 `flyway_schema_history`。配置开启 `validate-on-migrate`，禁止 `clean`，也禁止乱序迁移。

这样建表和后续加字段有版本记录，团队成员通过同一套 SQL 初始化本地环境，而不是靠 DataGrip 手工改表。

## 11. 你在用户服务本地启动时遇到过什么问题？

实际遇到过 51801 端口被旧 Java 进程占用，Spring 最上层只显示 `Error starting ApplicationContext`。排查时不能只看那一行，而要继续向上找 `Caused by`，并用端口占用信息定位 PID，关闭旧进程或换端口后再启动。

这次问题提醒我：Spring 启动失败的“失败分析标题”不是根因，根因通常在更早出现的异常链里。

## 12. 注册短信验证码为什么放 Redis，而不是 MySQL？

短信验证码是短生命周期、高频读写、天然需要 TTL 的临时数据，放 Redis 可以直接设置 5 分钟过期，并用单独的冷却 Key 限制同一手机号 60 秒内重复发送。MySQL 更适合保存用户账号等持久业务数据，不适合承受这类临时验证码的高频写入和清理。

## 13. 为什么验证码校验后要立即删除？如何避免并发重复使用？

`SmsVerificationServiceImpl` 使用 Redis Lua 脚本把“读取验证码、比较、删除”做成一次原子操作。正确验证码只会成功一次；两个并发注册请求中，只有第一个能拿到成功结果，另一个会得到“验证码无效或已过期”。

## 14. 本地为什么不直接接入真实短信平台？

真实短信平台通常需要企业认证、签名和模板审核，也会产生费用。本地开发先通过 `SmsSender` 接口和 `LocalLoggingSmsSender` 实现日志模拟，把验证码输出到服务端日志；后续接入腾讯云或阿里云时替换发送器实现，不改变验证码、注册和 Controller 业务流程。

## 15. 注册为什么不自动登录？

当前注册接口只负责创建账号，成功后由客户端显式调用登录接口取得 Access Token 和 Refresh Cookie。这样注册与会话签发职责更清楚，也便于后续插入风控、协议确认或人工审核等注册后置流程；如果产品要求一键登录，可以在后续单独设计该流程。

## 16. 短信验证码登录为什么不复用注册接口和 Redis Key？

注册验证码用于“创建账号”，登录验证码用于“验证已有账号身份”。两者分别使用 `/registration-codes`、`/login-codes` 接口，以及 `register`、`login` 前缀的 Redis Key，避免注册验证码被拿去登录，或登录验证码被拿去创建账号。

短信登录成功后不另写 Token 逻辑，而是复用 `AuthServiceImpl` 的会话创建与 Token 签发流程，保证密码登录和短信登录的 Access Token、Refresh Cookie、Redis 会话结构完全一致。

## 17. 重置密码为什么不直接返回新 Token，而是让用户重新登录？

重置密码只负责证明手机号控制权、更新密码摘要，并撤销该账号所有旧会话。它不自动登录，避免把“找回账号”和“签发新设备会话”混在一个接口中，也让客户端明确走一次新密码登录流程。

这样做还便于后续加入图形验证码、风控、设备信任或密码修改通知等环节；这些规则不会反过来影响 Token 签发主流程。

## 18. 密码重置后，为什么需要让所有设备下线？

用户忘记密码可能意味着旧密码已经泄露。只修改 MySQL 中的 `password_hash` 不会让已经签发的 Access Token 或 Refresh Token 自动失效，因此攻击者持有的旧会话仍可能继续使用。

项目为 Redis 会话增加 `hmtt:auth:user-sessions:{userId}` Set 索引。重置成功后，通过 Lua 脚本删除索引中的全部会话 Key；网关下次检查旧 Access Token 对应会话时就会返回 401。

## 19. 重置密码和登录同时发生，会不会产生旧密码登录的新会话？

两条登录路径和重置密码都会通过 `selectByPhoneForUpdate` 锁定同一条 `user_account` 记录。在同一账号上，数据库会让它们串行执行：若旧登录先完成，重置随后会删除它刚创建的会话；若重置先完成，旧密码校验会失败。

这避免了只改密码但遗漏并发登录所创建会话的窗口。验证码本身则由 Redis Lua 脚本原子消费，正确验证码不能并发成功两次。

## 20. MySQL 更新密码和 Redis 删除会话不是一个事务，如何处理一致性？

MySQL 和 Redis 没有被伪装成一个分布式事务。业务先消费验证码，在 MySQL 事务内更新 BCrypt 密码摘要，然后删除 Redis 会话；Redis 删除失败时会抛出异常，接口不会返回成功，MySQL 事务会回滚。

验证码已经消费的极端失败场景需要用户重新获取验证码，这比“密码已改但仍对外声称所有设备已下线”更可控。后续规模扩大后可以加入审计事件和补偿任务增强可观测性。

## 21. 为什么用户模块自动化测试要使用 hmtt_user_test？

集成测试会通过 Flyway 建表、插入账号、更新密码并清理 Redis 会话。如果与开发联调共用 `hmtt_user`，测试清理错误就可能删除真实联调数据。

因此 Maven 测试固定连接 `hmtt_user_test`，Redis 也使用独立逻辑库。测试配置关闭 Nacos 注册并使用专用测试 RSA 私钥，避免依赖 IntelliJ 环境变量或本机绝对路径。这样开发库和测试库即使在同一个 MySQL 容器中，也有明确的数据隔离边界。

