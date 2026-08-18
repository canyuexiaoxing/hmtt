# Code Comments Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为用户服务现有公共契约、领域模型和认证安全规则补充有实际维护价值的中文注释。

**Architecture:** 仅修改 JavaDoc 和行内注释，不调整类结构、方法签名、业务判断或数据库访问行为。公共契约说明用途和参数，领域字段说明业务语义，安全逻辑说明设计原因。

**Tech Stack:** Java 17、Spring Boot、MyBatis-Plus、BCrypt、Maven

## Global Constraints

- 使用中文注释。
- 不给 Getter、Setter、构造器和简单赋值添加重复代码含义的注释。
- 不修改任何运行时行为。
- 修改后执行 `mvn -pl hmtt-user -am test`。

---

### Task 1: 补充公共契约和领域模型注释

**Files:**
- Modify: `hmtt-common/src/main/java/com/hmtt/common/web/Result.java`
- Modify: `hmtt-user/src/main/java/com/hmtt/user/service/AuthService.java`
- Modify: `hmtt-user/src/main/java/com/hmtt/user/security/PasswordService.java`
- Modify: `hmtt-user/src/main/java/com/hmtt/user/domain/entity/UserAccount.java`

**Interfaces:**
- Consumes: 现有类、方法和字段定义
- Produces: 不改变任何接口，仅增加 JavaDoc

- [x] **Step 1: 为公共类、接口和方法添加职责说明**
- [x] **Step 2: 为用户状态、密码摘要和逻辑删除字段添加业务语义**
- [x] **Step 3: 检查注释是否重复代码表面含义**

### Task 2: 补充认证安全规则注释并验证

**Files:**
- Modify: `hmtt-user/src/main/java/com/hmtt/user/service/impl/AuthServiceImpl.java`
- Test: `hmtt-user/src/test/java/com/hmtt/user/service/AuthServiceTest.java`

**Interfaces:**
- Consumes: `AuthService.passwordLogin(PasswordLoginCommand)`
- Produces: 保持现有登录行为不变

- [x] **Step 1: 说明统一错误提示、禁用账号判断和响应字段筛选的原因**
- [x] **Step 2: 运行 `mvn -pl hmtt-user -am test`**
- [x] **Step 3: 确认所有模块构建成功且测试失败数为 0**
