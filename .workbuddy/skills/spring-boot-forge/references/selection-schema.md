# 选择模型、CLI 与产物参考

本文件补充 `SKILL.md` 中的生成流程，供填写选择文件、排查校验错误或调用页面接口时按需读取。默认值以 `generator/src/main/resources/options.json` 为准。

## 选择 JSON 全字段

顶层只允许以下字段；出现其他键会报 `未知分组：<key>`：

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `project` | 对象 | 否 | 项目坐标，缺省用 `projectDefaults`；只能是对象，未知字段报错 |
| `cache` | 字符串 | 否 | `none`（默认）或 `redis` |
| `security` | 字符串 | 否 | `none`（默认）、`spring-security` 或 `sa-token`；二选一互斥 |
| `persistence` | 字符串 | 否 | `none`（默认）、`jdbc`、`jpa`、`mybatis-plus` 或 `mybatis-flex` |
| `foundation` | 字符串数组 | 否 | 多选，默认 `["env-config","cors"]`；可选项 `env-config`、`cors`、`openapi`、`structured-logging` |
| `auth` | 字符串 | 否 | 旧字段，仅在 `security` 缺省或为 `none` 时映射到 `security` |
| `environments` | 对象 | 否 | 只允许 `dev`、`prod` 两个键，结构见下 |

单选组传数组会报 `... 是单选组，不接受数组`；多选组传字符串会报 `... 是多选组，必须是字符串数组`；值不在白名单报 `... 的值非法：<value>`。多选值会按 `options.json` 中的选项顺序重排并去重。

### `project` 字段

| 字段 | 默认 | 校验规则 |
| --- | --- | --- |
| `name` | `forge` | `^[A-Za-z][A-Za-z0-9._-]*$`；根 artifactId 为 `<name>-parent` |
| `groupId` | `io.github.letengzz` | `^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)*$` |
| `package` | 由 `groupId` + 项目名派生 | `^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)*$` |
| `version` | `0.0.1-SNAPSHOT` | `^[A-Za-z0-9][A-Za-z0-9._-]*$` |
| `javaVersion` | `25` | 纯数字 |
| `springBootVersion` | `4.2.1` | 同 `version` 规则 |

包名派生：项目名去掉非字母数字字符并转小写；为空用 `app`；以数字开头加前缀 `app`（`demo-app` → `demoapp`，基础包 `com.example.demoapp`）。

### `environments` 字段

```json
{
  "environments": {
    "dev": {
      "ports": { "admin-web": 8080, "mobile-api": 8081 },
      "datasource": {
        "url": "jdbc:h2:mem:dev;DB_CLOSE_DELAY=-1",
        "username": "sa",
        "password": "",
        "driver": "org.h2.Driver"
      }
    },
    "prod": {
      "ports": { "admin-web": 8080, "mobile-api": 8081 },
      "datasource": {
        "url": "jdbc:mysql://db:3306/app",
        "username": "app",
        "password": "secret",
        "driver": "com.mysql.cj.jdbc.Driver"
      }
    }
  }
}
```

- `environments`、`environments.dev|prod`、`ports`、`datasource` 传非对象分别报 `... 必须是对象`。
- 未知字段报 `... 存在未知字段：<key>`：`project` 只允许上表 6 个字段；`dev`/`prod` 只允许 `ports`、`datasource`；`ports` 只允许 `admin-web`、`mobile-api`；`datasource` 只允许 `url`、`username`、`password`、`driver`。
- 端口必须是 1–65535 的 JSON 整数（字符串或小数报 `... 端口非法`）；缺省取 `environmentDefaults`（dev/prod 均为 8080/8081）。
- 同一环境内 `admin-web` 与 `mobile-api` 端口相同报 `dev 环境端口冲突：...`；dev 与 prod 相同是允许的。
- 未选择持久化（`persistence=none`）却填写非空 `datasource` 报 `environments.<env>.datasource：未选择持久化时不能填写数据源`。
- 选择持久化后，未填写的 `datasource` 字段用 `databaseDefaults`（H2 内存库、`sa`、空密码、`org.h2.Driver`）补齐；所有字符串字段必须为字符串。
- 生效位置：
  - `application.yml`（两个应用）：始终写 `server.port`（dev 端口）；选持久化时写 dev 的 `datasource`（无论是否选 `env-config`）。
  - 勾选 `env-config`：额外生成 `application-dev.yml` 与 `application-prod.yml`，包含各自端口、`spring.application.name`（dev 为 `<app>-dev`，prod 为 `<app>`）与数据源；`application.yml` 的数据源仍保留作未激活 profile 时的默认值。
- 提示规则：`security=sa-token` 且 `cache=none` 时输出 info 提示（建议多实例部署接入 Redis 与 `sa-token-redis`）；规则只提示不阻断生成。
- 安全认证默认值：`spring-security` 与 `sa-token` 均默认拒绝未认证请求（公开 `/actuator/health/**`、`/actuator/info` 与 OpenAPI 文档）；生成的测试通过 `forge.security.enabled=false` 关闭校验，生产需自行配置用户源/登录端点。

## CLI 参数与模式

| 参数 | 说明 |
| --- | --- |
| 无参数 / `--web` / `--serve` | 启动页面，默认 `127.0.0.1:8090` |
| `--port <n>` | 页面端口，只能与 `--web`/`--serve` 一起用，否则报错 |
| `--no-open` | 页面启动时不自动打开浏览器；只能与 `--web`/`--serve` 一起用 |
| `--selection <file>` | 选择文件（JSON）；与 `--defaults`、`--interactive` 互斥 |
| `--defaults` | 使用 `Map.of()` 走默认值，不交互 |
| `--interactive` | 强制进入交互问答（可配合 `--out` 等参数；与 `--web` 互斥） |
| `--out <dir>` | 输出目录；CLI 缺省为 `./<项目名>`，页面中由请求体 `out` 指定（不要留空） |
| `--project` / `--name` | 覆盖项目名 |
| `--group`、`--package`、`--version`、`--java`、`--boot` | 覆盖对应坐标；`--package` 对应选择文件里的 `project.package` |
| `--force` | 允许非空输出目录覆盖，并清理上次生成回执中记录、本次不再输出的文件 |
| `--dry-run` | 只打印计划、步骤与待写文件，不写盘、不创建目录 |
| `--list` / `--help` / `-h` | 列举候选清单 / 显示帮助 |

行为细节：

- 未给 `--selection`、`--defaults`、`--interactive` 且未启动 Web 时进入交互问答；交互会依次询问项目坐标、各分组、是否自定义端口与数据源。
- Web 模式与任何生成参数（`--selection`、`--defaults`、`--out`、`--force`、`--dry-run`、`--list`、坐标覆盖、`--interactive`）同时出现会报错。
- 失败时向 stderr 输出 `错误：<message>` 并以退出码 1 结束；`--dry-run` 仍会做全部校验。
- 选择文件路径不存在或 JSON 非法同样以 1 退出。

## 生成与回执

- 输出目录不存在时创建；已存在且非空时没有 `--force` 报错；生成先写入同父目录临时目录并校验，成功后再落盘。`--force` 在保留本次新文件的前提下，只清理旧回执中记录、当前模板树可生成且本次不再输出的普通文件，并剪掉变空的目录；伪造回执、未知路径、路径穿越与符号链接均被忽略。目录没有有效回执时不会删除任何用户已有文件。
- 回执 `generator.config.json` 字段：`generator`（`forge-generator`）、`optionsVersion`、`generatedAt`（ISO 瞬时时间）、`project`（name/groupId/package/version/javaVersion/springBootVersion）、`selection`（归一化后的选择，其中 `password`/`secret`/`token` 键脱敏为 `***`）、`modules`、`foundation`、`ruleHits`、`files`（本次输出相对路径清单）。
- 渲染后 `verify()` 检查：
  - 根 POM 含四个层模块；
  - 每个选中模块的目录与 `pom.xml` 存在、artifact 与父层正确，层聚合 POM 声明了 `<module>`；
  - `application/pom.xml` 引用了所有模块 artifact 与外部 `appDeps`；
  - 选 `env-config` 时两个应用各有 dev/prod yml；选 `cors` 时两个应用各有 `CorsConfig.java`；选 `openapi` 时存在 `OpenApiConfig.java`；
  - 回执存在且 `files` 与本次输出一致；
  - 所有渲染产物不含未渲染的 `[=`、`[#`、`[/#`。
- 生成物结构：

  ```text
  <out>/
  ├── pom.xml                     # <name>-parent，聚合四层 + dependencyManagement
  ├── platform/                   # platform-api / platform-common / platform-core（+可选 security/auth）
  ├── business/                   # user-center / product-center
  ├── integration/                # third-party-api / message-queue（+可选 cache-redis / persistence-*）
  ├── application/                # admin-web、mobile-api 及各自启动类、配置、测试
  ├── .mvn/wrapper/、mvnw、mvnw.cmd
  ├── README.md、.gitignore
  └── generator.config.json
  ```

## Web 页面与接口

- 启动：`java -jar generator/target/forge-generator.jar [--web] [--port 8090] [--no-open]`。
- 页面为单文件 `web/index.html`，内置到 shaded jar；接口：
  - `GET /api/options`：候选清单与默认值；
  - `POST /api/plan`：请求体为选择 JSON，返回与 `--dry-run` 等价的计划/校验结果；
  - `POST /api/generate`：请求体 `{"selection": {...}, "out": "/abs/path", "force": false}`，写盘并返回结果。
- 安全约束：服务仅绑定 `127.0.0.1`；`Host` 必须为回环且端口匹配；带 `Origin` 时必须同源；POST 必须为 `application/json`（允许 charset 等参数，拒绝 `application/jsonp` 等前缀伪装），否则 415；跨站 Origin 返回 403；响应带 `X-Content-Type-Options: nosniff`、`X-Frame-Options: DENY`、`Referrer-Policy: no-referrer`，页面额外带 CSP；服务端未知异常不向客户端回显内部消息。
- 其他状态：未知路径 404、方法不符 405、非法 JSON/校验失败 400。

## 常见错误与处理

| 报错 | 原因与处理 |
| --- | --- |
| `未知分组：<key>` | 顶层字段拼错，或使用未启用分组；检查字段名 |
| `... 的值非法：<value>` | 不在白名单或类型不对；查看 `options.json` 或 `--list` |
| `... 存在未知字段：<key>` | 结构体内字段拼错（如 `portz`、`naem`）；对照本文修正 |
| `dev 环境端口冲突：...` | 同一环境两应用同端口；改成不同端口 |
| `未选择持久化时不能填写数据源` | 选持久化，或删除 `datasource` |
| `基础包名非法` / `项目名非法` / `groupId 非法` | 不满足上表正则；修正坐标 |
| `输出目录非空，使用 --force 覆盖`（末尾文案以实际为准） | 目标目录非空；换空目录或取得用户同意后加 `--force` |
| `--selection、--defaults、--interactive 不能同时使用` | CLI 输入模式互斥，保留一个 |
| `Web 模式不能与 --selection / --defaults / --out 等命令行生成参数同时使用` | 页面模式与 CLI 生成分开调用 |
| `--port 只能与 --web / --serve 一起使用` | 去掉 `--port` 或加 `--web` |
