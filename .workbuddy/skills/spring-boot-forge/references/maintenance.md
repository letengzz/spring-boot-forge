# 维护本仓库参考

面向修改 `generator/`、模板与基线骨架的任务。先读 `SKILL.md` 的原则，再按本文件执行。

## 仓库布局

```text
spring-boot-forge/
├── pom.xml                     # 基线父 POM（Spring Boot 4.2.1 parent，聚合四层 + generator）
├── platform/                   # 平台层：platform-api / platform-common / platform-core
├── business/                   # 业务层：user-center / product-center
├── integration/                # 集成层：third-party-api / message-queue（事件端口适配）
├── application/                # 交付层：admin-web、mobile-api
├── generator/                  # 独立生成器（不继承根 POM）
│   ├── pom.xml                 # FreeMarker 2.3.35 + Jackson 3.1.10 + JUnit 6；Shade 打可执行 jar
│   └── src/main/
│       ├── java/io/github/letengzz/forge/generator/
│       │   ├── GeneratorEngine.java   # 归一化、坐标解析、规划、模板收集、渲染、verify
│       │   ├── GeneratorCli.java      # CLI 与交互问答
│       │   ├── GeneratorServer.java   # 内置 HTTP 页面服务
│       │   └── GeneratorModel.java    # record 数据契约
│       └── resources/
│           ├── options.json           # 候选清单、默认坐标/端口/数据源、规则
│           ├── templates/             # FreeMarker 模板树（见下表）
│           └── web/index.html         # 单文件页面
├── docs/branching.md           # 分支与发版规范
├── README.md
└── .workbuddy/skills/spring-boot-forge/  # 本 Skill
```

根目录 = 基线骨架（不含 Redis / 安全认证 / 持久化等可选模块，也不含 `env-config` / `cors` / `openapi` 产物）；`generator` 默认选择会额外生成 `env-config` + `cors`。

## 模板树映射

| 模板前缀 | 渲染时机 | 内容 |
| --- | --- | --- |
| `templates/project/` | 每次生成 | 四层骨架全部文件（POM、Java 源码、测试、`application.yml`、README、`.gitignore`）；对应根目录基线 |
| `templates/modules/<layer>/<artifact>/` | 每个选中模块 | 模块 `pom.xml.ftl` 与源码；父 POM 为 `<layer>` 聚合 POM，目录路径即 `option.module` |
| `templates/foundations/<option>/` | 每个选中基础配置 | 镜像目标路径（如 `foundations/cors/application/admin-web/...`）；`env-config` 4 个 yml、`cors` 2 个 `CorsConfig`、`openapi` 1 个 `OpenApiConfig`；`structured-logging` 无文件，仅靠 yml 条件（`verify()` 同时检查两个应用 `application.yml` 的 `console: ecs`） |
| `templates/wrapper/` | 每次生成 | `mvnw`、`mvnw.cmd`、`.mvn/wrapper/*`，按字节复制 |

收集规则（`GeneratorEngine.collectEntries`）：

- 模板文件若以 `.ftl` 结尾则用 FreeMarker 渲染，输出时去掉 `.ftl`；其他按原字节复制。
- 输出相对路径中的 `__PKG__` 替换为 `basePackage` 对应目录（点换斜杠）。
- 模块/基础配置为空目录会报错（模块必须有模板文件；基础配置中 `structured-logging` 属于无文件特例）。
- 模板需同时支持从 `target/classes`（文件协议）与 shaded jar（jar 协议）枚举；改动资源打包方式时保持两者都可用。

## 模板上下文变量（`GeneratorEngine.context`）

| 变量 | 说明 |
| --- | --- |
| `projectName`、`groupId`、`basePackage`、`basePackagePath`、`version`、`javaVersion`、`springBootVersion` | 项目坐标与版本 |
| `cache`、`security`、`persistence` | 归一化后的字符串值 |
| `redis`、`springSecurity`、`saToken` | 对应布尔值 |
| `hasPersistence`、`jdbc`、`jpa`、`mybatisPlus`、`mybatisFlex` | 持久化布尔值；`hasPersistence` 为 `persistence != none` |
| `foundation` | 选中的基础配置列表 |
| `envConfig`、`cors`、`openapi`、`structuredLogging` | 基础配置布尔值 |
| `environments` | 归一化后的 `{dev:{ports,datasource?}, prod:{ports,datasource?}}` |
| `datasource` | 写入基础 `application.yml` 的数据源映射（归一化后的 dev 数据源；无持久化时取默认 H2） |
| `modules`、`moduleArtifacts`、`platformModules`、`integrationModules` | 选中模块路径与 artifact 名；聚合 POM 模板用 `platformModules` / `integrationModules` 循环 `<module>` |
| `managedDependencies` | 根 POM `dependencyManagement` 中追加的模块依赖（`${project.groupId}` / `${project.version}`） |
| `appDependencies` | 追加到 `application/pom.xml` 的依赖：选中模块 artifact + 选项的 `appDeps`（如 `openapi` 的 springdoc） |
| `selectedOptions`、`ruleHits` | 用于 README 与提示信息 |

## FreeMarker 约定与陷阱

- 配置为 `Configuration.VERSION_2_3_35` + `SQUARE_BRACKET_INTERPOLATION_SYNTAX` + `SQUARE_BRACKET_TAG_SYNTAX`、UTF-8、`RETHROW_HANDLER`、`setNumberFormat("computer")`。
- 模板中统一写方括号语法：`[=expr]`、`[#if flag]...[/#if]`、`[#list items as item]...[/#list]`。不要混用 `<#...>`，否则在方括号标签模式下不会被解析。
- Spring 占位符 `${REDIS_HOST:localhost}`、`${forge.cors.allowed-origins:...}` 与 Maven 属性 `${project.groupId}`、`${project.version}` 原样保留，不需要转义。
- 数值（尤其是端口）若不加 `numberFormat("computer")` 会按区域格式渲染成千分位 `18,090`；已全局设置，新增数字输出仍应测试。
- `?json_string` 只转义内容，不添加引号；YAML 字符串值需写成 `url: "[=datasource.url?json_string]"`。空密码渲染为 `""`。
- 避免在同一个 YAML 文件出现重复顶层 `spring:` 键；条件块内的子键要合并到现有 `spring:` 下或使用独立 profile 文件。
- 用 `[#if ...]` 包住整行时注意空行与缩进不影响 YAML 解析，但生成后的 yml 建议实际启动验证。
- 任何 `[=`、`[#`、`[/#` 残留都会被 `verify()` 判失败。

## 变更清单

### 修改基线骨架（通用代码 / POM / yml / 测试）

1. 修改根目录对应文件。
2. 找到映射模板 `generator/src/main/resources/templates/project/<同路径>`：
   - 源码包路径在模板中用 `__PKG__`，包名/导入用 `[=basePackage]`；
   - POM 中用 `[=groupId]`、`[=version]`、`[=projectName]` 等替换具体值。
3. 检查是否需要同步 `templates/project/application/{admin-web,mobile-api}/src/main/resources/application.yml.ftl` 的条件块（仅当改动依赖 `envConfig`、`redis`、`saToken`、`hasPersistence`、`jpa`、`openapi`、`structuredLogging` 等开关时）。
4. 跑生成器测试与根构建；再用 `--defaults` 生成临时工程并 `mvn -B clean verify`（可选再验证一个带全部模块的组合）。

注意根 POM 与模板 POM 结构性不同（根 POM 是具体坐标、无循环；模板含 `${project.groupId}`、`[#list managedDependencies]` 等），不要直接覆盖拷贝。

### 新增可选模块

1. 在 `templates/modules/<layer>/<artifact>/` 放 `pom.xml.ftl` 与源码/测试：
   - POM 的 `<parent>` 指向 `<layer>` 聚合 POM（如 `platform` 或 `integration`），`<artifactId>` 为模块 artifact；
   - 第三方依赖直接写在模块 POM（Spring Boot starter 版本由父 BOM 管理；非 Boot 管理的版本在此显式固定）；
   - 源码包以 `[=basePackage].<layer>.<artifact>...` 开头（与现有模块一致即可）。
2. 在 `options.json` 对应分组的 `options` 增加项：`value`、`label`、`desc`、`module`（如 `integration/cache-redis`）；可填写 `deps` 作为元数据（注意：当前 `plan()` **不会**消费 `option.deps`，模块依赖以模块 POM 为准）。
3. 若模块需要配置，更新 `templates/project/application/{admin-web,mobile-api}/src/main/resources/application.yml.ftl` 的条件块，并在 `GeneratorEngine.context()` 中补充布尔变量（若引入新分组/值）。
4. 如模块应出现在默认或互斥逻辑中，修改 `options.json` 默认值/分组定义；新分组需要同时更新 `GeneratorEngine.normalize` 的顶层白名单逻辑（`environments`、`project`、`auth` 之外的键必须在 groups 中）。
5. 测试：在 `GeneratorEngineTest` 增加选择新选项的生成用例，断言模块目录、POM 依赖、聚合 POM `<module>`、`application/pom.xml` 引用与回执；运行 `mvn -B -f generator/pom.xml clean test`。
6. 实际生成并构建：用新 jar 生成选择该模块的工程，`cd <out> && mvn -B clean verify`；有运行类时启动对应应用做冒烟。

### 新增基础配置（foundation）

1. 在 `templates/foundations/<value>/` 下按目标相对路径放文件（例如 `application/admin-web/src/main/java/__PKG__/application/admin/config/XxxConfig.java.ftl`）。
2. 在 `options.json` 的 `foundation` 分组 `options` 增加项：`value`、`label`、`desc`；需要引入依赖时使用 `appDeps`（会被追加到共享 `application/pom.xml` 并带版本/scope）。
3. 在 `GeneratorEngine.context()` 增加该选项的布尔标志（参照 `openapi`），并让 `GeneratorEngine.verify()` 对必要产物做存在性校验。
4. 若需要 yml 配置，修改 `application.yml.ftl` 使用新标志。
5. 更新生成 README 模板（`templates/project/README.md.ftl`）的说明（如适用），并在 `GeneratorEngineTest` 中添加生成用例。

注意：`structured-logging` 没有模板文件，仅通过 yml 中 `logging.structured.format.console: ecs` 生效，因此 `collectEntries` 允许该基础配置目录为空。`openapi` 的依赖与 yml 配置落在共享 `application/pom.xml` 和两个应用，但 `OpenApiConfig` 只生成在 `admin-web`；修改时保持或明确调整这一行为。

### 修改默认值 / 规则 / 校验

- 默认坐标、端口、数据源、选项默认值、规则都在 `options.json`；改 `springBootVersion` 时要同步模板与生成 README 中的版本叙述（模板已使用变量）。
- 新增校验写在 `normalize` / `normalizeEnvironments` / `resolveProject`，错误信息用中文清晰说明字段与原因；同时在 `GeneratorEngineTest` 增加非法输入用例。
- 注意 `resolveProject` 中 `ProjectDefaults` 仍有代码兜底默认值，`normalizeEnvironments` 有默认端口 8080/8081 与默认数据源兜底；改动 `options.json` 默认值时应确认这些兜底是否仍一致。

### 升级 Spring Boot 版本

1. 按 `docs/branching.md` 在 `main` 上通过短期分支操作；先确认旧版本线分支 `boot/<旧版本>` 已包含要保留的修复。
2. 更新 `options.json` 的 `springBootVersion`、模块模板中显式固定且与 Boot 版本耦合的第三方依赖（如 Sa-Token、MyBatis-Plus/Flex、springdoc），以及根仓库 `pom.xml` 的 parent 版本。
3. 生成至少一个全组合工程并 `mvn -B clean verify`；启动运行确认 Actuator、API 版本头、虚拟线程与异常处理行为。
4. 首次发布新版本线时从 `main` 切出 `boot/<新 major.minor>`，打标签 `v<gen>-boot<boot>`。

## 测试与验证矩阵

| 命令 | 作用 |
| --- | --- |
| `mvn -B -f generator/pom.xml clean test` | 运行 `GeneratorEngineTest`（归一化、坐标、组合生成、`--force` 清理、校验、CLI）与 `GeneratorServerTest`（页面/API/跨站拦截） |
| `./mvnw -B clean verify` | 根仓库基线骨架 + generator 全部构建与测试 |
| `java -jar generator/target/forge-generator.jar --selection <json> --out <tmp> --dry-run` | 只校验与预览，不写盘 |
| `java -jar generator/target/forge-generator.jar --selection <json> --out <tmp>` + `cd <tmp> && mvn -B clean verify` | 生成物端到端构建验证（改模板/模块/依赖后必做） |
| `java -jar generator/target/forge-generator.jar --web --port 18095 --no-open` + curl/浏览器 | 页面与接口冒烟（改 `GeneratorServer` 或 `web/index.html` 后做） |

测试/手工验证产生的临时工程应放在仓库外，结束后清理；不要把 `generator/target/`、临时选择文件或生成目录提交。当前 generator 有 15 项测试；修改测试数量后同步更新 `SKILL.md` 或 README 中的描述（如有）。

## 已知注意事项

- 领域事件端口 `DomainEvent` / `EventPublisher` 在 `platform-api`（`platform.api` 包），`integration/message-queue` 只保留 `LoggingEventPublisher` 适配器并依赖 `platform-api`；新增业务/集成依赖时保持 `business → platform`、`integration → platform-api` 方向。
- 所有源码包（含 application / integration / 可选模块）均带 `@NullMarked` `package-info.java`，新增包时同步补充模板与根目录文件。
- 生成回执会记录 `files` 清单与脱敏后的 `selection`（密码/密钥/token 字段为 `***`），生成物 `.gitignore` 已忽略 `generator.config.json`；生成先写同父目录临时目录并校验，再落盘与清理。
- 交互问答的数据源密码在真实终端通过 `System.console().readPassword()` 隐藏输入；非交互管道回退为普通读取并给出提示。
- `--force` 清理只信任 `generator=forge-generator` 的回执，只删除当前模板树可生成的普通文件，拒绝路径穿越与符号链接；旧版回执缺少 `files` 时也按模板可生成路径兜底。写盘同样拒绝输出目录内任何符号链接组件。
- `GeneratorServer` 的安全校验（Host / Origin / Content-Type）与 `--web` 参数互斥逻辑在 `GeneratorServerTest` / `GeneratorEngineTest` 中有覆盖，新增路由时保持相同校验；`/api/generate` 写盘由互斥锁串行化，避免并发请求争用同一输出目录。
- 页面默认输出目录为空时由请求体 `out` 指定，不要改变成隐式的服务器工作目录相对路径。
- 选 Redis 但本机无 Redis 时 `health` 为 DOWN 属于健康指示器行为；在生成 README 或汇报中主动说明，避免误判为缺陷。
- 提交前 `git status` 确认没有把 `.workbuddy/memory/`、临时目录或密码选择文件带入版本库；`.gitignore` 仅放行 `.workbuddy/skills/`。
