# 分支管理规范

`spring-boot-forge` 同时维护骨架代码和 FreeMarker 生成器，骨架默认的 Spring Boot 版本会随升级变化。为让不同 Spring Boot 版本线的代码彼此隔离、主干又保持简单可构建，采用 **主干开发 + Spring Boot 版本维护分支 + 短期特性分支** 的模型，不单独设置常驻的 `develop` 分支。

## 分支模型

| 分支 | 类型 | 用途 | 生命周期 |
| --- | --- | --- | --- |
| `main` | 主干 | 默认分支与日常开发集成的唯一入口；始终跟随最新 Spring Boot 支持线（当前 `4.2.1`），保持 `mvn clean verify` 可构建 | 长期 |
| `boot/<major.minor>` | 版本维护 | 每条 Spring Boot 小版本线一个，如 `boot/4.2`；承载该版本线的发布与补丁维护 | 长期，至该 Boot 版本停止维护 |
| `feat/<topic>` | 短期 | 新功能 | 合并后删除 |
| `fix/<topic>` | 短期 | 缺陷修复 | 合并后删除 |
| `refactor/<topic>` | 短期 | 重构 | 合并后删除 |
| `docs/<topic>` | 短期 | 文档 | 合并后删除 |
| `chore/<topic>` | 短期 | 构建、依赖、工具链 | 合并后删除 |

当前落地状态：

- `main`：开发主干，当前 Spring Boot `4.2.1`
- `boot/4.2`：Spring Boot `4.2.x` 维护线，初始与 `main` 对齐

> 不设常驻 `develop` 的原因：本仓库体量小、代码与模板同仓发布，主干 `main` 已能承担集成职责；再加一条常驻开发分支只会增加双向同步成本。发布冻结由标签和 `boot/*` 分支完成。

## 分支与 Spring Boot 版本的对应规则

- `boot/<major.minor>` 只带 **小版本线**，不带补丁号：Spring Boot `4.2.0 → 4.2.1` 仍属于 `boot/4.2`，只需更新模板、`options.json` 中的 `springBootVersion` 和依赖版本。
- 同一小版本线的不同发布状态通过 **标签** 区分（见下文），不通过新建分支区分。
- `main` 始终跟随 **最新** 一条 Spring Boot 支持线；旧版本线需要保留时留在对应的 `boot/*` 分支。

### 升级到新的 Spring Boot 小版本

以 `4.2 → 4.3` 为例：

1. 确认 `boot/4.2` 已包含需要保留的修复；
2. 在 `main` 上通过短期分支升级 Spring Boot 版本、更新模板默认值与 `options.json`，合并前跑通 `mvn clean verify` 并用生成器实测生成物构建；
3. 新版本线首次发布时，从 `main` 的发布提交切出 `boot/4.3`；
4. `boot/4.2` 继续保留，只接收 `fix/*` / `chore/*` 补丁，不再合入新功能。

### 同时维护多条版本线

- 修复优先合入 `main`（如果该问题在最新线仍存在）；
- 旧版本线需要同一修复时，`git cherry-pick` 到对应 `boot/*`；
- 仅影响旧版本线的问题，直接从该 `boot/*` 切 `fix/*` 分支修复，合并后按需回合并 `main`。

## 短期分支工作流

1. 从最新 `main` 切出分支：

   ```bash
   git fetch origin --prune
   git switch -c feat/widget-export origin/main
   ```

2. 按 Conventional Commits 提交，描述使用中文：

   ```text
   <type>(<scope>): <中文描述>
   ```

   常用 `type`：`feat`、`fix`、`refactor`、`docs`、`chore`、`test`、`build`、`perf`。

3. 推送分支并发起 Pull Request，目标分支为 `main`（版本线补丁则指向对应 `boot/*`）：

   ```bash
   git push -u origin feat/widget-export
   ```

4. 使用 **Squash merge** 合并，合并后删除远程短期分支；
5. 本地同步并清理：

   ```bash
   git switch main
   git pull --ff-only
   git branch -d feat/widget-export
   ```

## 版本标签规范

标签同时包含生成器版本与骨架默认 Spring Boot 版本：

```text
v<生成器版本>-boot<Spring Boot 版本>
```

示例：

- `v0.1.0-boot4.2.0`：生成器 `0.1.0`，骨架默认 Spring Boot `4.2.0`
- `v0.1.1-boot4.2.1`：同一 `boot/4.2` 线上适配 Spring Boot `4.2.1` 的补丁发布

发布时在对应 `boot/*` 分支打附注标签并推送：

```bash
git switch boot/4.2
git pull --ff-only
git tag -a v0.1.0-boot4.2.0 -m "forge skeleton and generator v0.1.0 for Spring Boot 4.2.0"
git push origin v0.1.0-boot4.2.0
```

## 命令速查

```bash
# 查看分支与版本线
git fetch origin --prune
git branch -a
git log --oneline --decorate -10

# 新功能 / 修复（从 main 切出）
git switch -c feat/<topic> origin/main
git switch -c fix/<topic> origin/main

# 版本线补丁（从对应 boot/* 切出）
git switch -c fix/<topic> origin/boot/4.2

# 查看某条版本线最新提交
git log --oneline origin/boot/4.2 -5
```

## 远程仓库建议设置

在 GitHub 仓库设置中建议启用：

- 默认分支保持 `main`
- 对 `main` 与 `boot/*` 开启分支保护：必须通过 PR 合并、只允许 Squash merge、合并后自动删除源分支、禁止强推和删除
- 后续接入 CI 时，将 `mvn -B clean verify` 设为合并前必需检查
- 发布标签只由维护者在 `boot/*` 分支上创建并推送
