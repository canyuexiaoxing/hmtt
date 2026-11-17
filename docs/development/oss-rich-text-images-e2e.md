# OSS 富文本图片端到端联调记录

验证日期：2026-11-17（Asia/Shanghai）。本记录区分真实 HTTP 联调、自动化测试和未验证事项。

## 1. 环境与范围

- 工作树：`E:\workp\hmsc\.worktrees\oss-rich-text-images`，分支 `codex/oss-rich-text-images`。
- JDK 17；复用现有 MySQL、Redis、RabbitMQ、Nacos 容器，不创建新的业务库、不清空开发数据。
- 四个业务服务通过命令在后台启动；所有业务联调请求经网关 `http://127.0.0.1:51800`。
- 联调结束后，已按进程清单核对身份并关闭本次启动的四个 Java 进程，释放业务端口；基础容器保持运行，后续可从 IntelliJ 启动。
- Nacos：namespace ID `dev`、group `HMTT_GROUP`。仅为本次本机启动将服务注册地址设置为 `127.0.0.1`。
- OSS：北京 `cn-beijing`，Bucket `hmsccanyuexiaoxing`。凭据从本机运行配置传入进程，不记录在本文。
- 真实 OSS 接口用于上传、作者预览和发布后的匿名读图；未用测试桩替代真实 OSS。

## 2. 有效图片的完整流程

正式验收使用生成的有效 1×1 PNG（69 字节）。通过同一图片 ID 依次验证未发布、已发布两种访问状态。

| 验收项 | 实际结果 |
| --- | --- |
| 作者、审核员分别密码登录 | HTTP 200，成功签发 Token；Token 未写入记录 |
| 匿名上传 | HTTP 401 |
| 作者上传到真实 OSS | HTTP 200，图片状态 READY |
| 作者预览 | HTTP 200，字节与原图一致，响应包含 no-store |
| 其他用户预览 | HTTP 403 |
| 匿名访问作者预览接口 | HTTP 401 |
| 未发布图片通过公开读图接口访问 | HTTP 404 |
| 创建 RICH_HTML 草稿并提交审核 | HTTP 200 |
| 普通用户尝试通过审核 | HTTP 403 |
| 审核员通过审核 | HTTP 200 |
| Outbox 投递与文章消费 | Outbox PUBLISHED、retry_count=0；公开文章 PUBLISHED |
| 匿名读取公开详情 | HTTP 200，正文包含稳定的站内图片地址，无 OSS 域名或签名参数 |
| 第二次读取详情 | HTTP 200，图片正文保持一致，覆盖详情缓存读取路径 |
| 匿名读取已发布图片 | HTTP 200、image/png、inline；字节与原图一致 |
| 匿名直接读取 OSS 对象 | HTTP 403，无法绕过业务服务直接读取私有对象 |
| 文章与图片关联 | 数据库中对应关联数为 1 |

本次有效样本的标识：

- 图片 ID：`2122369546666151937`。
- 作者稿件 ID：`2122369547928637441`。
- 公开文章 ID：`2122369551539900417`。
- 标题：`OSS图片联调 20261117-004146`。
- 公开图片地址：`/api/v1/articles/images/2122369546666151937`。

未删除本次创建的测试对象和稿件。第一次链路使用的 68 字节 PNG 样本有 CRC 错误，随后已换成上述有效 PNG 重跑；首次样本及其稿件也保留在开发环境，不作为图片可正常展示的验收依据。

## 3. 真实 HTTP 边界验证

以下检查未产生额外的成功上传对象或成功草稿。

| 请求 | 实际结果 |
| --- | --- |
| 上传 SVG | HTTP 400 |
| PNG 内容伪装成 image/jpeg | HTTP 400 |
| 上传空文件 | HTTP 400 |
| 上传 1 MiB + 1 字节的无效图片内容 | HTTP 400，确认超过旧的 1 MiB 限制后能进入业务格式校验 |
| 上传 5 MiB + 1 字节的文件 | HTTP 413，由 multipart 文件上限拦截 |
| 富文本直接引用外部 img src | HTTP 400 |
| 富文本引用不存在的图片 ID | HTTP 403 |
| 公开读取不存在的图片 ID | HTTP 404 |

注意：业务层格式/大小校验可能返回 400，multipart 在进入 Controller 前拒绝超限文件时返回 413。现有 API 文档中将所有大小错误概括为 400 的描述需要在功能文档整理时区分这两种情况。

## 4. 本次定位并处理的问题

### Java NIO 临时套接字导致启动失败

首次从本执行环境后台启动时，Tomcat、Netty、Nacos 均出现 `Unable to establish loopback connection`，底层为 `UnixDomainSockets.connect` 的 `Invalid argument: connect`。

用仅调用 `Selector.open()` 的最小 Java 程序验证：默认临时目录失败，指定项目内目录后成功。因此仅给本次启动加上以下参数，并预先创建目录：

```text
-Djdk.net.unixdomain.tmpdir=E:/workp/hmsc/target/nio
```

四个服务随后均成功启动。此结果定位到本执行环境下临时套接字路径的差异，未证明操作系统或安全软件中的更底层原因；没有据此修改业务代码或 IntelliJ 的通用配置。

### Nacos 未同步图片上传限制

本地配置已经声明 5 MiB 上限，但 Nacos 仍是旧配置。首次 1 MiB + 1 字节请求直接返回 413。

保留原有数据库、Redis、MQ 配置，在 Nacos 的 `hmtt-media.yaml` 补充：

```yaml
server:
  tomcat:
    max-swallow-size: 6MB
spring:
  servlet:
    multipart:
      max-file-size: 5MB
      max-request-size: 6MB
```

同时在 media/article 的远程配置中补齐非敏感的 `hmtt.oss.region` 和 `hmtt.oss.bucket`。重启本次启动的 media 进程后，上表中的大小边界检查通过。修改前的远程配置备份只保存在被 Git 忽略的 `target` 下。

## 5. 定向自动化回归

执行命令：

```powershell
mvn -pl hmtt-media,hmtt-article -am '-Dtest=MediaImageServiceTest,RichContentServiceTest,ArticleImageServiceTest,ArticleImageControllerTest,ArticleContentRendererTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

实际结果：12 个测试，Failures=0、Errors=0，BUILD SUCCESS。

| 测试类 | 数量 |
| --- | --- |
| MediaImageServiceTest | 4 |
| RichContentServiceTest | 2 |
| ArticleImageServiceTest | 2 |
| ArticleImageControllerTest | 2 |
| ArticleContentRendererTest | 2 |

这 12 个测试不代替第 2、3 节的真实联调。本次没有运行全部模块测试，也没有执行压力测试。

## 6. 未解决与未验证事项

- 文章服务在首次真实请求前，从现有 RabbitMQ 队列消费到缺少 authorId 的消息，插入文章时触发 author_id 非空约束。来源尚未确定；没有手动清空队列、重放消息或修改已有文章。需要专项核查非法消息处理及消息是否具备可恢复路径。本次正常发布的新消息已成功消费。
- 尚未验证真实 JPEG/WebP、接近 5 MiB 的有效图片、OSS 断网及限流降级、浏览器富文本页面和 CDN；不能据本记录声称这些场景通过。
- 本次没有新增前端编辑器，没有合并 OSS 功能代码。正式合并前仍需代码审查及必要的完整回归。
- 本机执行脚本、日志、进程清单与响应标识保存在各模块或工作树的 `target` 下，不作为源码提交，不包含密钥或登录 Token。

## 7. 后续审查与复验

同日已完成历史消息处理路径、测试隔离及图片边界修复，并通过最终全项目 237 个测试和真实 OSS 主链路复验。详见 [OSS 审查与消息治理记录](oss-review-and-messaging-recovery.md)，其中保留红绿测试、最新样本 ID、已解决和仍未验证的边界；本文件前文保留首次联调的原始结果。
