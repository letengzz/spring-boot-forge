# spring-boot-forge

Spring Boot 4 分层模块化骨架 + 基于 **FreeMarker** 的独立项目生成器。

仓库本身是一个可构建的四层骨架示例（`platform / business / integration / application`），
`generator/` 模块读取候选清单与选择，用 FreeMarker 模板渲染出一份完整、干净、可独立构建的新工程。

```
克隆 → 构建 generator → 选择模块（浏览器页面 / CLI / selection.json / 交互问答）→ FreeMarker 渲染 → 得到自己的分层工程
```

## 技术栈

| 项目 | 版本 / 方案 |
| --- | --- |
| Spring Boot | 4.2.1（模块化 starter） |
| Java | 25（构建生成器与生成工程均需 JDK 25；虚拟线程） |
| Spring Framework | 7.1.x（API 版本控制、JdbcClient、HTTP Service Client） |
| Jakarta EE | 11（Servlet 6.1、Validation 3.1） |
| JSON | Jackson 3.1.10（`tools.jackson`，覆盖 Boot BOM 以包含安全修复） |
| 空安全 | JSpecify `@NullMarked` / `@Nullable` |
| 测试 | JUnit 6、MockMvcTester、RestTestClient、`@MockitoBean` |
| 可观测性 | Actuator + OpenTelemetry |
| 生成器 | FreeMarker 2.3.35（模板引擎）+ Jackson 3 + 内置 Web 页面（JDK HttpServer）+ Maven Shade（可执行 jar） |

## 目录结构

```
spring-boot-forge/
├── pom.xml                       # 父 POM（四层骨架，同时聚合 generator 模块）
├── platform/                     # 平台基础
│   ├── platform-api/             # 统一响应、错误码、领域异常、领域事件端口（对外契约）
│   ├── platform-common/          # 通用工具与约定
│   └── platform-core/            # 横切 web 约定、异常处理、运行时探针
├── business/                     # 业务中心
│   ├── user-center/              # 用户领域
│   └── product-center/           # 商品领域
├── integration/                  # 外部集成
│   ├── third-party-api/          # Spring 7 声明式 HTTP 客户端 (@HttpExchange)
│   └── message-queue/            # 事件发布端口的日志适配器
├── application/                  # 交付形态
│   ├── admin-web/                # 管理后台 Web API，完整字段 + API 版本控制
│   └── mobile-api/               # 移动端精简 API，只暴露摘要
├── generator/                    # 独立生成器模块（不继承骨架父 POM）
│   ├── pom.xml
│   ├── src/main/java/io/github/letengzz/forge/generator/
│   │   ├── GeneratorCli.java     # 入口：默认启动页面；也支持 --selection / --defaults / 交互问答 / --list
│   │   ├── GeneratorServer.java  # 内置 Web 服务（JDK HttpServer，仅监听 127.0.0.1）：页面 + JSON API
│   │   ├── GeneratorEngine.java  # 选择归一化、坐标解析、模板收集、FreeMarker 渲染、产物校验
│   │   └── GeneratorModel.java   # record 数据契约
│   └── src/main/resources/
│       ├── options.json          # 候选清单、默认坐标、默认端口与数据源、规则
│       ├── web/index.html        # 生成器页面（单文件，无外部依赖）
│       └── templates/            # FreeMarker 模板树（见下文）
└── README.md
```

**依赖方向**：`application → platform / business / integration`，`business → platform`，`integration → platform-api`（仅依赖平台契约，不依赖 business / application）。领域事件端口 `DomainEvent` / `EventPublisher` 位于 `platform-api`，`business` 可直接发布事件，`integration/message-queue` 只提供适配实现。

## 快速开始

```bash
# 1) 构建生成器（根目录构建会一并编译四层骨架与 generator 测试）
./mvnw -pl generator clean package

# 2) 浏览器页面（默认行为）：启动后自动打开 http://127.0.0.1:8090/
java -jar generator/target/forge-generator.jar
java -jar generator/target/forge-generator.jar --web --port 8091 --no-open

# 3) 命令行生成：默认配置 / 选择文件 / 交互问答 三选一
java -jar generator/target/forge-generator.jar --defaults --out ../my-app
java -jar generator/target/forge-generator.jar --selection sel.json --out ../my-app
java -jar generator/target/forge-generator.jar --out ../my-app

# 4) 构建生成的工程
cd ../my-app
./mvnw clean verify
./mvnw -pl application/admin-web spring-boot:run
./mvnw -pl application/mobile-api spring-boot:run
```

生成器 `--help` 列出全部参数；`--list` 打印候选清单。

### 浏览器页面

不带参数（或 `--web` / `--serve`）启动时，生成器会在 `127.0.0.1:8090` 起一个本地页面（可用 `--port` 改端口，`--no-open` 不自动打开浏览器）：

- 填写项目坐标、选择缓存 / 安全认证 / 持久化 / 基础配置，按 dev / prod 调整两个应用的端口与数据源
- **预览计划**：调用 `POST /api/plan`，只做校验与试运行，返回模块、基础配置、规则提示与文件清单，不写磁盘
- **生成项目**：调用 `POST /api/generate`，用同一套 FreeMarker 引擎渲染并校验产物，展示输出目录与下一步命令
- 页面与 CLI 共用 `options.json`、校验逻辑和生成引擎；服务仅监听本机回环地址，页面为单文件静态资源，无外部依赖
- 请求校验：`Host` 必须指向本机、`Origin`（若存在）必须同源、POST 必须为 `application/json`，跨站或不符请求返回 403 / 415，避免浏览器里的其他页面驱动本机生成器写文件

页面使用的 JSON 接口：`GET /api/options`（候选清单与默认值）、`POST /api/plan`（选择对象，预演）、`POST /api/generate`（`{selection, out, force}`）。

### 命令行参数

| 参数 | 说明 |
| --- | --- |
| `--web` / `--serve` | 启动浏览器页面（默认端口 8090） |
| `--port <n>` | Web 页面端口，需与 `--web` 同用 |
| `--no-open` | 启动页面时不自动打开浏览器 |
| `--interactive` | 强制使用命令行交互问答 |
| `--selection <file>` | 选择文件（JSON） |
| `--defaults` | 使用全部默认值，不进入交互 |
| `--out <dir>` | 输出目录（默认 `./<项目名>`）；非空目录需 `--force` |
| `--project <name>` | 项目名，默认 `forge`（根 artifactId 为 `<name>-parent`） |
| `--group <groupId>` | groupId，默认 `io.github.letengzz` |
| `--package <pkg>` | 基础包名，默认 `<groupId>.<项目名规范化>`（如 `io.github.letengzz.forge`） |
| `--version <ver>` | 项目版本，默认 `0.0.1-SNAPSHOT` |
| `--java <ver>` / `--boot <ver>` | Java 版本（25）/ Spring Boot 版本（4.2.1） |
| `--force` | 输出目录非空时重新生成：覆盖同名文件，并按上次回执清理本次不再需要的旧文件（取消的模块目录、profile 配置等） |
| `--dry-run` | 只打印计划与待生成文件，不写磁盘 |
| `--list` / `--help` | 候选清单 / 帮助 |

默认行为：不带参数或 `--web` 启动页面；带 `--selection` / `--defaults` 等生成参数时走命令行；只带 `--out` 等参数而未给选择时进入交互问答。Web 模式不能与命令行生成参数混用，`--selection`、`--defaults`、`--interactive` 三种输入方式互斥。

`--force` 只在输出目录带有有效 `generator.config.json` 回执（`generator` 为 `forge-generator`）时清理旧生成文件：只删除当前模板树可能生成且不在本次输出中的普通文件，拒绝路径穿越与符号链接，旧版回执缺少 `files` 时同样按模板可生成路径兜底；目录里的其他文件不会删除。生成先写入同父目录临时目录并校验，成功后再落盘，替换旧回执后才结束。

优先级：命令行参数 > `selection.json` 的 `project` 段 > `options.json` 默认值。

### 选择文件示例

```json
{
  "project": {
    "name": "demo-app",
    "groupId": "com.example",
    "package": "com.example.demoapp"
  },
  "cache": "redis",
  "security": "sa-token",
  "persistence": "jpa",
  "foundation": ["env-config", "cors", "openapi", "structured-logging"],
  "environments": {
    "dev": {
      "ports": { "admin-web": 8080, "mobile-api": 8081 },
      "datasource": { "url": "jdbc:h2:mem:devdb;DB_CLOSE_DELAY=-1", "username": "devuser", "password": "devpass" }
    },
    "prod": {
      "ports": { "admin-web": 9090, "mobile-api": 9091 },
      "datasource": { "url": "jdbc:h2:mem:proddb;DB_CLOSE_DELAY=-1", "username": "produser", "password": "prodpass" }
    }
  }
}
```

旧选择文件里的 `auth` 字段仍可导入，会映射到 `security`。生成前会拒绝非法选项、未知分组、非对象结构、未知字段、越界端口、同一环境内 `admin-web` 与 `mobile-api` 端口冲突，以及未选持久化却填写数据源的选择；dev 与 prod 使用相同端口是允许的（profile 互斥）。

## 可选模块

| 分组 | 选项 | 生成位置 | 归属层 | 说明 |
| --- | --- | --- | --- | --- |
| 缓存 | none / **Redis** | `integration/cache-redis` | integration | `spring-boot-starter-data-redis`，含 `StringRedisTemplate` 示例 |
| 安全认证 | none / **Spring Security** / **Sa-Token** | `platform/platform-security` 或 `platform/platform-auth` | platform | 单选互斥，只会生成其中一个；两者默认拒绝（仅健康检查/OpenAPI 公开，其余接口要求认证，无状态；测试或自定义登录流程可用 `forge.security.enabled=false`），Spring Security 返回 401/403 JSON 信封，Sa-Token 用 `sa-token-spring-boot4-starter` 1.46.0，默认拦截器校验登录并把 `NotLoginException` 等映射为统一信封 |
| 持久化 | none / **JDBC** / **JPA** / **MyBatis-Plus** / **MyBatis-Flex** | `integration/persistence-*` | integration | H2 内存库示例；JPA/MP/Flex 模块自带扫描配置类注册实体/仓库/Mapper；MP 用 `mybatis-plus-spring-boot4-starter` 3.5.19，Flex 用 `mybatis-flex-spring-boot4-starter` 1.11.8 |
| 基础配置 | 环境分层 / CORS / OpenAPI / 结构化日志 | 两个 `application/*` | application | 多选；`env-config` 按 dev/prod 写端口与数据库；OpenAPI 用 springdoc 3.3.0 |

### 按环境配置

- 勾选基础配置里的 `env-config` 后，两个交付应用各生成 `application-dev.yml` / `application-prod.yml`
- **端口**：`admin-web` 与 `mobile-api` 各自独立，默认 8080 / 8081，可分别改成 1–65535；基础 `application.yml` 的 `server.port` 取 dev 端口，两个应用不启用 profile 同时启动也不会冲突
- **数据库**：只有选中持久化框架时才写 `datasource` 段（URL / 用户名 / 密码 / 驱动），留空用 `options.json` 的 H2 默认值
- 未勾选 `env-config` 时不生成这些文件，dev 端口与数据源（若选了持久化）直接写入各应用的 `application.yml`；未选持久化时不会写 `datasource`

## FreeMarker 模板

模板位于 `generator/src/main/resources/templates/`：

```
templates/
├── project/       # 每次都会生成：四层骨架（POM、Java 源码、测试、application.yml、README、.gitignore）
├── modules/       # 按模块路径生成：platform/platform-security、platform/platform-auth、
│                  # integration/cache-redis、integration/persistence-{jdbc,jpa,mybatis-plus,mybatis-flex}
├── foundations/   # 按基础配置项生成：env-config（4 份环境 yml）、cors（2 份 CorsConfig）、openapi（1 份 OpenApiConfig）
└── wrapper/       # 原样复制：mvnw、mvnw.cmd、.mvn/wrapper/*
```

约定：

- 需要渲染的文件统一以 **`.ftl`** 结尾，输出时去掉后缀；其余文件按字节原样复制
- 路径中的 `__PKG__` 会替换为基础包名对应的目录（如 `com/example/demoapp`）
- 模板指令采用**方括号语法**：插值 `[=expr]`、条件 `[#if ...]`、循环 `[#list ... as item]`
  - 这样 Spring 占位符 `${REDIS_HOST:localhost}`、`${forge.cors.allowed-origins:...}` 与 Maven 属性 `${project.groupId}`、`${project.version}` 都能原样保留，无需转义
- 引擎渲染完成后自动校验：根 POM 的层模块、分组 POM 的子模块声明、`application/pom.xml` 的模块与外部依赖、模块目录与 POM 坐标、基础配置文件、生成回执 `generator.config.json`（含生成文件清单 `files`，`selection` 中密码等敏感字段已脱敏为 `***`），以及渲染产物中不残留 `[=` / `[#` 模板标记
- 预设有 `projectDefaults`（名称、groupId、版本、Java / Boot 版本）、`environmentDefaults`（端口）、`databaseDefaults`（H2）与冲突提示规则

## 分支管理

采用「主干开发 + Spring Boot 版本维护分支 + 短期特性分支」：

| 分支 | 用途 |
| --- | --- |
| `main` | 默认分支与开发主干，跟随最新 Spring Boot 支持线（当前 `4.2.1`） |
| `boot/<major.minor>` | Spring Boot 版本维护线，当前 `boot/4.2`，用于 `4.2.x` 的发布与补丁 |
| `feat/*`、`fix/*`、`refactor/*`、`docs/*`、`chore/*` | 短期分支，从 `main` 切出，PR 合回后删除 |

标签格式为 `v<生成器版本>-boot<Spring Boot 版本>`，如 `v0.1.0-boot4.2.0`。完整工作流、升级新 Spring Boot 版本的步骤与命令速查见 [`docs/branching.md`](docs/branching.md)。

## Agent Skill

仓库内置项目级技能 `.workbuddy/skills/spring-boot-forge/`，让 AI 助手按统一流程使用和扩展本项目：

```text
.workbuddy/skills/spring-boot-forge/
├── SKILL.md                        # 触发场景、生成流程、仓库维护原则、分支发布约定
└── references/
    ├── selection-schema.md         # 选择 JSON 全字段、CLI 参数、校验规则、回执与 Web API
    └── maintenance.md              # 模板映射、上下文变量、新增模块/基础配置、升级 Boot 版本清单
```

在 WorkBuddy 中打开本仓库即可自动识别该技能；如需在其他工作区使用，可复制到用户技能目录：

```bash
cp -r .workbuddy/skills/spring-boot-forge ~/.workbuddy/skills/
```

## 骨架自带约定

- record DTO + JSpecify 空安全 + 统一 `ApiResponse`
- 统一异常处理：业务异常与框架异常（含参数校验 `ConstraintViolationException`、Sa-Token 未登录/无权限）都输出 `ApiResponse` 信封，并保留 HTTP 语义（400 / 401 / 403 / 404 / 405 / 406 / 415），仅未知异常返回 500
- 跨域：`cors` 默认只放行本地开发来源，`allowCredentials` 默认关闭（`forge.cors.allow-credentials`），请求头按需列举
- 结构化日志：勾选后在 `application.yml` 写入 `logging.structured.format.console: ecs`
- Spring Framework 7 API 版本控制：`API-Version` Header（默认 v1，v2 返回完整 `Product`）
- 声明式 HTTP 客户端（`@HttpExchange`）与事件发布抽象（`platform-api` 端口 + `integration/message-queue` 默认日志适配器）
- 虚拟线程：`spring.threads.virtual.enabled=true`
- 测试：`MockMvcTester`、`RestTestClient`、`@MockitoBean`（`@MockBean` 在 Boot 4 已移除）
