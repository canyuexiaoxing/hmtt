# OSS Private Rich-Text Images Implementation Plan

当前阶段（2026-11-17）：后端实现、审查修复、真实 OSS 主链路和最终全项目 237 个测试已通过。实际完成范围及未验证项见 `docs/development/oss-review-and-messaging-recovery.md`，真实联调证据见 `docs/development/oss-rich-text-images-e2e.md`。下面保留原始任务清单作为设计参考，不把其中尚未实际执行的场景视为已验收；合并推送状态以 Git 为准。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 作者上传私有 OSS 图片并在富文本稿件中引用，审核发布后读者通过稳定的站内地址内联查看图片。

**Architecture:** `hmtt-media` 持有上传和作者归属，受限 HTML 只保存图片 ID。Outbox 事件传递图片快照，`hmtt-article` 原子落库文章与图片关联，并在公开读图接口检查发布状态后流式转发私有 OSS 对象。旧正文默认纯文本。

**Tech Stack:** Java 17、Spring Boot 3.5.0、MyBatis-Plus 3.5.12、Flyway、MySQL、Redis、RabbitMQ、OSS Java SDK V2 `0.6.0`、jsoup `1.23.1`。

**Spec:** `docs/superpowers/specs/2026-09-25-oss-rich-text-images-design.md`

## Global Constraints

- Bucket 为 `hmsccanyuexiaoxing`，地域 `cn-beijing`，保持私有和阻止公共访问；本地走 `https://oss-cn-beijing.aliyuncs.com`。
- 仅 JPEG、PNG、WebP；单图不超过 5 MiB；不接受 SVG 或客户端指定 Object Key。
- 不将 AccessKey、OSS 地址或临时签名写进正文、Nacos、Redis、日志或 Git；凭据只由环境变量注入。
- `contentFormat` 只支持 `PLAIN_TEXT` 与 `RICH_HTML`；旧请求和旧数据默认 `PLAIN_TEXT`。
- 不开发前端编辑器；不实现删除、裁剪、CDN 或自动清理对象。
- 自动测试不得使用真实开发 Bucket，也不得清空运行中开发数据库。

## Review Focus

1. 恶意 HTML（`onerror`、`javascript:`、外部 `img`）必须在任务 3 的测试中被拒绝或清理，不能被阅读接口输出。
2. 猜测其他作者图片 ID 的请求必须在任务 3 和任务 6 的测试中分别被拒绝；未发布关联在公开接口始终是 404。
3. 上传在 OSS 成功但进程未标记 `READY` 时，任务 2 的测试必须保证该图片不能被正文引用。
4. Outbox 重投及旧消息缺少新字段时，任务 4 的测试必须保持单篇文章、单份关联和纯文本兼容。
5. Redis 缓存命中且图片已发布时，任务 5 的测试必须仍输出固定图片地址；不能把过期 OSS 地址缓存进去。

## File Map

- `hmtt-media/src/main/resources/db/migration/V3__add_media_images_and_content_format.sql`：图片元数据与稿件格式。
- `hmtt-article/src/main/resources/db/migration/V3__add_article_images_and_content_format.sql`：文章图片关联与格式。两模块当前最高迁移版本均为 V2，不改旧迁移。
- `hmtt-model/src/main/java/com/hmtt/model/event/ArticlePublishedEvent.java`、`PublishedImage.java`：跨服务快照。
- `hmtt-media/src/main/java/com/hmtt/media/image/`：图片实体/Mapper、OSS 适配器、上传/预览服务和 Controller。
- `hmtt-media/src/main/java/com/hmtt/media/content/RichContentService.java`：HTML 清理、图片归属校验、可见文字提取。
- `hmtt-article/src/main/java/com/hmtt/article/image/`：关联 Mapper、OSS 读取适配器、公开读图服务和 Controller。
- 现有 media 稿件请求、服务、审核服务和 article 发布、读取、缓存类：传递格式与图片引用。
- `docs/nacos/dev/hmtt-media.yaml`、`docs/nacos/dev/hmtt-article.yaml`、`docs/api/hmtt-api.md`：非秘密配置、接口和本地操作说明。

### Task 1: 迁移与格式兼容契约

**Files:** 创建两份 V3 迁移；修改 `MediaArticle`、`ArticleInfo`、`ArticlePublishedEvent`、`CachedArticleDetail`、`ArticleDetailVO`、media 请求/命令/VO；新增 `PublishedImage`；测试 `MediaApplicationContextTest`、`ArticleApplicationContextTest` 及事件反序列化测试。

**Interfaces:** `ArticlePublishedEvent` 增加 `String contentFormat, List<PublishedImage> images`；`PublishedImage(Long imageId, String objectKey, String contentType)`；请求中的 `contentFormat` 可省略并归一为 `PLAIN_TEXT`。

- [ ] **Step 1: 写失败测试。** 用现有测试库验证旧稿件与旧文章行的 `content_format` 为 `PLAIN_TEXT`，Jackson 将没有 `contentFormat`/`images` 的旧事件解为纯文本及空图片列表。示例断言：

  ```java
  assertEquals("PLAIN_TEXT", article.getContentFormat());
  assertNull(oldEvent.images()); // 消费入口负责把旧消息的 null 归一为空列表
  ```

- [ ] **Step 2: 运行 `mvn -pl hmtt-media,hmtt-article -am -Dtest=MediaApplicationContextTest,ArticleApplicationContextTest -Dsurefire.failIfNoSpecifiedTests=false test`。** 预期新字段断言失败。
- [ ] **Step 3: 实现迁移和字段传递。** 两表添加 `content_format VARCHAR(16) NOT NULL DEFAULT 'PLAIN_TEXT'`，媒体库新建 `media_image`，文章库新建 `article_image`（`UNIQUE(article_id,image_id)`）；实体与请求/事件字段一致。旧事件空字段在消费边界归一，不能只依赖 Java record 构造器默认值。
- [ ] **Step 4: 重跑两模块上下文及消息测试。** 确认 Flyway V3 执行、旧事件兼容；其他构造 `ArticlePublishedEvent` 的测试随新字段更新。
- [ ] **Step 5: 单次提交迁移和事件契约。** `git add hmtt-model hmtt-media hmtt-article`，`git commit -m "feat: add image and content format contracts"`。

### Task 2: 媒体服务 OSS 上传与作者预览

**Files:** 修改 `hmtt-media/pom.xml`、`hmtt-media/src/test/resources/application.yml`、`docs/nacos/dev/hmtt-media.yaml`；创建 `image/MediaImage.java`、`MediaImageMapper.java`、`MediaImageStream.java`、`MediaObjectStore.java`、`OssMediaObjectStore.java`、`MediaImageService.java`、`MediaImageController.java`、`config/MediaOssProperties.java`；测试 `image/MediaImageServiceTest.java`、`image/MediaImageControllerTest.java`。

**Interfaces:** `MediaImageService.upload(Long ownerId, MultipartFile file) -> Long imageId`；`MediaImageService.openOwned(Long ownerId, Long imageId) -> MediaImageStream`；`MediaImageStream(InputStream body, String contentType, long size)` 为可关闭资源。`MediaObjectStore.put(String key, InputStream body, long size, String contentType)` 与 `open(String key)` 是 OSS SDK 边界，便于测试桩。

- [ ] **Step 1: 写失败的上传/预览测试。** 参数化 JPEG/PNG/WebP 文件头；拒绝 0 字节、`5 MiB + 1`、伪造 MIME、SVG；断言他人预览为 403，`UPLOADING` 不能读取。模拟 OSS 抛错后状态不得为 `READY`。

  ```java
  assertEquals("READY", mapper.selectById(imageId).getStatus());
  assertThrows(MediaAccessDeniedException.class, () -> service.openOwned(otherUserId, imageId));
  ```

- [ ] **Step 2: 运行 `mvn -pl hmtt-media -am -Dtest=MediaImageServiceTest,MediaImageControllerTest -Dsurefire.failIfNoSpecifiedTests=false test`。** 预期新类缺失或断言失败。
- [ ] **Step 3: 实现。** 先保存 `UPLOADING` 和服务端生成的 Object Key，再 `putObject`，收到确认后更新为 `READY`；失败更新为 `FAILED`，记录不含凭据的错误。不能在等待 OSS 网络调用时持有数据库事务。`POST /api/v1/media/images` 使用当前可信用户 ID，`GET /api/v1/media/images/{imageId}` 仅所有者可预览，流式写入响应并关闭 OSS 流。使用 SDK V2 `0.6.0` 的默认环境变量凭据链，缺失配置启动失败；不使用主账号 AccessKey。测试 profile 使用明确标记为假的凭据，所有 OSS 调用均由测试桩拦截。
- [ ] **Step 4: 重跑目标测试并检查静态配置。** `rg -n "ACCESS_KEY|SECRET|LTAI" docs/nacos hmtt-media/src/main` 只允许环境变量占位符，不允许真实凭据；用 mock OSS 运行测试。
- [ ] **Step 5: 提交媒体图片能力。** `git add hmtt-media docs/nacos/dev/hmtt-media.yaml`，`git commit -m "feat: upload private media images"`。

### Task 3: 富文本清理与作者图片引用

**Files:** 修改 `hmtt-media/pom.xml`、`MediaArticleServiceImpl.java`、`MediaContentAuditor.java`、创建 `content/RichContentService.java`、`content/PreparedContent.java`；测试 `content/RichContentServiceTest.java` 和扩展 `MediaArticleServiceTest.java`。

**Interfaces:** `PreparedContent(String content, String visibleText, List<PublishedImage> images)`；`RichContentService.prepare(Long ownerId, String format, String input)` 清理 HTML 并校验图片归属；`RichContentService.imagesForApproved(Long ownerId, String format, String storedContent)` 生成事件快照。

- [ ] **Step 1: 写失败测试。** `RICH_HTML` 保留 `<p><strong>` 与合法 `data-hmtt-image-id`；移除脚本、事件属性和危险链接；外部 `img`、未知/他人/非 `READY` 图片引用返回 400 或 403；重复图片引用只产生一个事件图片。旧格式 `<b>文字</b>` 保持纯文本语义。外链计数从清理后的安全 `href` 读取，不能因只审可见文字而绕过现有最多 3 个外链规则。

  ```java
  assertFalse(prepared.content().contains("onerror"));
  assertEquals(List.of(ownedImage), prepared.images());
  ```

- [ ] **Step 2: 运行 `mvn -pl hmtt-media -am -Dtest=RichContentServiceTest,MediaArticleServiceTest -Dsurefire.failIfNoSpecifiedTests=false test`。** 预期新增用例失败。
- [ ] **Step 3: 实现。** 使用 jsoup `1.23.1` 的 DOM 与严格 Safelist；仅允许指定标签、`a[href]` 的 HTTP(S) 协议、`img[data-hmtt-image-id]`；清理后再解析和验证 ID，禁止其他 `img` 属性。新建/修改稿件保存规范化正文及格式；提审复验引用，敏感词/手机号审核可见文字，安全 `href` 另计数。
- [ ] **Step 4: 重跑目标测试。** 覆盖 50,000 字限制、多字节文本和旧请求未传 `contentFormat`；手动检查持久化正文不含 OSS 域名。
- [ ] **Step 5: 提交富文本校验。** `git add hmtt-media`，`git commit -m "feat: validate rich text image references"`。

### Task 4: 发布事件与公开文章图片关联

**Files:** 修改 `MediaArticleReviewServiceImpl.java`、`ArticlePublicationService.java`、`ArticleInfoMapper.java`；创建 `hmtt-article/.../image/ArticleImage.java`、`ArticleImageMapper.java`；测试 `MediaArticleReviewServiceTest.java`、`ArticlePublishedEventConsumerTest.java` 和 `ArticlePublicationServiceTest.java`。

**Interfaces:** 审核通过事件带 `contentFormat` 和 `List<PublishedImage>`；`ArticleImageMapper.findPublished(Long imageId) -> ArticleImage` 仅在关联文章状态为 `PUBLISHED` 时返回图片。

- [ ] **Step 1: 写失败测试。** 通过审核时事件包含所引用图片；重复消费相同 `sourceMediaArticleId` 后文章与关联行数仍各一；模拟关联插入失败，整个文章本地事务回滚；旧事件无图片照常发表纯文本文章。

  ```java
  publication.publish(event);
  publication.publish(event);
  assertEquals(1L, articleMapper.selectCount(new LambdaQueryWrapper<ArticleInfo>()
          .eq(ArticleInfo::getSourceMediaArticleId, event.sourceMediaArticleId())));
  assertEquals(1L, imageMapper.selectCount(new LambdaQueryWrapper<ArticleImage>()
          .eq(ArticleImage::getArticleId, articleId)
          .eq(ArticleImage::getImageId, imageId)));
  ```

- [ ] **Step 2: 运行 `mvn -pl hmtt-media,hmtt-article -am -Dtest=MediaArticleReviewServiceTest,ArticlePublishedEventConsumerTest,ArticlePublicationServiceTest -Dsurefire.failIfNoSpecifiedTests=false test`。** 预期图片快照/关联断言失败。
- [ ] **Step 3: 实现。** 审核通过事务把规范化快照写 Outbox；article 消费事务按来源稿件唯一键插入或取得已有文章 ID，再以 `article_id,image_id` 唯一键幂等插入图片关联。不能因为原文章已存在就跳过修复缺失的关联。接口 `findPublished` 通过关联表 JOIN `article_info` 判断公开资格。
- [ ] **Step 4: 重跑目标测试及 article Mapper 集成测试。** 确认重复事件、旧事件、事务失败行为。
- [ ] **Step 5: 提交发布链路。** `git add hmtt-media hmtt-article hmtt-model`，`git commit -m "feat: publish article image references"`。

### Task 5: 文章正文渲染、摘要与缓存

**Files:** 修改 `ArticleReadServiceImpl.java`、`ArticleDetailCacheService.java`、`CachedArticleDetail.java`、`ArticleDetailVO.java`、`ArticleInfo.java`；创建 `hmtt-article/.../content/ArticleContentRenderer.java`；测试 `ArticleReadServiceTest.java`、`ArticleDetailCacheServiceTest.java`、`ArticleContentRendererTest.java`。

**Interfaces:** `ArticleContentRenderer.render(String format, String storedContent) -> String`；`ArticleContentRenderer.summary(String format, String storedContent, int limit) -> String`。缓存记录必须包含格式，旧 JSON 无格式按 `PLAIN_TEXT` 读取或失效回源。

- [ ] **Step 1: 写失败测试。** 富文本图片节点输出站内固定 `src`；列表摘要无标签；旧纯文本即使含 `<script>` 也作为文本而非 HTML；Redis 命中不含 OSS 签名地址，缓存老 JSON 不造成 500。

  ```java
  assertTrue(detail.content().contains("/api/v1/articles/images/" + imageId));
  assertEquals("标题 正文", renderer.summary("RICH_HTML", "<h2>标题</h2><p>正文</p>", 120));
  ```

- [ ] **Step 2: 运行 `mvn -pl hmtt-article -am -Dtest=ArticleContentRendererTest,ArticleReadServiceTest,ArticleDetailCacheServiceTest -Dsurefire.failIfNoSpecifiedTests=false test`。** 预期新增断言失败。
- [ ] **Step 3: 实现。** 用 DOM 仅改写已存规范图片 ID，输出 `src` 为站内路径；旧纯文本对 HTML 特殊字符转义后展示。缓存写入稳定正文与格式，读缓存兼容旧条目；摘要以可见文字截断，保持原有阅读量累加行为。
- [ ] **Step 4: 重跑目标测试。** 核对缓存命中和数据库回源的响应一致。
- [ ] **Step 5: 提交阅读表示层。** `git add hmtt-article`，`git commit -m "feat: render rich article content"`。

### Task 6: 已发布图片的匿名流式读取

**Files:** 修改 `hmtt-article/pom.xml`、`hmtt-article/src/test/resources/application.yml`、`docs/nacos/dev/hmtt-article.yaml`；创建 `image/ArticleImageStream.java`、`ArticleObjectReader.java`、`OssArticleObjectReader.java`、`ArticleImageService.java`、`ArticleImageController.java`、`config/ArticleOssProperties.java`；测试 `image/ArticleImageServiceTest.java`、`image/ArticleImageControllerTest.java`、扩展 `ArticleControllerTest.java`。

**Interfaces:** `ArticleImageService.openPublished(Long imageId) -> ArticleImageStream`；`ArticleImageMapper.findPublished(imageId)` 查不到时抛 404；OSS 失败转 503，不把底层错误或 Object Key 回给客户端。

- [ ] **Step 1: 写失败测试。** 未引用和未发布图片返回 404；公开图片返回 200、真实 MIME、`inline`、`nosniff`；模拟大图片输入流确认分块读取及资源关闭；OSS 故障返回 503；尝试伪造 `X-User-Id` 不能改变结果。

  ```java
  mockMvc.perform(get("/api/v1/articles/images/{imageId}", unpublishedImageId))
          .andExpect(status().isNotFound());
  mockMvc.perform(get("/api/v1/articles/images/{imageId}", publishedImageId))
          .andExpect(status().isOk())
          .andExpect(header().string("Content-Disposition", "inline"));
  ```

- [ ] **Step 2: 运行 `mvn -pl hmtt-article -am -Dtest=ArticleImageServiceTest,ArticleImageControllerTest,ArticleControllerTest -Dsurefire.failIfNoSpecifiedTests=false test`。** 预期新增用例失败。
- [ ] **Step 3: 实现。** `GET /api/v1/articles/images/{imageId}` 先查已发布关联，再调用 OSS `GetObject`；用 Servlet 流输出且 `try-with-resources` 关闭 OSS 流。设置 `Content-Type`、`Content-Disposition: inline`、`X-Content-Type-Options: nosniff`、有限 `Cache-Control`；草稿预览保持 private/no-store。设置客户端超时，按数据库记录大小拒绝超过 5 MiB 的对象，并在流式复制时再设 5 MiB 上限；OSS 不可用统一为 503。测试 profile 使用假的凭据和 OSS 桩，不访问开发 Bucket。
- [ ] **Step 4: 重跑目标测试和网关白名单测试。** 公开 GET 保持匿名，media 上传/预览必须有有效 Bearer Token；确认 OSS 默认域名未出现在正文响应中。
- [ ] **Step 5: 提交公开读图。** `git add hmtt-article docs/nacos/dev/hmtt-article.yaml`，`git commit -m "feat: stream published images from private OSS"`。

### Task 7: 文档、全量验证与本地联调

**Files:** 修改 `docs/api/hmtt-api.md`、`docs/question/hmtt-media.md`、`docs/question/hmtt-article.md`；创建 `http/media-images.http`；按需调整新测试专用配置，不修改真实库数据。

**Interfaces:** 记录三个图片接口、请求字段 `contentFormat`、稳定图片 URL、状态码、Nacos 非秘密配置、IDE 环境变量 `OSS_ACCESS_KEY_ID`/`OSS_ACCESS_KEY_SECRET`，以及凭据轮换提示。

- [ ] **Step 1: 写联调用例。** HTTP 文件按登录、上传、保存 `RICH_HTML` 草稿、提审、审核通过、匿名读详情和图片排列；负例包括未发布图片匿名 GET 为 404。请求文件只引用私有环境变量，不包含真实 AccessKey。
- [ ] **Step 2: 运行全量模块测试。** `mvn -pl hmtt-gateway,hmtt-media,hmtt-article -am test`；测试库是 `hmtt_media_test`、`hmtt_article_test`，若本地依赖未启动，先启动测试中间件，不改指向开发库。目标为所有测试通过、无测试数据误清理。
- [ ] **Step 3: 执行本地端到端联调。** 用户在 IntelliJ 的 media/article 运行配置注入密钥，服务使用本地 Nacos；仅上传一张小测试图，不清空开发库，不删除已有对象。确认 OSS 文件出现、浏览器文章内联显示、无 Token 无法预览草稿。
- [ ] **Step 4: 检查凭据与工作树。** `git diff --check`，`rg -n "LTAI|AccessKeySecret" hmtt-media hmtt-article docs http`；确认文档无真实密钥，再补充联调结果。
- [ ] **Step 5: 提交文档与最终测试。** `git add docs http hmtt-media hmtt-article hmtt-gateway`，`git commit -m "test: verify private rich-text image flow"`。不自动推送远端。

## Implementation Notes

- 实施时先 `git status --short`，保留用户已有改动；每个任务完成后只暂存本任务文件。用户此前关心提交过多，执行时可在不损失可审查性的前提下把相邻任务合并为少量逻辑提交，不把“每个步骤一个提交”当作硬要求。
- `ArticlePublishedEvent`、VO 和 record 构造签名改变会影响现有测试，编译错误必须在相应任务内修复。
- 线上图片吞吐提高后，可在保持稳定站内 URL 契约的前提下评估自有域名、私有 OSS 回源 CDN；本期不能依赖 OSS 默认域名实现内联预览。
- 参考 [OSS SDK V2](https://help.aliyun.com/zh/oss/developer-reference/oss-sdk-for-java-2-0)、[jsoup Safelist](https://jsoup.org/apidocs/org/jsoup/safety/Safelist)、[OSS 默认域名预览限制](https://help.aliyun.com/zh/oss/how-to-ensure-an-object-is-previewed-when-you-access-the-object/)。
