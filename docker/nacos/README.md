# Nacos 本地开发环境

本目录用于记录黑马头条项目的 Nacos 本地开发环境。

## 启动

在项目根目录执行：

```powershell
docker compose up -d nacos
```

## 访问

```text
http://localhost:8848/nacos
```

默认账号密码：

```text
nacos / nacos
```

## 端口

- `8848`：Nacos HTTP 控制台和 OpenAPI
- `9848`：Nacos 2.x gRPC 客户端通信端口
- `9849`：Nacos 2.x 服务端 gRPC 通信端口

## 数据位置

Nacos 容器日志和数据挂载到：

```text
E:\workp\hmsc\docker\data\nacos
```

这是本地开发环境数据目录，不建议提交到代码仓库。
