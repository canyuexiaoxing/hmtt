# MySQL 本地开发环境

## 1. 用途

本目录用于管理黑马头条项目本地开发阶段的 MySQL 容器配置和初始化脚本。

MySQL 用于第一阶段的核心业务数据：

- `hmtt_user`：用户服务数据库
- `hmtt_user_test`：用户服务自动化测试专用数据库
- `hmtt_article`：文章服务数据库
- `hmtt_article_test`：文章服务自动化测试专用数据库
- `hmtt_media`：自媒体稿件与审核服务数据库
- `hmtt_media_test`：自媒体模块自动化测试专用数据库

## 2. Docker Compose 配置

MySQL 服务定义在项目根目录：

```text
E:\workp\hmsc\docker-compose.yml
```

服务名：

```text
mysql
```

容器名：

```text
hmtt-mysql
```

镜像版本：

```text
mysql:8.4
```

端口映射：

```text
localhost:3306 -> container:3306
```

数据目录：

```text
E:\workp\hmsc\docker\data\mysql
```

初始化 SQL 目录：

```text
E:\workp\hmsc\docker\mysql\init
```

## 3. 启动和停止

在项目根目录执行：

```powershell
cd E:\workp\hmsc
docker compose up -d mysql
```

查看容器状态：

```powershell
docker ps --filter name=hmtt-mysql
```

停止容器：

```powershell
docker compose stop mysql
```

再次启动：

```powershell
docker compose start mysql
```

删除容器但保留挂载数据：

```powershell
docker compose rm -f mysql
```

## 4. 账号和数据库

root 管理账号：

```text
username: root
password: root123456
```

业务账号：

```text
username: hmtt
password: hmtt123456
```

业务库：

```text
hmtt_user
hmtt_user_test
hmtt_article
hmtt_article_test
hmtt_media
hmtt_media_test
```

Java 服务连接数据库时应使用业务账号 `hmtt`，不要使用 root 账号。

## 5. 初始化脚本

初始化脚本位置：

```text
E:\workp\hmsc\docker\mysql\init\01-init-databases.sql
```

该脚本会创建：

```text
hmtt_user
hmtt_user_test
hmtt_article
hmtt_article_test
hmtt_media
hmtt_media_test
hmtt 用户
hmtt 用户对业务库和测试库的权限
```

注意：MySQL 官方镜像只会在数据目录为空时执行 `/docker-entrypoint-initdb.d` 中的初始化脚本。

如果以下目录已经存在 MySQL 数据：

```text
E:\workp\hmsc\docker\data\mysql
```

那么修改初始化脚本后，重启容器不会自动重新执行脚本。

对于已初始化的本地 MySQL，需要手动执行新增数据库和授权 SQL，或由项目维护人员执行一次相同的 `CREATE DATABASE`、`GRANT` 语句。

## 6. DataGrip / IntelliJ Database 连接

连接参数：

```text
Host: localhost
Port: 3306
User: hmtt
Password: hmtt123456
Database: hmtt_user 或 hmtt_article
```

JDBC URL 示例：

```text
jdbc:mysql://localhost:3306/hmtt_user?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai
```

## 7. 命令行连接

进入 MySQL 容器：

```powershell
docker exec -it hmtt-mysql mysql -uroot -p
```

使用业务用户连接：

```powershell
docker exec -it hmtt-mysql mysql -uhmtt -p
```

查看数据库：

```sql
SHOW DATABASES;
```

查看用户：

```sql
SELECT user, host FROM mysql.user;
```

## 8. 注意事项

- `docker/data/mysql` 是本地数据目录，不提交 Git。
- 初始化脚本可以提交 Git。
- root 密码仅用于本地开发，不应直接用于生产环境。
- 后续建表脚本应纳入 `docs/db` 或数据库迁移目录管理。
- 第一阶段不做 MySQL 主从、读写分离、分库分表。
