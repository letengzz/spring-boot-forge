# [=projectName]

基于 Spring Boot [=springBootVersion] + Java [=javaVersion] 的四层职责骨架，由 forge-generator（FreeMarker）生成。

## 结构

```text
platform/      平台基础（platform-api / platform-common / platform-core + 可选平台模块）
business/      业务中心（user-center / product-center）
integration/   外部集成（third-party-api / message-queue + 可选集成模块）
application/   交付形态（admin-web / mobile-api，可独立启动与打包）
```

依赖方向：`application -> platform / business / integration`，`business -> platform`，`integration` 独立。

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

- 生成回执位于 `generator.config.json`，记录项目坐标、选择与规则提示。
- 可选模块只与 `platform/pom.xml`、`integration/pom.xml` 的 `<modules>` 及 `application/pom.xml` 的依赖关联，可按需增删。
- `application.yml` 中的日志级别按基础包名 `[=basePackage]` 配置，可直接调整。
