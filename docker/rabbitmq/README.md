# RabbitMQ 本地环境

## 自动化测试必须隔离消息

开发服务使用默认 vhost `/`；media/article 自动化测试使用 `hmtt_test`。它们在同一 RabbitMQ 实例中，但交换机、队列和消息互相隔离，不需要再部署一个容器。账号 `hmtt` 需要单独获得测试 vhost 的权限。

RabbitMQ 容器启动后，在项目根目录执行一次（可重复执行）：

```powershell
.\docker\rabbitmq\init-test-vhost.ps1
```

测试 YAML 显式指定 `spring.rabbitmq.virtual-host: hmtt_test`。Outbox 集成测试在发送前检查实际连接的 vhost，普通媒体测试用 `hmtt.media.outbox.scheduling-enabled: false` 关闭自动投递；只有投递器测试主动发送完整的测试事件。Redis 测试分别使用 user DB 1、article DB 2、media DB 3，开发环境使用 DB 0。

只建一个临时队列不足以隔离：同一交换机下相同 routing key 会将副本同时路由到持久化业务队列。过去测试消息缺少 authorId，能触发文章服务的数据库非空约束错误；原先“临时队列已完全解决抢消费问题”的解释不完整。

## 文章事件的失败保留

文章服务保留原有 `hmtt.article.published` 业务队列，另声明持久化交换机 `hmtt.article.failures` 和队列 `hmtt.article.published.failed`，路由键为 `article.published.failed`。这采用应用端确认重投，不依赖为旧队列追加 DLX 参数，也不要求删除、重建已有队列。

永久非法事件直接保留；其他消费异常最多尝试 3 次，退避 100/200ms。恢复器复制消息原文并强制持久化，等待 publisher confirm，同时检查 mandatory return；副本未确认则要求原消息重新入队。失败头只包含安全原因分类和原始路由，不附 SQL、对象路径、堆栈或密钥。

在管理页面切换到对应 vhost 查看失败队列数量。失败保留不是自动修复：排查数据与服务原因后，按来源稿件/事件 ID 受控重放，并核对幂等落库结果；本阶段没有提供自动重放管理 API。不要 purge 失败队列，也不要把测试 vhost 的消息转入开发 vhost。已经被拒绝且没有副本的历史消息，不能由新建队列恢复。

这个目录记录黑马头条项目本地开发使用的 RabbitMQ 容器配置。

## 基本信息

- 镜像：`rabbitmq:3.13-management`
- 容器名：`hmtt-rabbitmq`
- AMQP 端口：`5672`
- 管理后台端口：`15672`
- 用户名：`hmtt`
- 密码：`hmtt123456`
- Windows 数据目录：`E:\workp\hmsc\docker\data\rabbitmq`
- 容器内数据目录：`/var/lib/rabbitmq`

## 启动

在项目根目录执行：

```powershell
docker compose up -d rabbitmq
```

如果要同时启动已有中间件，可以执行：

```powershell
docker compose up -d nacos mysql redis rabbitmq
```

## 访问管理后台

浏览器打开：

```text
http://localhost:15672
```

登录信息：

```text
Username: hmtt
Password: hmtt123456
```

## Java 服务连接信息

Spring Boot 服务连接 RabbitMQ 时使用：

```yaml
spring:
  rabbitmq:
    host: localhost
    port: 5672
    username: hmtt
    password: hmtt123456
```

## 端口说明

`5672` 是 AMQP 协议端口，Java 程序通过这个端口发送和消费消息。

`15672` 是 RabbitMQ Management 管理后台端口，用浏览器查看交换机、队列、连接、消息堆积和消费情况。

## 为什么本地用单机

本地开发阶段先使用 RabbitMQ 单机版，目的是轻量、好启动、方便调试业务链路。

生产环境不建议直接使用这个单机配置。企业生产环境通常会考虑：

- RabbitMQ 集群
- Quorum Queue
- 死信交换机和死信队列
- 消息确认机制
- 消息重试和幂等处理
- 监控告警

## 本项目里的用途

RabbitMQ 后续主要用于异步业务：

- 文章发布后的异步审核
- 审核结果通知
- 文章数据同步到搜索服务
- 行为数据异步统计
- 高峰期削峰，避免接口同步执行过多逻辑

## 数据持久化

当前配置把容器内的 `/var/lib/rabbitmq` 映射到项目目录：

```text
E:\workp\hmsc\docker\data\rabbitmq
```

这样容器删除后，只要这个目录还在，RabbitMQ 的部分运行数据仍可以保留。

注意：本地开发可以保留这个目录；如果想完全重新初始化 RabbitMQ，需要先停止容器，再删除 `docker/data/rabbitmq` 目录。
