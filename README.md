# spring-boot-forge

🔨 参照 [nuxt-shuttle](https://github.com/) 的**自举式模板**思路，用 Spring Boot 4 实现的分层模块化骨架：
启动向导 → 浏览器点选模块 → 初始化引擎改写配置、落盘模块、移除向导自身 → 交付一份干净的普通 Spring Boot 工程。

```
克隆 → mvn install → 启动向导 → 网页点选 → 初始化 → 得到自己的分层工程
```

## 为什么是自举而不是生成器

和 nuxt-shuttle 一样：**把复杂度从「产物」挪到「一次性初始化过程」**。产物里没有选择页、没有向导 API、
没有候选清单，只有一个任何人都能接手的 Maven 多模块 Spring Boot 工程。引擎本身（`forge-init`）保留，
可重复执行 `--check` 漂移检测与 `--rollback` 回滚。

## 技术栈

| 项目 | 版本 / 方案 |
| --- | --- |
| Spring Boot | 4.2.0（模块化 starter） |
| Java | 25（基线 17，虚拟线程） |
| Spring Framework | 7.0.x（API 版本控制、JdbcClient、HTTP Service Client） |
| Jakarta EE | 11（Servlet 6.1、Validation 3.1） |
| JSON | Jackson 3（`tools.jackson`） |
| 空安全 | JSpecify `@NullMarked` / `@Nullable` |
| 测试 | JUnit 6、MockMvcTester、RestTestClient、`@MockitoBean` |
| 可观测性 | Actuator + OpenTelemetry |

## 目录结构

先按**职责分组**，组内再细分。每一层都是一个聚合 POM，交付形态是两个可独立运行的应用。

```
spring-boot-forge/
├── pom.xml                       # 父 POM：TEMPLATE:MODULES / TEMPLATE:DEPENDENCIES 区间
├── platform/                     # 平台基础
│   ├── platform-api/             # 统一响应、错误码、领域异常（对外契约）
│   ├── platform-common/          # 通用工具与约定
│   ├── platform-core/            # 横切 web 约定、异常处理、运行时探针
│   └── (可选，二选一) platform-security/ platform-auth/
├── business/                     # 业务中心
│   ├── user-center/              # 用户领域
│   └── product-center/           # 商品领域
├── integration/                  # 外部集成
│   ├── third-party-api/          # Spring 7 声明式 HTTP 客户端 (@HttpExchange)
│   ├── message-queue/            # 事件发布抽象，默认日志实现
│   └── (可选) cache-redis/ persistence-jdbc/ persistence-jpa/ persistence-mybatis-plus/ persistence-mybatis-flex/
├── application/                  # 交付形态（共享依赖与 marker）
│   ├── admin-web/                # 管理后台 Web API，完整字段 + API 版本控制
│   └── mobile-api/               # 移动端精简 API，只暴露摘要
├── forge-init/                   # 保留：初始化引擎、options.json 候选清单、CLI
├── forge-wizard/                 # 引导区：浏览器选择页 + 受限本地 API（初始化后删除）
├── forge-templates/              # 保留：模块与文件模板（引擎按选择复制）
└── README.md
```

**依赖方向**：`application → platform / business / integration`，`business → platform`，`integration` 独立。

## 快速开始

```bash
./mvnw clean install -DskipTests            # 先把向导依赖装到本地仓库
./mvnw -pl forge-wizard spring-boot:run     # 启动向导
# 打开 http://localhost:9090 → 点选模块 → 预览变更 → 初始化项目
```

初始化完成后：

```bash
./mvnw clean verify
./mvnw -pl application/admin-web spring-boot:run
curl http://localhost:8080/api/system/thread   # 确认虚拟线程生效
# 另一个交付形态
./mvnw -pl application/mobile-api spring-boot:run -Dspring-boot.run.arguments=--server.port=8081
curl http://localhost:8081/api/m/products
```

## 可选模块

| 分组 | 选项 | 落盘位置 | 归属层 | 说明 |
| --- | --- | --- | --- | --- |
| 缓存 | none / **Redis** | `integration/cache-redis` | integration | `spring-boot-starter-data-redis`，含 `StringRedisTemplate` 示例 |
| 安全认证 | none / **Spring Security** / **Sa-Token** | `platform/platform-security` 或 `platform/platform-auth` | platform | 单选互斥，只会落盘其中一个；Security 用最小 `SecurityFilterChain`，Sa-Token 用 `sa-token-spring-boot4-starter` 1.46.0 |
| 持久化 | none / **JDBC** / **JPA** / **MyBatis-Plus** / **MyBatis-Flex** | `integration/persistence-*` | integration | H2 内存库开箱可跑；MP 用 `mybatis-plus-spring-boot4-starter` 3.5.19，Flex 用 `mybatis-flex-spring-boot4-starter` 1.11.8 |
| 基础配置 | 环境分层 / CORS / OpenAPI / 结构化日志 | 两个 `application/*` | application | 多选；`env-config` 可按 dev/prod 填端口与数据库；OpenAPI 用 springdoc 3.1.1 |

Spring Security 与 Sa-Token 属于同一组互斥单选，不会同时落盘；旧选择文件里的 `auth` 字段仍可导入，会映射到 `security`。

### 按环境配置

勾选基础配置里的「环境分层配置」后，向导会显示 dev / prod 两个标签页：

- **端口**：`admin-web` 与 `mobile-api` 各自独立，默认 8080 / 8081，可分别改成 1–65535 的任意值
- **数据库**：只有选中持久化框架时才出现输入框，可填 URL / 用户名 / 密码 / 驱动类；留空则用 `options.json` 里的 H2 默认值
- 结果写入两个应用各自的 `application-dev.yml` / `application-prod.yml` 的 `TEMPLATE:ENV_CONFIG` 区间；未勾选 `env-config` 时不落盘这些文件

旧选择文件没有 `environments` 字段时，引擎自动补默认端口与默认数据库，行为保持不变。

## 初始化引擎（CLI）

引擎不依赖向导，可在初始化前后都运行：

```bash
# 预演，不写任何文件
./mvnw -q -pl forge-init exec:java -Dexec.args="--selection sel.json --dry-run"

# 真正执行
./mvnw -q -pl forge-init exec:java -Dexec.args="--selection sel.json"

# 漂移检测 / 回滚
./mvnw -q -pl forge-init exec:java -Dexec.args="--check"
./mvnw -q -pl forge-init exec:java -Dexec.args="--rollback"
```

`sel.json` 示例：

```json
{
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

向导的「导出选择文件」会生成同样格式的 `selection.json`，可用「导入选择文件」读回；导入时按候选清单校验，
非法值直接 400 拒绝。

## 初始化做了什么

| 阶段 | 名称 | 输出 |
| --- | --- | --- |
| 1 | `plan` | 校验选择 → 归一化排序 → 规则提示 → 变更计划（不写盘） |
| 2 | `snapshot` | `.init-backup/<timestamp>/` 完整副本（排除 `.git` / `target`） |
| 3 | `apply` | 改写 marker 区间、按选择落盘分层模块与文件、删除 `forge-wizard/`、写回执与锁 |
| 4 | `verify` | 含环境配置的全部断言：四层区间、两个分组区间、应用依赖区间、两个应用配置、模块目录、模板文件、环境配置区间、向导移除、回执 |

模板文件用成对 marker 圈出可写区间，**区间外的手写区逐字节不动**：

- `pom.xml`：`TEMPLATE:MODULES`、`TEMPLATE:DEPENDENCIES`
- `platform/pom.xml` / `integration/pom.xml`：`TEMPLATE:GROUP_MODULES`
- `application/pom.xml`：`TEMPLATE:APP_DEPENDENCIES`（两个交付应用继承）
- `application/admin-web/.../application.yml`、`application/mobile-api/.../application.yml`：`TEMPLATE:MODULE_CONFIG`

## 五道安全闸

1. 向导端口默认只监听本地（127.0.0.1）
2. 本地来源校验：拿得到地址且非回环 → 403
3. 进程级随机令牌：服务启动时生成，只注入到渲染页，API 需带 `X-Forge-Token`
4. 单次初始化锁：`template.init.lock` 存在即拒绝再次执行
5. 无任意路径：所有目标路径来自 `options.json` 白名单，不接受用户传路径

## 骨架自带约定

- record DTO + JSpecify 空安全 + 统一 `ApiResponse`
- Spring Framework 7 API 版本控制：`API-Version` Header（默认 v1，v2 返回完整 `Product`）
- 声明式 HTTP 客户端（`@HttpExchange`）与事件发布抽象（默认日志实现）
- 虚拟线程：`spring.threads.virtual.enabled=true`
- 测试：`MockMvcTester`、`RestTestClient`、`@MockitoBean`（`@MockBean` 在 Boot 4 已移除）
