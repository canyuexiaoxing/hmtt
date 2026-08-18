# 本地 JWT 私钥

`hmtt-user` 使用 RS256 签发 Access Token。私钥只在用户服务本地或部署环境保存，不能提交到 Git、Nacos 配置或聊天记录中。

## 生成本地私钥

当前本机开发私钥已由项目初始化过程生成在：

```text
E:\workp\hmsc\hmtt-user\.local-secrets\hmtt-user-rs256-private.der
```

该文件是 3072 位 RSA PKCS#8 DER 私钥，`.local-secrets` 已被 Git 忽略。PowerShell 5.1 自带的 .NET 加密 API 不能直接导出 PKCS#8，因此不要使用 `ExportPkcs8PrivateKey()` 作为生成命令。

如果需要轮换本地开发私钥，创建一个临时 Java 文件并运行下面代码：

```java
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;

public class GenerateLocalRsaKey {
    public static void main(String[] args) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072);
        Files.write(Path.of(args[0]), generator.generateKeyPair().getPrivate().getEncoded());
    }
}
```

编译并执行时把输出路径指定为：

```text
E:\workp\hmsc\hmtt-user\.local-secrets\hmtt-user-rs256-private.der
```

临时 Java 源码和 `.class` 文件在生成后应删除，避免误提交。

## IntelliJ 运行配置

打开 `运行 -> 编辑配置 -> hmtt-user -> 环境变量`，添加：

```text
HMTT_AUTH_JWT_PRIVATE_KEY_PATH=E:\workp\hmsc\hmtt-user\.local-secrets\hmtt-user-rs256-private.der
```

生产环境由 CI/CD 或密钥管理服务把私钥以只读文件挂载到容器，再设置同名环境变量指向容器内路径。不要将私钥值直接写入 Docker Compose、Nacos 或代码。
