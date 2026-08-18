# Gateway Routing Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make `hmtt-gateway` the Nacos-discovered HTTP entry point that forwards `/api/v1/auth/**` to `hmtt-user`.

**Architecture:** `hmtt-gateway` is a reactive Spring Cloud Gateway service on port `51800`. Its bootstrap configuration obtains gateway routes from Nacos at `dev / HMTT_GROUP / hmtt-gateway.yaml`; the only route uses `lb://hmtt-user` so healthy Nacos instances are selected by Spring Cloud LoadBalancer.

**Tech Stack:** Java 17, Spring Boot 3.5.0, Spring Cloud 2025.0.0, Spring Cloud Gateway Server WebFlux, Spring Cloud Alibaba Nacos, JUnit 5.

## Global Constraints

- Use Java 17 for project, Maven Runner, and gateway run configuration.
- Do not enable discovery-locator automatic routes.
- Keep Nacos connection details in local bootstrap YAML; keep gateway port, routes, and CORS in Nacos.
- Keep login, refresh, and logout unauthenticated in this iteration.
- Never put private credentials or JWT keys in version-controlled configuration.

---

### Task 1: Create the Gateway Runtime and Route Binding Test

**Files:**
- Modify: `hmtt-gateway/pom.xml`
- Create: `hmtt-gateway/src/main/java/com/hmtt/gateway/GatewayApplication.java`
- Create: `hmtt-gateway/src/test/java/com/hmtt/gateway/GatewayRouteBindingTest.java`

**Interfaces:**
- Consumes: Spring Cloud Gateway route properties under `spring.cloud.gateway.server.webflux.routes`.
- Produces: a Spring Boot application named `hmtt-gateway` and a `RouteLocator` that resolves `hmtt-user-auth` to `lb://hmtt-user`.

- [x] **Step 1: Add a failing route-binding test**

```java
@SpringBootTest(
        classes = GatewayApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.cloud.nacos.config.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.gateway.server.webflux.routes[0].id=hmtt-user-auth",
                "spring.cloud.gateway.server.webflux.routes[0].uri=lb://hmtt-user",
                "spring.cloud.gateway.server.webflux.routes[0].predicates[0]=Path=/api/v1/auth/**"
        })
class GatewayRouteBindingTest {
    @Autowired
    private RouteLocator routeLocator;

    @Test
    void shouldResolveAuthenticationRouteToUserService() {
        Route route = routeLocator.getRoutes()
                .filter(candidate -> "hmtt-user-auth".equals(candidate.getId()))
                .blockFirst();

        assertThat(route).isNotNull();
        assertThat(route.getUri()).isEqualTo(URI.create("lb://hmtt-user"));
    }
}
```

- [x] **Step 2: Run the test and verify it fails because the gateway application/dependencies do not exist**

Run:

```powershell
mvn -pl hmtt-gateway -am -Dtest=GatewayRouteBindingTest test
```

Expected: compilation failure referring to the missing gateway application or gateway classes.

- [x] **Step 3: Add the minimal runtime dependencies and application entry point**

Add `spring-cloud-starter-gateway-server-webflux`, `spring-cloud-starter-loadbalancer`, `spring-cloud-starter-alibaba-nacos-discovery`, `spring-cloud-starter-alibaba-nacos-config`, and test-scoped `spring-boot-starter-test`. Add `GatewayApplication` with `@SpringBootApplication` and a standard `main` method.

- [x] **Step 4: Run the route-binding test and verify it passes**

Run:

```powershell
mvn -pl hmtt-gateway -am -Dtest=GatewayRouteBindingTest test
```

Expected: `GatewayRouteBindingTest` passes.

### Task 2: Add Bootstrap, Nacos Gateway Configuration, and Local Run Configuration

**Files:**
- Create: `hmtt-gateway/src/main/resources/application.yml`
- Create: `docs/nacos/dev/hmtt-gateway.yaml`
- Create: `.run/hmtt-gateway.run.xml`

**Interfaces:**
- Consumes: Nacos at `localhost:8848`, namespace `dev`, group `HMTT_GROUP`.
- Produces: gateway configuration Data ID `hmtt-gateway.yaml`, public port `51800`, and route ID `hmtt-user-auth`.

- [x] **Step 1: Create the bootstrap YAML**

Use application name `hmtt-gateway`, profile `dev`, Nacos Config and Discovery addresses `localhost:8848`, and environment-overridable namespace/group defaults `dev` and `HMTT_GROUP`. Import `optional:nacos:${spring.application.name}.yaml`.

- [x] **Step 2: Create the Nacos configuration source**

```yaml
server:
  port: 51800

spring:
  cloud:
    gateway:
      server:
        webflux:
          routes:
            - id: hmtt-user-auth
              uri: lb://hmtt-user
              predicates:
                - Path=/api/v1/auth/**
          globalcors:
            add-to-simple-url-handler-mapping: true
            cors-configurations:
              '[/**]':
                allowed-origin-patterns:
                  - http://localhost:*
                  - http://127.0.0.1:*
                allowed-methods:
                  - GET
                  - POST
                  - PUT
                  - DELETE
                  - OPTIONS
                allowed-headers:
                  - Authorization
                  - Content-Type
                allow-credentials: true
                max-age: 3600
```

- [x] **Step 3: Create IntelliJ run configuration**

Create `hmtt-gateway` Spring Boot configuration with module `hmtt-gateway`, main class `com.hmtt.gateway.GatewayApplication`, JDK 17 inherited from the project, and Nacos namespace/group environment variables matching the user service.

- [x] **Step 4: Compile the module**

Run:

```powershell
mvn -pl hmtt-gateway -am compile
```

Expected: compilation succeeds.

### Task 3: Publish Nacos Configuration and Perform End-to-End Verification

**Files:**
- Modify: `http/auth.http`
- Modify: `http-client.private.env.json` (local ignored file only)
- Modify: `docs/development/user-login-flow.md`

**Interfaces:**
- Consumes: live Nacos `dev / HMTT_GROUP`, a healthy `hmtt-user`, and local Redis/MySQL/Nacos Docker services.
- Produces: authentication requests through `http://localhost:51800`.

- [x] **Step 1: Publish `docs/nacos/dev/hmtt-gateway.yaml` to Nacos**

Use Data ID `hmtt-gateway.yaml`, Group `HMTT_GROUP`, Namespace `dev`, and YAML type. Verify it appears in the Nacos configuration list.

- [x] **Step 2: Start user service and gateway and verify Nacos registration**

Verify Nacos shows `hmtt-user` and `hmtt-gateway` as healthy in `dev / HMTT_GROUP`.

- [x] **Step 3: Change the local HTTP Client environment URL**

Set `baseUrl` to `http://localhost:51800` only in the ignored `http-client.private.env.json`; retain the same `/api/v1/auth/login` path.

- [x] **Step 4: Verify login through the gateway**

Run the login request from `http/auth.http` or Apifox. Confirm `200`, an Access Token, and `Set-Cookie` containing `HttpOnly`.

- [x] **Step 5: Verify CORS preflight**

Send an `OPTIONS /api/v1/auth/login` request with `Origin: http://localhost:5173` and `Access-Control-Request-Method: POST`. Confirm a successful CORS response with the matching `Access-Control-Allow-Origin` header.

- [x] **Step 6: Update the login flow document**

Replace the direct external-call diagram with `client -> hmtt-gateway -> hmtt-user`, while preserving the internal user-service login and Redis session flow.
