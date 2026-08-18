# hmtt-user BCrypt 密码组件设计

## 1. 目标

为 `hmtt-user` 增加一个独立的密码编码组件，用于后续手机号加密码登录。

本阶段只实现：

- 引入 Spring Security Crypto。
- 创建 `PasswordService`。
- 使用 `BCryptPasswordEncoder` 生成密码哈希。
- 使用 `BCryptPasswordEncoder` 校验原始密码和密码哈希。
- 编写单元测试验证密码组件行为。

本阶段不实现：

- 登录接口。
- 注册接口。
- JWT。
- Redis 登录态。
- 数据库读写。
- 短信验证码。

## 2. 技术选择

使用 Spring Security 的 `BCryptPasswordEncoder`。

选择原因：

- BCrypt 在 Java 企业项目中非常常见，资料多，排错成本低。
- Spring Security 原生支持，使用成熟。
- BCrypt 自带随机盐，同一个密码每次生成的哈希不同。
- 生成结果中包含算法版本、cost、盐和哈希，数据库保存一个字符串即可。

约束：

- 不保存明文密码。
- 不使用 MD5、SHA-1、SHA-256 直接哈希密码。
- 不自己手写加盐逻辑。
- 日志中不打印原始密码和完整哈希。

## 3. 模块边界

代码放在 `hmtt-user` 服务：

```text
com.hmtt.user.security
└── PasswordService.java
```

测试放在：

```text
com.hmtt.user.security
└── PasswordServiceTest.java
```

`PasswordService` 是后续登录 Service 的依赖。Controller、Mapper、JWT、Redis 都不直接处理密码哈希细节。

## 4. 接口设计

`PasswordService` 提供两个方法：

```java
String encode(String rawPassword);

boolean matches(String rawPassword, String encodedPassword);
```

语义：

- `encode`：把用户输入的原始密码变成 BCrypt 哈希字符串。
- `matches`：判断原始密码是否匹配数据库中的 BCrypt 哈希。

参数约定：

- `rawPassword` 不能为 `null`。
- `encodedPassword` 不能为 `null`。
- 空字符串是否允许由后续请求参数校验负责，本组件只负责哈希和匹配。

## 5. 依赖设计

`hmtt-user/pom.xml` 增加：

```xml
<dependency>
    <groupId>org.springframework.security</groupId>
    <artifactId>spring-security-crypto</artifactId>
</dependency>
```

版本由父 POM 导入的 Spring Boot BOM 管理，子 POM 不写版本。

## 6. 测试设计

测试覆盖：

- 正确密码可以匹配自己生成的哈希。
- 错误密码不能匹配。
- 同一个密码连续编码两次，生成的哈希不相同。
- 生成的哈希以 BCrypt 标识开头，例如 `$2a$`、`$2b$` 或 `$2y$`。

测试不启动 Spring 容器，不连接 MySQL，不依赖 Docker 和 Nacos。

## 7. 验收标准

执行：

```powershell
mvn -pl hmtt-user -Dtest=PasswordServiceTest test
```

预期：

- `PasswordServiceTest` 通过。

执行：

```powershell
mvn -pl hmtt-user -am test
```

预期：

- `ResultTest` 通过。
- `UserAccountMapperTest` 通过。
- `PasswordServiceTest` 通过。

## 8. 后续衔接

下一阶段实现用户密码登录 Service 时，使用：

```java
passwordService.matches(request.getPassword(), userAccount.getPasswordHash())
```

密码校验成功后，再继续生成 JWT 和写入 Redis 登录态。
