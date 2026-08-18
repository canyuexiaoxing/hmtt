# Redis Local Environment

This directory records the local Redis container used by the hmtt project.

## Container

- Image: `redis:7.2-alpine`
- Container name: `hmtt-redis`
- Port: `6379`
- Password: `hmtt123456`
- Data directory on Windows: `E:\workp\hmsc\docker\data\redis`
- Data directory in container: `/data`

## Start

Run from the project root:

```powershell
docker compose up -d redis
```

## Verify

```powershell
docker exec -it hmtt-redis redis-cli -a hmtt123456 ping
```

Expected result:

```text
PONG
```

## Connect From Application

Spring Boot services should use the business Redis password:

```yaml
spring:
  data:
    redis:
      host: localhost
      port: 6379
      password: hmtt123456
```

## Why Single Node

Local development uses a single Redis node because it is light and easy to debug.
Production should not use this topology directly. A production environment should
use Redis Sentinel for high availability or Redis Cluster when data sharding is
required.

## Persistence

The local container enables AOF:

```text
appendonly yes
appendfsync everysec
```

This keeps Redis data under `docker/data/redis` so the data survives container
restart and recreation.
