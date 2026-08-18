# Nacos 配置说明

本项目本地开发阶段使用 Nacos 作为服务注册中心和配置中心。

## 当前约定

`hmtt-user` 本地开发环境当前配置坐标：

```text
Namespace: dev
Group: HMTT_GROUP
Data ID: hmtt-user.yaml
```

这三个值必须和 `hmtt-user/src/main/resources/application.yml` 中的配置保持一致。

## 坐标含义

- Namespace：环境隔离空间。当前本地开发使用 `dev`。
- Group：项目分组。当前黑马头条统一使用 `HMTT_GROUP`。
- Data ID：具体配置文件名。当前用户服务使用 `hmtt-user.yaml`，环境由 Namespace 隔离。

## 手动创建配置

在 Nacos 控制台进入：

```text
配置管理 -> 配置列表 -> 创建配置
```

填写：

```text
Data ID: hmtt-user.yaml
Group: HMTT_GROUP
配置格式: YAML
Namespace: dev
```

配置内容复制：

```text
docs/nacos/dev/hmtt-user.yaml
```

发布后，`hmtt-user` 启动时会根据 `application.yml` 自动读取这份配置。

## 本地启动时的服务注册参数

项目提交了 IntelliJ 共享运行配置 `.run/hmtt-user.run.xml`。使用该配置启动
`hmtt-user` 时，会自动设置以下非敏感环境变量：

```text
SPRING_CLOUD_NACOS_DISCOVERY_NAMESPACE=dev
SPRING_CLOUD_NACOS_DISCOVERY_GROUP=HMTT_GROUP
```

在 PowerShell 中使用 Maven 启动时，需要先在当前终端设置：

```powershell
$env:SPRING_CLOUD_NACOS_DISCOVERY_NAMESPACE='dev'
$env:SPRING_CLOUD_NACOS_DISCOVERY_GROUP='HMTT_GROUP'
mvn -pl hmtt-user -am spring-boot:run
```

测试、预发布和生产环境由 Docker Compose、Kubernetes 或 CI/CD 平台注入对应值，
不修改源码中的环境坐标。
