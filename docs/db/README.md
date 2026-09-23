# 黑马头条数据库说明

## 1. 目标

本项目第一阶段使用 MySQL 作为核心业务数据库，用于支撑用户、文章等基础业务。

数据库设计遵循以下原则：

- 开发环境简单可复现
- 业务库按服务边界拆分
- SQL 脚本纳入版本管理
- 不在第一阶段引入主从、读写分离、分库分表
- 为后续生产架构升级预留空间

## 2. 开发环境方案

本地开发阶段，MySQL 通过 Docker Compose 启动，不直接安装到 Windows 系统服务中。

推荐运行方式：

```powershell
cd E:\workp\hmsc
docker compose up -d mysql
```

Java 微服务先通过 IntelliJ 在 Windows 本机运行，通过端口映射连接 Docker 中的 MySQL。

开发环境连接方式规划：

```text
Host: localhost
Port: 3306
User: hmtt
Password: hmtt123456
```

root 用户只用于本地初始化和管理，不建议业务服务使用 root 账号连接数据库。

## 3. 业务库规划

第一阶段先创建两个业务库：

```text
hmtt_user
hmtt_article
```

职责划分：

```text
hmtt_user
用户登录、用户资料、关注、粉丝、收藏、点赞等用户相关数据

hmtt_article
频道、文章列表、文章详情、评论聚合、阅读量等文章相关数据
```

后续阶段可继续增加：

```text
hmtt_media
自媒体文章发布、草稿、素材、上下架

hmtt_admin
管理端文章审核、频道管理、敏感词、用户管理

hmtt_search
搜索历史、关键词联想等搜索辅助数据
```

自动化测试不与开发联调共用数据库。当前媒体模块使用：

```text
hmtt_user       开发与手动联调
hmtt_user_test  用户模块 Maven 自动化测试
hmtt_article    开发与手动联调
hmtt_article_test 文章模块 Maven 自动化测试
hmtt_media      开发与手动联调
hmtt_media_test Maven 自动化测试
```

测试库允许测试创建和删除临时数据，不能配置为运行中 `hmtt-media` 服务的数据源。

注意：第一阶段是“按业务库拆分设计”，不是复杂分库分表。

## 4. 账号规划

开发环境建议使用两个层次的账号：

```text
root
MySQL 管理账号，仅用于本地初始化、授权、排错

hmtt
业务账号，Java 服务连接数据库时使用
```

业务账号授权范围：

```sql
GRANT ALL PRIVILEGES ON hmtt_user.* TO 'hmtt'@'%';
GRANT ALL PRIVILEGES ON hmtt_user_test.* TO 'hmtt'@'%';
GRANT ALL PRIVILEGES ON hmtt_article.* TO 'hmtt'@'%';
GRANT ALL PRIVILEGES ON hmtt_media_test.* TO 'hmtt'@'%';
```

生产环境中不应直接复用开发环境密码，应通过环境变量、配置中心或密钥管理系统维护账号密码。

## 5. Docker 目录规划

MySQL Docker 相关文件建议放在：

```text
E:\workp\hmsc
└── docker
    └── mysql
        ├── README.md
        └── init
            └── 01-init-databases.sql
```

MySQL 数据挂载目录建议放在：

```text
E:\workp\hmsc\docker\data\mysql
```

说明：

```text
docker/mysql/init
容器第一次初始化时自动执行的 SQL 脚本

docker/data/mysql
MySQL 真实数据目录，属于本地运行数据，不提交 Git
```

`docker/data/mysql` 必须被 `.gitignore` 忽略。

## 6. 初始化脚本规范

初始化脚本建议从数据库级别开始，不一开始写大量业务表。

第一阶段初始化脚本示例：

```sql
CREATE DATABASE IF NOT EXISTS hmtt_user
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

CREATE DATABASE IF NOT EXISTS hmtt_article
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

CREATE USER IF NOT EXISTS 'hmtt'@'%' IDENTIFIED BY 'hmtt123456';

GRANT ALL PRIVILEGES ON hmtt_user.* TO 'hmtt'@'%';
GRANT ALL PRIVILEGES ON hmtt_article.* TO 'hmtt'@'%';

FLUSH PRIVILEGES;
```

注意：Docker MySQL 的 `/docker-entrypoint-initdb.d` 初始化脚本只会在数据目录为空时执行一次。数据目录已经存在后，修改初始化 SQL 不会自动重新执行。

## 7. 表设计规范

业务表统一使用 `utf8mb4` 字符集。

建议公共字段：

```text
id
主键，建议使用 BIGINT

created_time
创建时间

updated_time
更新时间

deleted
逻辑删除标记，0 表示未删除，1 表示已删除
```

命名规范：

```text
库名：小写，下划线分隔，例如 hmtt_user
表名：小写，下划线分隔，例如 user_profile
字段名：小写，下划线分隔，例如 created_time
索引名：idx_字段名 或 uk_字段名
```

索引规范：

```text
高频查询字段建立普通索引
唯一业务标识建立唯一索引
联合索引按最常用查询条件顺序设计
避免给低区分度字段单独建索引
```

## 8. Flyway 数据库迁移规范

`hmtt-user` 的业务表由 Flyway 管理，迁移脚本位置：

```text
hmtt-user/src/main/resources/db/migration
```

当前第一版迁移：

```text
V1__create_user_account.sql
```

本地 Docker 初始化脚本只负责创建数据库和用户，不负责创建业务表。

已经执行成功的迁移脚本不能修改。后续表结构变更必须新增 `V2__xxx.sql`、`V3__xxx.sql`。

开发环境 Flyway 配置维护在：

```text
docs/nacos/dev/hmtt-user.yaml
```

并同步到 Nacos：

```text
Namespace: dev
Group: HMTT_GROUP
Data ID: hmtt-user.yaml
```

查看用户表：

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker exec hmtt-mysql mysql -uhmtt -phmtt123456 hmtt_user -e "SHOW CREATE TABLE user_account\G"
```

查看 Flyway 历史：

```powershell
$env:DOCKER_CONFIG='E:\workp\hmsc\.docker-cli-config'
docker exec hmtt-mysql mysql -uhmtt -phmtt123456 hmtt_user -e "SELECT version, description, success FROM flyway_schema_history;"
```

## 9. 脚本版本管理

数据库脚本必须纳入版本管理，但本地数据目录不能提交。

推荐目录：

```text
docs/db
├── README.md
├── schema
│   ├── hmtt_user.sql
│   └── hmtt_article.sql
└── migration
    ├── V1__init_user_tables.sql
    └── V2__init_article_tables.sql
```

第一阶段从 `hmtt-user` 开始使用 Flyway 做数据库版本迁移。没有接入 Flyway 的服务，结构变更也必须先写 SQL 脚本，不能只在图形界面手动修改。

## 10. 本地联调数据

本地联调账号不属于生产数据库迁移，统一保存在 `docs/db/dev-seed-users.sql`，由开发人员按需在 `hmtt_user` 数据库中手动执行。

当前脚本会创建或更新本地审核员：

```text
手机号：13900002002
密码：hmtt123456
角色：AUDITOR
```

脚本使用 `ON DUPLICATE KEY UPDATE`，可重复执行。严禁将此类测试账号写入 Flyway 的 `V3__xxx.sql`，否则测试账号会在生产环境自动创建。

## 11. 开发连接方式

可以使用以下方式连接本地 MySQL：

```text
DataGrip
IntelliJ Database
DBeaver
Navicat
mysql 命令行
```

图形化工具和命令行本质相同，都是连接 MySQL 后执行 SQL。

开发阶段可以通过数据库客户端查看数据、调试 SQL。重要结构变更应写入 SQL 脚本，不建议只在图形界面手动修改。

## 12. 生产设计说明

第一阶段不实现以下内容：

```text
MySQL 主从
读写分离
分库分表
数据库中间件
自动分片
```

生产环境建议方向：

```text
小规模生产：
云 RDS 高可用版或 MySQL 主从

中等规模：
MySQL 主从 + 备份 + 慢 SQL 监控 + 读写分离

大规模文章数据：
按文章 ID 或发布时间预留分表扩展思路
```

本项目第一阶段重点是先保证用户服务、文章服务、网关、Nacos、MySQL、Redis、RabbitMQ 的基础链路完整。
