# spring-boot-forge

🔨 基于 **Spring Boot 4** 的模块化骨架：先跑通最小闭环，再按需组合 Redis、Sa-Token、Spring Security 等模块。

## 技术栈

| 项目 | 版本 / 方案 | 说明 |
| --- | --- | --- |
| Spring Boot | 4.2.0 | 当前稳定版，模块化 starter |
| Spring Framework | 7.0.x | 原生 API 版本控制、HTTP Service Client |
| Java | 25（基线 17） | 虚拟线程、record、switch 表达式 |
| Jakarta EE | 11（Servlet 6.1） | Validation 3.1 |
| JSON | Jackson 3（`tools.jackson`） | `JsonMapper` 自动配置 |
| 空安全 | JSpecify `@NullMarked` / `@Nullable` | 可叠加 NullAway 做编译期检查 |
| 测试 | JUnit 6、MockMvcTester、RestTestClient、`@MockitoBean` | Boot 4 新测试 API |
| 可观测性 | Actuator + OpenTelemetry starter | health / info / metrics |

## 模块结构

```
spring-boot-forge
├── pom.xml                  # 父 POM：Boot 4.2.0、Java 25、依赖管理
├── forge-common             # 通用契约：ApiResponse、ErrorCode、ApiException
└── forge-app                # 可运行应用：Web、校验、异常处理、Actuator、测试
```

## 快速开始

```bash
./mvnw clean verify                                  # 构建 + 测试
./mvnw -pl forge-app spring-boot:run                 # 开发运行
java -jar forge-app/target/forge-app-0.0.1-SNAPSHOT.jar  # 生产运行
```

## API 示例

骨架内置一个 `Widget` 示例域，用于演示分层、校验和 API 版本控制。

```bash
# 创建（201）
curl -X POST http://localhost:8080/api/widgets \
  -H 'Content-Type: application/json' \
  -d '{"name":"apple","description":"fruit"}'

# 列表
curl http://localhost:8080/api/widgets

# 默认版本 v1：只返回 id + name（Header 缺省时 default=1）
curl http://localhost:8080/api/widgets/{id}

# v2：返回完整字段
curl -H 'API-Version: 2' http://localhost:8080/api/widgets/{id}

# 虚拟线程探针：响应中应出现 VirtualThread
curl http://localhost:8080/api/system/thread

# 健康检查
curl http://localhost:8080/actuator/health
```

## 关键约定

- **模块化 starter**：用 `spring-boot-starter-webmvc` 而不是已弃用的 `spring-boot-starter-web`；测试用 `spring-boot-starter-webmvc-test`。
- **不可变 DTO**：请求/响应一律用 `record`；统一响应包在 `forge-common` 的 `ApiResponse`。
- **空安全**：包级 `@NullMarked`，可空返回值显式标注 `@Nullable`（见 `WidgetService.find`）。
- **API 版本控制**：`application.yml` 配置 `spring.mvc.apiversion`，控制器用 `@GetMapping(version = "...")`。
- **虚拟线程**：`spring.threads.virtual.enabled=true`，无需手写线程池。
- **异常处理**：`@RestControllerAdvice` 把异常转成统一 `ApiResponse`；`@MockBean` 已移除，测试用 `@MockitoBean`。

## 按需扩展模块

新增能力时建议新建一个 `forge-*` Maven 模块，在父 POM 的 `<modules>` 中登记，并在 `forge-app` 中按需要引入：

1. **Redis**：引入 Boot 4 对应的模块化 starter（如 `spring-boot-starter-data-redis`），配置 `spring.data.redis.*`。
2. **Spring Security**：使用 `spring-boot-starter-security`；oauth2 相关改为 `spring-boot-starter-security-oauth2-client` 等新名称。
3. **Sa-Token**：确认其版本已兼容 Spring Boot 4 / Spring Framework 7 后再引入，避免传递依赖冲突。
4. **持久化**：Flyway / Liquibase 在 Boot 4 中需要显式 starter（`spring-boot-starter-flyway` / `-liquibase`）。

> 升级提示：Boot 4 的自动配置已拆分为小型模块，仅引入依赖 JAR 不会触发自动配置，必须使用对应的 starter。
