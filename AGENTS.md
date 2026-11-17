# 黑马头条项目协作约定

## 先读这些文档

- 项目总览与功能范围：`docs/requirements/heima-headline-requirements.md`。
- 架构、技术栈与代码约定：`docs/development/backend-standard.md`。
- 当前 OSS 实现及审查进度：`docs/development/oss-review-and-messaging-recovery.md`。
- 真实联调证据：`docs/development/oss-rich-text-images-e2e.md`。
- 接口输入输出：`docs/api/hmtt-api.md`；模块面试问答：`docs/question/`。

## 开发与沟通

- 用中文、分步骤说明，解释本次修改的目的、影响、文件与验证结果。
- 沿用已确认的需求和 SDD 设计，小步修复，不重复生成项目或扩展无关功能。
- 优先复用已有工作树；新增工作树统一放在项目 `.worktrees/`，先检查 Git 状态，保留已有改动。
- 代码类和业务方法添加简短中文职责注释，说明关键业务约束与返回含义。
- 修改行为先补可复现测试，验证后按独立任务提交；不得把未运行或失败的检查描述为通过。

## 数据与配置边界

- 自动化测试仅使用对应的 `hmtt_*_test` 数据库、RabbitMQ `hmtt_test` vhost；user/article/media 的 Redis 测试库分别为 DB 1/2/3，开发使用 DB 0。
- 测试仅清理本次生成的 ID。不得清空开发库、业务队列、真实 OSS；普通媒体测试关闭 Outbox 自动投递。
- 不修改已执行的 Flyway 版本脚本；数据库演进新增迁移。
- 本机 `.run`、私有 HTTP 环境文件、CSV 凭据和 `target` 不提交。按授权读取配置时，不向输出、日志、文档暴露密钥或登录 Token。
- 真实 HTTP 联调与 JUnit 测试分别记录，不能互相替代；主链路通过不代表性能、故障和所有边界均已验收。
