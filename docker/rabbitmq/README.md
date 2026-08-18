# RabbitMQ 本地环境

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
