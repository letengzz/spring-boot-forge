---
name: spring-boot-forge
description: 使用 spring-boot-forge 生成或维护 Spring Boot 4 四层骨架工程。当用户要求按需选择 Redis、Spring Security、Sa-Token、JDBC、JPA、MyBatis-Plus、MyBatis-Flex 与基础配置（环境分层、CORS、OpenAPI、结构化日志）生成新项目、设置 dev/prod 端口与数据源，或修改本仓库的 generator、options.json、FreeMarker 模板与发布流程时使用。
agent_created: true
---

# spring-boot-forge

## 概述

`spring-boot-forge` 是一个 Spring Boot 4.2.1 / Java 25 的四层模块化骨架（`platform` / `business` / `integration` / `application`），以及配套的独立 FreeMarker 生成器 `generator/`（提供 CLI 与浏览器页面）。生成器根据选择输出一份完整、干净、可独立构建的新工程。

核心原则：

- 新建工程调用生成器，不手工复制仓库目录或手写整套 POM / 启动类。
- 仓库根目录是**基线骨架**（只含默认依赖与模块）；可选模块与基础配置只存在于 `generator/src/main/resources/templates/` 的 `modules/`、`foundations/` 中，由 `options.json` 驱动。
- 修改基线骨架的通用文件（POM、Java 源码、测试、`application.yml`）时，**同时**修改根目录文件与 `templates/project/` 下对应模板。
- 每次功能或修复完成并验证通过后，用 Conventional Commits（中文描述）提交到 git；提交前不要破坏生成的工程构建。

## 决定做什么

| 用户意图 | 做法 |
| --- | --- |
| 新建一个 Spring Boot 4 分层工程，或选择模块生成项目 | 构建并调用 `forge-generator.jar`（见下一节） |
| 只是查看有哪些选项 | `--list`、`--help`，或读 `generator/src/main/resources/options.json` |
| 增删改可选模块、基础配置、默认值、规则 | 修改 `options.json`、模板、必要的引擎代码与测试，见 `references/maintenance.md` |
| 修改骨架通用代码或约定 | 同步修改根目录文件与 `templates/project/` 模板；如涉及条件配置再改引擎上下文 |
| 回答生成物如何配置 / 端口、数据源在哪 | 参考 `references/selection-schema.md` 与生成工程内的 `README.md` |
| 升级 Spring Boot 版本、分支与发版 | 遵循 `docs/branching.md`；版本维护分支为 `boot/<major.minor>`（当前 `boot/4.2`） |

## 生成新工程

使用 JDK 25 与仓库的 Maven Wrapper。以下命令在仓库根目录执行：

```bash
# 1) 构建生成器（会运行 generator 单元测试）
./mvnw -B -pl generator clean package
#    或独立构建：mvn -B -f generator/pom.xml clean package

# 2) 预演：只校验并打印模块、规则提示、步骤与文件清单，不写磁盘
java -jar generator/target/forge-generator.jar --selection sel.json --out /abs/path/my-app --dry-run

# 3) 生成
java -jar generator/target/forge-generator.jar --selection sel.json --out /abs/path/my-app

# 4) 构建生成物并确认可用
cd /abs/path/my-app && ./mvnw -B clean verify
```

其他入口：

- **默认选项**：`--defaults --out /abs/path/my-app`（不使用选择文件，也不进入交互）。
- **交互问答**：`--out /abs/path/my-app`（不带选择参数时进入交互，适合人工逐步选择）。
- **浏览器页面**：不传参数或 `--web`，默认监听 `http://127.0.0.1:8090/` 并尝试打开浏览器；`--port <1-65535>` 改端口，`--no-open` 不打开浏览器。页面与 CLI 共用同一引擎，Web 模式不能与 `--selection` / `--defaults` / `--out` 等生成参数混用。
- **覆盖已有目录**：`--force`。仅在目标目录非空时使用，且只清理上次生成回执 `generator.config.json` 记录过、本次不再输出的文件；目录非空且无 `--force` 会报错。
- **坐标覆盖**：`--project/--name`、`--group`、`--package`、`--version`、`--java`、`--boot`；优先级为命令行 > 选择文件的 `project` 段 > `options.json` 默认值。

选择模型（完整字段、校验与错误信息见 `references/selection-schema.md`）：

| 分组 | 类型 | 可选值 | 默认 |
| --- | --- | --- | --- |
| `cache` | 单选 | `none`、`redis` | `none` |
| `security` | 单选 | `none`、`spring-security`、`sa-token`（两者互斥；默认均拒绝未认证请求，`forge.security.enabled=false` 仅用于测试/自定义登录流程） | `none` |
| `persistence` | 单选 | `none`、`jdbc`、`jpa`、`mybatis-plus`、`mybatis-flex` | `none` |
| `foundation` | 多选 | `env-config`、`cors`、`openapi`、`structured-logging` | `["env-config", "cors"]` |

选择文件的 `project` 段可选，字段为 `name`、`groupId`、`package`、`version`、`javaVersion`、`springBootVersion`；未给 `package` 时按 `<groupId>.<规范化项目名>` 派生（如 `com.example.demo-app` → `com.example.demoapp`）。旧字段 `auth` 仍映射到 `security`。

### 生成流程清单

1. 明确或推断需求：项目坐标、缓存、安全认证、持久化、基础配置、dev/prod 端口与数据源。用户未指定时使用默认值并告知。
2. 将选择写入临时 JSON 文件（放在仓库外或临时目录，不要提交测试选择文件或密码到仓库）。
3. 执行 `--dry-run`，检查输出目录解析结果、模块列表、规则提示与目标文件；确认 `out` 不是仓库源码目录。
4. 正式生成；只输出用户需要的文件，不在仓库内留下临时产物。
5. 检查生成物根目录的 `generator.config.json` 回执，再构建生成工程 `./mvnw -B clean verify`（首次可能需下载依赖）。
6. 汇报生成结果、模块与路径、验证结论、启动命令（`./mvnw -pl application/admin-web spring-boot:run` 等）以及注意事项。

### 运行与行为事实

- 默认端口：`admin-web` 8080，`mobile-api` 8081；同一环境内两个应用不能同端口，dev 与 prod 可相同。
- 基础 `application.yml` 始终写 `server.port`（取 dev 端口）；选择持久化时写 `datasource`（未勾选 `env-config` 也生效，使用归一化后的 dev 数据源）。勾选 `env-config` 会额外生成两个应用各自的 `application-dev.yml` / `application-prod.yml`，按 profile 覆盖端口与数据源。
- 选择 Redis 但本机未启动 Redis 时，`/actuator/health` 整体为 DOWN（Redis 健康指示器），`/actuator/health/liveness`、`/actuator/health/readiness` 为 UP，业务接口正常；这是预期行为，不是生成缺陷。
- 统一异常处理输出 `ApiResponse` 信封并保留 HTTP 语义：404（未知路径）、400（参数错误/非法 JSON/约束校验）、401/403（Spring Security 或 Sa-Token 认证失败）、405（方法不支持）、415（媒体类型不支持），未知异常 500。
- 领域事件端口 `DomainEvent` / `EventPublisher` 在 `platform-api`，`integration/message-queue` 仅提供日志适配器；避免 business 依赖 integration。
- 生成的工程是独立 Maven 工程，不依赖本仓库或生成器；`mvnw` 与 `.mvn/wrapper/` 已包含。

## 维护本仓库

改动任何模板或基线代码前，先读 `references/maintenance.md`，其中包含模板映射、完整上下文变量、新增模块/基础配置清单、FreeMarker 陷阱与验证矩阵。要点：

- 模板语法统一使用**方括号**：`[=expr]`、`[#if ...]`、`[#list ... as item]`、`[/#if]`、`[/#list]`，这样 Spring 占位符 `${REDIS_HOST:localhost}` 与 Maven 属性 `${project.groupId}` 无需转义。
- `.ftl` 渲染后去后缀，其余文件原样复制；路径中的 `__PKG__` 替换为基础包路径。
- 数值输出前调用过 `configuration.setNumberFormat("computer")`，避免端口渲染成 `18,090`；FreeMarker 的 `?json_string` **不会**自动加引号，YAML 中需要写成 `url: "[=datasource.url?json_string]"` 形式。
- 生成器在内存中规划模块与依赖：可选模块的 Maven 依赖写在模块自己的 `pom.xml.ftl`（父 POM 为所在层聚合 POM），基础配置的 `appDeps`（如 `openapi`）追加到 `application/pom.xml`；模块 artifact 自动加入根 POM 的 `dependencyManagement` 与 `application` 依赖。
- 渲染完成后 `verify()` 校验 POM 结构、模块目录、基础配置产物、回执与未渲染标记 `[=` / `[#`；任何改动后都要让生成器测试与生成物构建都通过。
- 验证命令：

  ```bash
  mvn -B -f generator/pom.xml clean test        # 生成器单元测试（GeneratorEngineTest + GeneratorServerTest）
  ./mvnw -B clean verify                         # 根仓库全部模块
  ```

- 仓库存在两类预期差异：根目录是 `no optional modules` 的基线骨架，生成器默认选择会额外生成 `env-config` / `cors` 产物；根 POM 使用具体坐标而模板使用 FreeMarker 表达式。不要机械要求两边逐字节一致。

## 分支与发布

- 长期分支：`main`（开发主干，跟随最新 Spring Boot 支持线，当前 4.2.1）与 `boot/4.2`（Spring Boot 4.2.x 维护/发布线）。
- 短期分支从 `main` 切出：`feat/<topic>`、`fix/<topic>`、`refactor/<topic>`、`docs/<topic>`、`chore/<topic>`，PR Squash 合并后删除。
- 发布标签打在 `boot/<major.minor>` 上，格式 `v<生成器版本>-boot<Spring Boot 版本>`，当前已有 `v0.1.0-boot4.2.0`。
- 提交规范：`<type>(<scope>): <中文描述>`；完成一项功能或修复并验证后立即提交。
- 未经用户要求不要推送、改标签或改写远程历史；完整流程见仓库 `docs/branching.md`。

## 参考资源

- `references/selection-schema.md`：选择 JSON 全字段与校验规则、CLI 全参数与模式、环境端口/数据源语义、生成回执、Web API 与常见错误。
- `references/maintenance.md`：仓库与模板映射、模板上下文变量、FreeMarker 约定与陷阱、新增模块/基础配置/升级 Boot 版本步骤、测试与已知注意事项。
- 仓库文档：`README.md`（快速开始、CLI、模板说明）、`docs/branching.md`（分支与发版）、`generator/src/main/resources/options.json`（候选清单与默认值）。
