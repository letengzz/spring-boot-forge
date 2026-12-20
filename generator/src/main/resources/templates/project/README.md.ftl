# [=projectName]

基于 Spring Boot [=springBootVersion] + Java [=javaVersion] 的四层职责骨架，由 forge-generator（FreeMarker）生成。

## 结构

```text
platform/      平台基础（platform-api / platform-common / platform-core + 可选平台模块）
business/      业务中心（user-center / product-center）
integration/   外部集成（third-party-api / message-queue + 可选集成模块）
application/   交付形态（admin-web / mobile-api，可独立启动与打包）
```

依赖方向：`application -> platform / business / integration`，`business -> platform`，`integration -> platform-api`（仅依赖平台契约，不依赖 business / application）。领域事件端口 `DomainEvent` / `EventPublisher` 位于 `platform-api`，`integration/message-queue` 仅提供适配实现。

## 已选模块

[#if selectedOptions?has_content]
[#list selectedOptions as option]
- **[=option.groupLabel]**：[=option.label]（`[=option.value]`）[#if option.module?has_content] → `[=option.module]`[/#if]
[/#list]
[#else]
- 未选择额外模块
[/#if]

[#if envConfig]
环境分层配置已启用：`application/admin-web` 与 `application/mobile-api` 下各有 `application-dev.yml` / `application-prod.yml`。
[#else]
未启用环境分层配置：端口与数据源（若选了持久化）已直接写入各应用的 `application.yml`，可直接修改。
[/#if]

## 构建与运行

```bash
./mvnw clean verify

# 独立启动任一交付应用
./mvnw -pl application/admin-web spring-boot:run
./mvnw -pl application/mobile-api spring-boot:run

# 使用环境配置启动
./mvnw -pl application/admin-web spring-boot:run -Dspring-boot.run.profiles=dev
```

健康检查：`GET /actuator/health`。

## 说明

- 生成回执位于 `generator.config.json`，记录项目坐标、选择（密码等敏感字段已脱敏为 `***`）与规则提示；该文件已在 `.gitignore` 中忽略。
- 可选模块只与 `platform/pom.xml`、`integration/pom.xml` 的 `<modules>` 及 `application/pom.xml` 的依赖关联，可按需增删。
- 持久化模块自带扫描配置（JPA 的 `EntityScan`/`EnableJpaRepositories`，MyBatis 的 `MapperScan`），示例接口不会自动写入业务 Service；业务持久化需按需接线。
- `application.yml` 中的日志级别按基础包名 `[=basePackage]` 配置，可直接调整。
[#if springSecurity]
- Spring Security 默认拒绝访问：仅 `/actuator/health/**`、`/actuator/info` 与 OpenAPI 文档公开，其余接口需认证且无状态；测试通过 `forge.security.enabled=false` 关闭过滤链，生产请配置真实用户源。
[/#if]
[#if saToken]
- Sa-Token 默认拒绝访问：拦截器对除 `/actuator/health/**`、`/actuator/info` 与 OpenAPI 文档外的请求执行登录校验，未登录/无权限返回统一 JSON 信封（401/403）；测试通过 `forge.security.enabled=false` 关闭校验。登录端点需自行实现并调用 `StpUtil.login(userId)`，注解鉴权（`@SaCheckLogin` / `@SaCheckRole`）继续生效。
[/#if]
[#if cors]
- CORS 来源通过 `forge.cors.allowed-origins` 配置（逗号分隔），`forge.cors.allow-credentials` 默认 `false`；开启凭据时不要使用 `*`。
[/#if]
[#if envConfig]
- dev profile 不再暴露全部 Actuator 端点（限制为 health/info/metrics/loggers）；prod 默认更严格。
[/#if]
