# spring-boot-forge

🔨 参照 [nuxt-shuttle](https://github.com/) 的**自举式模板**思路，用 Spring Boot 4 实现的模块化骨架：
启动向导 → 浏览器点选模块 → 初始化引擎改写配置、落盘模块、移除向导自身 → 交付一份干净的普通 Spring Boot 工程。

```
克隆 → mvn install → 启动向导 → 网页点选 → 初始化 → 得到自己的工程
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

```
spring-boot-forge/
├── pom.xml                       # 父 POM，含 TEMPLATE:MODULES / TEMPLATE:DEPENDENCIES 区间
├── forge-common/                 # 保留：ApiResponse / ErrorCode / ApiException
├── forge-app/                    # 保留：Web、校验、异常处理、测试，含 TEMPLATE:APP_DEPENDENCIES
├── forge-init/                   # 保留：初始化引擎、options.json 候选清单、CLI
├── forge-wizard/                 # 引导区：浏览器选择页 + 受限本地 API（初始化后删除）
├── forge-templates/              # 保留：模块与文件模板（引擎按选择复制）
│   ├── modules/forge-redis/
│   ├── modules/forge-security/
│   ├── modules/forge-sa-token/
│   ├── modules/forge-persistence-jdbc/
│   ├── modules/forge-persistence-jpa/
│   ├── modules/forge-persistence-mybatis-plus/
│   └── files/                    # 环境分层、CORS、OpenAPI 等基础配置文件
└── README.md
```

## 快速开始

```bash
./mvnw clean install -DskipTests            # 先把向导依赖装到本地仓库
./mvnw -pl forge-wizard spring-boot:run     # 启动向导
# 打开 http://localhost:9090 → 点选模块 → 预览变更 → 初始化项目
```

初始化完成后：

```bash
./mvnw clean verify
./mvnw -pl forge-app spring-boot:run
curl http://localhost:8080/api/system/thread   # 确认虚拟线程生效
```

## 可选模块

| 分组 | 选项 | 产物模块 | 说明 |
| --- | --- | --- | --- |
| 缓存 | none / **Redis** | `forge-redis` | `spring-boot-starter-data-redis`，含 `StringRedisTemplate` 示例 |
| 安全框架 | none / **Spring Security** | `forge-security` | Boot 4 的 `spring-boot-starter-security`，最小 `SecurityFilterChain` |
| 认证方案 | none / **Sa-Token** | `forge-sa-token` | `sa-token-spring-boot4-starter` 1.46.0（1.45+ 才支持 Boot 4） |
| 持久化 | none / **JDBC** / **JPA** / **MyBatis-Plus** | `forge-persistence-*` | H2 内存库开箱可跑；MP 用 `mybatis-plus-spring-boot4-starter` 3.5.19 |
| 基础配置 | 环境分层 / CORS / OpenAPI / 结构化日志 | 直接落到 `forge-app` | 多选；OpenAPI 用 springdoc 3.1.1（2.x 不兼容 Boot 4） |

向导会提示冲突规则（例如同时勾选 Spring Security 与 Sa-Token），但不会替你做决定。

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
  "security": "none",
  "auth": "sa-token",
  "persistence": "jpa",
  "foundation": ["env-config", "cors", "openapi", "structured-logging"]
}
```

向导的「导出选择文件」会生成同样格式的 `selection.json`，可用「导入选择文件」读回；导入时按候选清单校验，
非法值直接 400 拒绝。

## 初始化做了什么

| 阶段 | 名称 | 输出 |
| --- | --- | --- |
| 1 | `plan` | 校验选择 → 归一化排序 → 规则提示 → 变更计划（不写盘） |
| 2 | `snapshot` | `.init-backup/<timestamp>/` 完整副本（排除 `.git` / `target`） |
| 3 | `apply` | 改写 marker 区间、按选择落盘模块与文件、删除 `forge-wizard/`、写回执与锁 |
| 4 | `verify` | 6 项断言：模块区间、依赖区间、模块目录、模板文件、向导移除、回执存在 |

模板文件用成对 marker 圈出可写区间，**区间外的手写区逐字节不动**：

- `pom.xml`：`TEMPLATE:MODULES`、`TEMPLATE:DEPENDENCIES`
- `forge-app/pom.xml`：`TEMPLATE:APP_DEPENDENCIES`
- `forge-app/src/main/resources/application.yml`：`TEMPLATE:MODULE_CONFIG`

## 五道安全闸

1. 向导端口默认只监听本地（127.0.0.1）
2. 本地来源校验：拿得到地址且非回环 → 403
3. 进程级随机令牌：服务启动时生成，只注入到渲染页，API 需带 `X-Forge-Token`
4. 单次初始化锁：`template.init.lock` 存在即拒绝再次执行
5. 无任意路径：所有目标路径来自 `options.json` 白名单，不接受用户传路径

## 骨架自带约定

- record DTO + JSpecify 空安全 + 统一 `ApiResponse`
- Spring Framework 7 API 版本控制：`API-Version` Header（默认 v1，v2 返回完整 `Widget`）
- 虚拟线程：`spring.threads.virtual.enabled=true`
- 测试：`MockMvcTester`、`RestTestClient`、`@MockitoBean`（`@MockBean` 在 Boot 4 已移除）

## 验证过的组合

- Redis + Sa-Token + JPA + 全部基础配置 → `mvn clean verify` 通过（6 测试）
- Spring Security + MyBatis-Plus + 部分基础配置 → `mvn clean verify` 通过（6 测试）
- 向导 API：403（无令牌）、400（非法选择）、schema / plan / status 正常
