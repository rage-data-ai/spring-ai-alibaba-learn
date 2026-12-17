# AgentScope Harness 学习路线

基于本仓库多模块工程（Harness Demo 在 **`harness-learn/`**，AgentScope Java **2.1.0-beta2** + Venus 智谱 Anthropic 网关）。  
建议：**一次只跑一个 Demo，跑通后再进下一节。**

通用前置：

```bash
export ANTHROPIC_API_KEY=...
# 可选：export ANTHROPIC_MODEL=GLM-5.3-Flash
# 在仓库根目录：
mvn -q -pl harness-learn exec:java -Dexec.mainClass=io.agentscope.quickstart.<Demo类名>
# 或：cd harness-learn && mvn -q exec:java -Dexec.mainClass=...
```

网关封装见 `harness-learn/.../VenusModels.java`。  
SAA Graph 编排课见 `saa-graph/` 与 `LEARNING-SPRING-AI-ALIBABA.md`。

---

## 总览

```
已学 ──► … / Sandbox / Middleware
待学 ──► （可选）远程 Subagent / Skill Curator 等
```

| 状态 | 主题 | Demo / 材料 |
|------|------|-------------|
| ✅ | 最小 Harness 跑通 | `FirstAgent` |
| ✅ | Harness vs ReAct | `ModeCompare` |
| ✅ | 工具调用 | `ToolDemo` + `NoteTools` |
| ✅ | Workspace 文件人设 | `WorkspaceDemo` + `workspace-learn/` |
| ✅ | 长期记忆 + Compaction | `MemoryDemo` + `workspace-memory/` |
| ✅ | Subagent 委派 | `SubagentDemo` + `workspace-subagent/` |
| ✅ | Plan Mode + 人工确认 | `PlanModeDemo` + `workspace-plan/` |
| ✅ | Task List | `TaskListDemo` + `workspace-todo/` |
| ✅ | Skills 加深 | `SkillDemo` + `workspace-skill/` |
| ✅ | 权限系统（ALLOW/ASK） | `PermissionDemo` |
| ✅ | MCP | `McpDemo` + `workspace-mcp/tools.json` + `mcp-servers/echo_mcp.py` |
| ✅ | Sandbox 文件系统 | `SandboxDemo` + `workspace-sandbox/`（需 Docker） |
| ✅ | Middleware / Hook | `MiddlewareDemo`（`LoggingMiddleware`） |

---

## 一、已学（可随时回看）

### 1. FirstAgent — 最小闭环

- **学什么**：`HarnessAgent` + `workspace` + `call` / 流式。
- **跑**：`FirstAgent`

### 2. ModeCompare — Harness vs ReAct

- **学什么**：同一模型下两种 Agent；Harness 多了 workspace / journal / 编排能力。
- **跑**：`ModeCompare`

### 3. ToolDemo — 工具

- **学什么**：Toolkit 注册业务工具；ReAct = 推理 → 调工具 → 再推理。
- **跑**：`ToolDemo`  
- **看**：控制台 `[tool] ...`

### 4. WorkspaceDemo — 文件即配置

- **学什么**：
  - `AGENTS.md`：人设（框架 `WorkspaceContextMiddleware` 加载，不是 Java 字符串里手写长文）
  - `knowledge/`：产品事实
  - `skills/*/SKILL.md`：按需加载的技能说明
- **跑**：`WorkspaceDemo`  
- **改文件再跑**：不必改 Java。

### 5. MemoryDemo — 长期记忆与压缩

- **学什么**（三条线不要混）：

| 能力 | 作用 | 落盘 |
|------|------|------|
| Journal | 同 session 对话原文 | `.agentscope-runtime/.../commits/` |
| Flush | 抽事实追加日报 | `memory/YYYY-MM-DD.md`（`## Memory Flush`） |
| Consolidation | 日报合并精选 | `MEMORY.md` |
| Compaction | 缩短**当前上下文** | 一般不写 md；可有 `flushBeforeCompact` |

- **配置直觉**：
  - `flushTrigger`：每轮是否 Flush
  - `consolidationMinGap`：多久允许再合并进 `MEMORY.md`
  - `flushBeforeCompact`：压缩前再 Flush 一次（防细节只活在即将丢掉的前缀里）
- **注意**：`## Memory Save` = 模型调了 `memory_save` 工具；`## Memory Flush` = 自动 Flush。
- **跑**：`MemoryDemo`

### 6. SubagentDemo — 委派

- **学什么**：主 Agent 用 `agent_spawn` 把活交给子 Agent；子 Agent **不共享**主对话历史；结果是 tool result。
- **声明字段**：
  - `description` → 给主模型选型
  - `inlineAgentsBody` / `AGENTS.md` → 子 Agent 人设
  - `steps` → 子 Agent 最大 ReAct 轮数（`maxIters`）
- **`CTX_FORCE_SYNC` / `CTX_FORCE_SYNC_TIMEOUT_SECONDS`**：强制同步等待子任务及超时秒数。
- **跑**：`SubagentDemo`（看带标签的事件流）

### 7. PlanModeDemo — 先规划再执行

- **学什么**：`plan_enter` → `plan_write` → `plan_exit`；`plan_exit` 要 **人工确认**；批准后模型自己改文件。
- **批准看哪里**：`metadata` 里的 `ConfirmResult`，不是 `textContent`。
- **跑**：`PlanModeDemo` → 停住后输入 `y` / `n`

### 8. TaskListDemo — 待办清单

- **学什么**：`enableTaskList()` 注册内置 `todo_write`；清单在 **`AgentState.tasksContext`**，不是 workspace 下的 `TODO.md`。
- **持久化（本仓库默认）**：跟 session journal 走，在  
  `workspace-todo/.../.agentscope-runtime/.../commits/*.json`  
  里能搜到 `todo_write` / `tasksContext`。
- **和 Plan 区别**：Plan 管「阶段 + 确认」；Todo 管「执行时勾进度」，默认不 HITL。
- **跑**：`TaskListDemo`

---

## 二、接下来建议学的（按顺序）

每次学完在本表打勾，需要时再说「写下一课 Demo」。

### 9. Skills 加深 ✅

- **学什么**：Skill = `skills/<name>/SKILL.md`；提示里只有 name+description；全文靠内置工具 `load_skill_through_path(skillId, path="SKILL.md")`。
- **和 AGENTS.md**：AGENTS 是常驻人设；Skill 是按需说明书（用到再 load）。
- **跑**：`SkillDemo` + `workspace-skill/skills/meeting-note/`  
- **信号**：`[工具] load_skill_through_path`，且回答以 `【会议纪要·技能】` 开头。

### 10. 权限系统（Permission / HITL）✅

- **学什么**：给工具挂 `ALLOW` / `ASK` / `DENY`；`wipe_all_notes` 为 ASK 时，调用会停住等人。
- **批准**：仍是 `metadata` 里的 `ConfirmResult`（和 Plan Mode 同一套）。
- **跑**：`PermissionDemo` → 看到 `[停下]` 后输入 `y` / `n`，再看笔记是否被清空。

### 11. MCP ✅

- **学什么**：MCP = 外部进程提供的工具；`tools.json` 或 `.toolsConfig(...)` 注册进 Toolkit。
- **本课材料**：`mcp-servers/echo_mcp.py`（`echo_upper`）。绝对路径 + `required=true`；非只读 MCP 默认 ASK，和 Permission 同一套 `ConfirmResult`。
- **跑**：`McpDemo` → `[停下]` 后输入 `y` → `[工具结果] AGENTSCOPE`

### 12. Sandbox 文件系统 ✅

- **学什么**：`filesystem(...)` 三种模式里的 Local vs Docker Sandbox；`write_file` / `execute` 落点不同。
- **本课材料**：`SandboxDemo` + `workspace-sandbox/AGENTS.md`。本课用 `BYPASS` 跳过权限，只盯落点。
- **坑**：Docker 客户端不支持 `RETAIN`；默认每次调用结束销毁容器。跨多问保留文件用 `LocalSnapshotSpec`（结束打快照、下次启动恢复）+ 同一 `sessionId`。Demo 分 3 问：`write_file` → `uname` → `cat`。
- **跑**：需本机 Docker；第 1 段本机能搜到 marker；第 2 段问3 应 `cat` 到 `IN-DOCKER`。

### 13. Middleware / Hook（进阶）✅

- **学什么**：实现 `MiddlewareBase`，用 `activePoints` 声明钩子；`onAgent` / `onReasoning` / `onModelCall` / `onActing` / `onSystemPrompt`。Plan、Memory、Sandbox 生命周期等很多是内置 middleware。
- **本课材料**：`MiddlewareDemo` — `LoggingMiddleware` 打日志，并在 system prompt 末尾追加口令 `MW-OK`。
- **跑**：`MiddlewareDemo` → 盯 `[mw]` 日志顺序；模型回复末尾应出现 `MW-OK`。

### 14. 可选加深

- ✅ 冷流 / 热流：`HotFluxDemo`
- ✅ Journal lease：`JournalLeaseDemo` — 同 session 同时两个 `HarnessAgent` 会抢 writer；多轮共用一个实例
- ⬜ 远程 Subagent（`url(...)` + Agent Protocol）
- ⬜ Skill Curator / 动态技能
- ⬜ Compaction 触发条件精调、记忆限流策略

---

## 三、易混概念速查

| 概念 | 一句话 |
|------|--------|
| Journal | 同 session 对话归档 |
| Flush | 对话 → 日报 md |
| Consolidation | 日报 → `MEMORY.md` |
| Compaction | 缩短当前上下文窗口 |
| Subagent | 外包给另一个 Agent |
| Plan Mode | 只读规划 + 确认后再执行 |
| Task List | 执行中的待办状态机 |
| Skill | 可按需加载的专项说明书 |
| Permission ASK | 工具执行前停住等人 |
| 冷流 / 热流 | 每次订阅重跑 vs 多听众共享一轮 `streamEvents` |
| Local FS | 工具读写/shell 在本机 workspace |
| Docker Sandbox | 工具在容器内；与本机 workspace 隔离（可投影静态文件） |
| Middleware | 插在 Agent 各层的钩子；可观察/改写提示与流程 |
| Journal lease | 同 session 同时只能有一个 writer（一个未 close 的 HarnessAgent） |

---

## 四、学习节奏建议

1. 打开上表「下一节」对应说明，先读 5 分钟概念。  
2. 跑（或让助手生成）对应 Demo，只盯 1～2 个信号（工具名 / 文件 / 确认点）。  
3. 能用自己的话讲清「它存在哪、谁触发、和上一课差在哪」再往下。  
4. 需要 Demo 时直接说：**「写第 N 课 SkillDemo」**。

**当前进度**：主线 1～13 + `HotFluxDemo` / `JournalLeaseDemo` 已完成。剩余可选：远程 Subagent、Skill Curator、Compaction 精调。
