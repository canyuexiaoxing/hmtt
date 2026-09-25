# OSS 私有图片与富文本文章设计

## 目标与范围

作者能上传 JPEG、PNG、WebP 图片并在富文本稿件中插入；未经发布的图片不能被匿名读取；审核发布后，读者通过稳定的站内地址在文章中看到图片。OSS Bucket `hmsccanyuexiaoxing` 位于 `cn-beijing`，保持私有及阻止公共访问。此次完成后端、迁移、自动化测试和本地联调文档，不开发前端编辑器页面。

单张图片上限 5 MiB。暂不支持 SVG、GIF、视频、裁剪、删除、CDN、图片审核或旧资源清理。现有纯文本文章与不含图片的稿件继续可用。

## 方案选择

选择应用转发：浏览器只访问站内稳定地址；`hmtt-article` 确认图片被已发布文章引用后，从私有 OSS 读取并流式返回图片。草稿预览由 `hmtt-media` 提供需鉴权的读取接口；将来前端可携带 Bearer Token 获取 Blob 再在编辑器预览。

不直接跳转到 OSS 默认域名。阿里云对新建北京 Bucket 的图片可能返回强制下载响应头，无法保证正文内联展示。也不把 Bucket 改为公共读。本期代价是图片流量经过应用；以后有自有域名和足够流量时，可替换为私有 OSS + CDN，不改变正文里的图片 ID。

## 数据与正文契约

`hmtt-media` 新增 `media_image`：应用生成的 `id`、`owner_id`、唯一 `object_key`、`content_type`、`size_bytes`、`status` (`UPLOADING`/`READY`/`FAILED`)、创建与更新时间。Object Key 由服务生成，不接受客户端指定；不同作者不能引用彼此图片。

正文继续使用现有 `content` 字符串，同时在稿件表、公开文章表和发布事件中增加 `contentFormat`（`PLAIN_TEXT` 或 `RICH_HTML`）。数据库迁移把旧行标记为 `PLAIN_TEXT`；原有客户端不传格式时仍按纯文本处理，富文本编辑器明确传 `RICH_HTML`。输出历史纯文本时按文本展示，不当作可执行 HTML。

富文本格式是受限 HTML。图片持久化为含 `data-hmtt-image-id` 的 `img` 节点，不持久化 OSS 地址、签名参数、`blob:` 地址或任意外部图片 URL。保存稿件和修改稿件时使用成熟的 HTML 解析及白名单清理库；只保留常用段落、标题、列表、强调和安全链接，移除脚本、事件属性、样式、iframe、危险协议及非本站图片。服务器从清理后的 DOM 提取图片 ID，逐个确认其为当前作者的 `READY` 图片；无效或越权引用直接拒绝，不能静默改成另一张图。

提交审核时再次校验正文与图片引用，内容敏感词审核使用提取出的可见文字，不扫描 HTML 标签或属性。审核通过时，`ArticlePublishedEvent` 除原有正文快照外携带格式及去重后的图片元数据快照 (`imageId`、`objectKey`、`contentType`)。老事件缺少格式或图片字段时分别按 `PLAIN_TEXT`、空列表处理。

`hmtt-article` 新增 `article_image` 关联表，记录文章 ID、图片 ID、Object Key 与 Content-Type；文章和图片关联在同一个本地事务内按来源稿件幂等落库。重复消费不得生成第二篇文章或重复关联。图片公开资格只从已落地且状态为 `PUBLISHED` 的文章关联判断，而不是仅凭媒体服务中稿件的 `APPROVED` 状态。

## HTTP 流程

| 接口 | 鉴权 | 用途 |
| --- | --- | --- |
| `POST /api/v1/media/images` | 作者登录 | `multipart/form-data` 上传，返回图片 ID；请求不接受所有者或 Object Key |
| `GET /api/v1/media/images/{imageId}` | 作者登录 | 只允许所有者预览草稿图片，流式返回图片 |
| `GET /api/v1/articles/images/{imageId}` | 匿名 | 仅当图片关联至少一篇已发布文章时流式返回图片，否则 404 |

网关保持 `/api/v1/media/**` 鉴权；现有匿名 `GET /api/v1/articles/**` 规则已覆盖公开图片接口，无需扩大白名单。不可把媒体图片上传或草稿预览设为公开。下游服务不信任客户端传入的 `X-User-Id`；生产部署须限制下游端口的直接访问。

上传时校验真实文件特征与 MIME 一致、大小和空文件，设置正确 `Content-Type`，不保存原始文件名为 Object Key。响应只返回可安全公开的图片 ID，不返回密钥。OSS 或网络故障返回可重试的服务错误，不生成 `READY` 记录。数据库与 OSS 无法共用事务：先记录 `UPLOADING`，上传确认后标记 `READY`；异常标记 `FAILED`，未确认状态不得被正文引用。进程中断可能留下 `UPLOADING` 记录或孤立对象；本期保留可排查状态与日志，不自动删除对象，后续单独设计清理任务和删除权限。

文章详情从缓存或数据库读取稳定正文后，仅对 `RICH_HTML` 中已验证的图片节点输出 `src="/api/v1/articles/images/{imageId}"`；对 `PLAIN_TEXT` 正文保持文本语义。Redis 缓存包含正文格式及稳定正文，不存临时 OSS 地址或凭证。文章列表的摘要从富文本提取可见纯文本后截断，不能显示 HTML 标签。媒体服务的稿件详情仍返回持久化正文、格式及图片 ID；未来编辑器通过带 Token 的预览接口取图。

图片转发设置实际 `Content-Type`、`Content-Disposition: inline` 和 `X-Content-Type-Options: nosniff`，采用流式传输，不一次性把整个对象读入内存。公开图片使用有限浏览器缓存并由对象不可变 ID 保证内容稳定；草稿图片使用 `Cache-Control: private, no-store`。读取失败不泄露 OSS Bucket、Object Key 或凭据；缺失与未发布均对外返回 404，OSS 暂不可用返回 503。限制响应大小及超时，防止图片请求拖垮服务。

## 配置与凭据

非敏感配置包括地域 `cn-beijing`、外网 Endpoint `https://oss-cn-beijing.aliyuncs.com`、Bucket 名称和上传限制，可在现有 Nacos 配置中维护。AccessKey ID/Secret 仅由本机环境变量或部署平台密钥注入，不写入 Git、Nacos、日志或 HTTP 响应。已创建的开发 RAM 用户 `hmtt-media-oss-dev` 只拥有该 Bucket 对象的 `PutObject`、`GetObject`；本地联调可暂供 media 上传及 article 读取，生产部署须拆成 media 写入身份和 article 只读身份。缺少必要凭据时应启动失败并给出不含密钥的配置错误。

## 测试与验收

1. 上传测试覆盖合法三种格式、空文件、超限、伪造 MIME、异常文件特征、OSS 故障与数据库状态；OSS 调用使用桩，不连接真实开发 Bucket。
2. 富文本测试覆盖脚本、事件属性、危险协议、外部图片、图片 ID 伪造、跨作者引用、重复引用、旧纯文本兼容和可见文字审核。
3. 发布测试覆盖事件图片快照、旧事件无图片字段、重复消费及数据库回滚；未完成发布投递时图片不能匿名读取。
4. 阅读测试覆盖草稿拒绝、已发布图片内联返回、OSS 故障、列表纯文本摘要、历史纯文本正文、Redis 命中后仍输出稳定地址和网关白名单继续只放行公开读接口。
5. 本地端到端联调通过网关登录、上传小图、创建富文本草稿、提交、审核、等待 Outbox 消费，再匿名读取文章与图片；检查浏览器响应不是下载，且草稿图片匿名请求失败。联调不清空开发库或删除真实对象。

## 参考

- [OSS 默认域名图片预览限制](https://help.aliyun.com/zh/oss/how-to-ensure-an-object-is-previewed-when-you-access-the-object/)
- [OSS RAM Policy](https://help.aliyun.com/zh/oss/user-guide/ram-policy/)
