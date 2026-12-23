# Spring AI Alibaba 学习路线

和 `LEARNING.md`（AgentScope Harness）同一节奏：**一课一个 Demo，跑通并能讲清再往下。**

## 目标与约束

| 项 | 约定 |
|----|------|
| 主线 | **纯 Spring AI Alibaba**：`StateGraph` + Spring AI 模型 / SAA `ReactAgent` |
| 桥接 | **`AgentScopeAgent` 放最后**（会了 SAA 再接 AgentScope 节点） |
| Harness | 继续用 `LEARNING.md` / `harness-learn`，默认不上图 |
| 模型 | **OpenAI 兼容**（`OPENAI_*`，方舟等同）/ DashScope / Anthropic 兼容 |
| 版本 | SAA ≈ `2.1.0.1` |
| 工程 | `spring-ai-alibaba-learn` → 模块 `saa-graph`（编排）‖ `harness-learn`（已学 Harness） |

```
主线：SAA Graph / Pipeline
        ├── 确定性函数节点
        ├── 节点内调 ChatModel / ChatClient（Spring AI）
        └── SAA ReactAgent.asNode()

最后：AgentScopeAgent 桥接（可选加深）
```

文档：[概览](https://java2ai.com/docs/overview/) · [Graph](https://github.com/spring-ai-alibaba/website/blob/main/docs/frameworks/graph-core/quick-start.md) · [多智能体模式](https://java.agentscope.io/v1/zh/docs/multi-agent/overview)

---

## 总进度表（按此顺序）

| 状态 | 阶段 | 课 | 主题 | Demo | 难度 |
|------|------|----|------|------|------|
| ✅ | 0 图骨架 | **E0** | 模块脚手架 | `SaaModuleBootstrap` | ★ |
| ✅ | 0 图骨架 | **E1** | 纯函数图（无 AI） | `PureGraphDemo` | ★ |
| ✅ | 1 接 AI | **A1** | 图节点里调 **Spring AI** 模型 | `GraphLlmDemo` | ★★ |
| ✅ | 1 接 AI | **A2** | 流式输出（模型 token） | `GraphLlmStreamDemo` | ★★ |
| ✅ | 1 接 AI | **A3** | Tool / Function Calling | `GraphToolDemo` | ★★ |
| ✅ | 2 SAA Agent | **S1** | **`ReactAgent` 最小闭环** | `FirstReactAgent` | ★★ |
| ✅ | 2 SAA Agent | **S2** | 工具 + HITL 人机确认 | `ReactToolHitl` | ★★★ |
| ✅ | 3 手写图 | **W1** | 两 LLM/Agent 节点串行 | `GraphSequential` | ★★ |
| ✅ | 3 手写图 | **W2** | KeyStrategy 加深 | `GraphState` | ★★ |
| ✅ | 3 手写图 | **W3** | 条件边 + 多专家 | `GraphBranch` | ★★★ |
| ✅ | 3 手写图 | **W4** | 确定性 + LLM 混合（类 Dify） | `GraphMixed` | ★★★ |
| ✅ | 4 Pipeline | **P1** | `SequentialAgent` | `SeqPipeline` | ★★ |
| ✅ | 4 Pipeline | **P2** | `ParallelAgent` | `ParPipeline` | ★★ |
| ✅ | 4 Pipeline | **P3** | `LoopAgent` | `LoopPipeline` | ★★★ |
| ✅ | 5 生产 | **R1** | Checkpoint / `threadId` | `GraphCheckpoint` | ★★★ |
| ✅ | 5 生产 | **R2** | Graph `stream` 事件 | `GraphStream` | ★★★ |
| ✅ | 5 生产 | **R3** | 图级 HITL | `GraphHitl` | ★★★ |
| ✅ | 6 模式 | **M1** | Routing | `RoutingDemo` | ★★★ |
| ✅ | 6 模式 | **M2** | Handoffs | `HandoffsDemo` | ★★★★ |
| ✅ | 6 模式 | **M3** | Supervisor | `SupervisorDemo` | ★★★★ |
| ✅ | 6 模式 | **M4** | Subagents（SAA 侧） | `SubagentsDemo` | ★★★★ |
| ✅ | 6 模式 | **M5** | Skills（对照速通） | `SkillsDemo` | ★★ |
| ✅ | 6 模式 | **M6** | Debate / MsgHub | `DebateDemo` | ★★★★ |
| ✅ | 7 加深 | **X1** | 嵌套图 / Mermaid 导出 | `NestedGraph` | ★★★★ |
| ✅ | 7 加深 | **X2** | RAG 进图 | `GraphRag` | ★★★ |
| ✅ | 7 加深 | **X3** | MCP（Spring AI） | `GraphMcp` | ★★★ |
| ✅ | 7 加深 | **X4** | A2A + Nacos | `A2aDemo` | ★★★★★ |
| ✅ | 7 加深 | **X5** | Studio / Admin | `StudioDemo` | ★ |
| ✅ | **8 桥接（最后）** | **B0** | **`AgentScopeAgent` 桥接** | `AsBridgeDemo` | ★★ |
| ✅ | **8 桥接（最后）** | **B1** | 桥接 + Toolkit | `AsBridgeToolDemo` | ★★ |
| ✅ | **8 桥接（最后）** | **B2** | 图上混 SAA React + AgentScope 节点 | `AsMixedAgents` | ★★★ |

打勾后说「写 A1」… 再落代码。

---

## 阶段 0 — 图骨架（已完成）

### E0 / E1 ✅

- 无 AI：只认 `StateGraph`、边、state、`invoke`。
- 跑：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.PureGraphDemo`

---

## 阶段 1 — 图里接 Spring AI（下一课从这开始）

### A1. GraphLlmDemo ✅

- **学什么**：在函数节点里用 `ChatClient` 调 `ChatModel`，把模型输出写入 state。
- **拓扑**：`START → ask_llm → END`
- **材料**：`LearnChatModels`（OpenAI 兼容 / DashScope / Anthropic）、`GraphLlmDemo`
- **跑**：
  ```bash
  export AI_DASHSCOPE_API_KEY=...   # 或 ANTHROPIC_API_KEY=...（Venus）
  mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphLlmDemo
  ```
- **信号**：`[node] ask_llm ← ...`；`steps=[ask_llm]`；`answer=` 模型中文回复。
- **对照**：E1 的 `shout` 换成「调一次大模型」。

### A2. GraphLlmStreamDemo ✅

- **学什么**：节点里 `ChatClient.stream().chatResponse()`，把 `Flux` 写入 state；外层用 `graph.stream()` 收 `StreamingOutput.chunk()`。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphLlmStreamDemo`
- **信号**：先看到 `[graph] node=...`，再看到模型正文逐渐打出；`assembled.length > 0`。
- **对照 A1**：A1=`invoke`+`call()` 一次拿全文；A2=`stream`+流式 Flux。

### A3. GraphToolDemo ✅

- **学什么**：图节点里 Spring AI Tool / Function Calling；`ChatClient.tools(...)` + `@Tool`；模型决定是否调工具。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphToolDemo`
- **信号**：日志出现 `[tool] saveNote` 与 `[tool] readNote`；`answer=` 含笔记内容。
- **对照 A1**：A1 只问模型；A3 模型可调本地工具再回答。

---

## 阶段 2 — SAA ReactAgent

### S1. FirstReactAgent ✅

- **学什么**：`ReactAgent.builder().name(...).model(...).instruction(...).build()` + `call`（先不上工具、不上复杂图）。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.FirstReactAgent`
- **信号**：`answer=` 有中文回复；`call` 返回 `AssistantMessage`。
- **对照 A1**：A1 手写节点调 `ChatClient`；S1 用框架封装好的 ReAct Agent（内部仍是 Graph）。
- **注意**：SAA 的 ReactAgent **跑在 Graph Runtime 上**（内部自带 ReAct 图）。

### S2. ReactToolHitl ✅

- **学什么**：`methodTools` + `HumanInTheLoopHook.approvalOn`；未列入的工具直接跑，列入的中断等人审；`MemorySaver` + 同 `threadId` 恢复。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.ReactToolHitl`（拒绝：`-Dhitl.reject=true`）
- **信号**：第一次 `invokeAndGetOutput` 得到 `InterruptionMetadata`（尚未 `[tool] wipeAllNotes executed`）；批准恢复后笔记变空。
- **对照**：Harness `PermissionDemo`（ASK + ConfirmResult）。

---

## 阶段 3 — 手写多节点工作流（纯 SAA）

### W1. GraphSequential ✅

- **学什么**：`START → writer → polisher → END`；上一节点写 `draft`，下一节点读 state 再写 `final`。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphSequential`
- **信号**：日志先 `[node] writer → draft`，再 `polisher → final`；`steps=[writer, polisher]`。
- **对照**：≈ Dify 两 LLM 串联；后面 P1 `SequentialAgent` 是同拓扑的糖。

### W2. GraphState ✅

- **学什么**：同一 key 被多节点写入时，策略决定结果——`Replace` 覆盖，`Append` 追加列表。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphState`
- **信号**：`last=B`；`trail=[A, B]`（无 LLM）。
- **对照 E1/W1**：`steps` 用 Append 才拼出路经；`draft`/`final` 用 Replace 才是「最新值」。

### W3. GraphBranch ✅

- **学什么**：`addConditionalEdges` + `edge_async`；`classify` 写出 `route`，映射到 `java_expert` / `python_expert`。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphBranch`
- **信号**：Java 题 `steps=[classify, java_expert]`；Python 题走 `python_expert`。
- **注意**：边返回值必须与 `Map` 的 key 一致（本课 `java` / `python`）。

### W4. GraphMixed ✅

- **学什么**：`normalize`（规则）→ `retrieve`（本地 KB）→ `answer`（LLM）；确定性节点不调模型。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphMixed`
- **信号**：命中题有 `context` 再答；未命中题 LLM 应说不知道。
- **对照**：≈ Dify「代码/知识库 → LLM」自定义工作流。

---

## 阶段 4 — Pipeline 糖（P1～P3）

`SequentialAgent` / `ParallelAgent` / `LoopAgent`，**subAgents 用 SAA ReactAgent**（不是桥接）。

### P1. SeqPipeline ✅

- **学什么**：`SequentialAgent.builder().subAgents(writer, polisher)`；子 Agent 用 `outputKey` 把结果写入 state。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.SeqPipeline`
- **信号**：state 里有 `draft` 与 `final`（`AssistantMessage`）。
- **对照 W1**：同一「写→润色」拓扑；P1 不用手写 `addEdge`。
- **注意**：`instruction` 里 `{input}` / `{draft}` 从 state 取值（官方写法）。Anthropic 兼容网关对此可能 ClassCast，本课用方舟 OpenAI 兼容。

### P2. ParPipeline ✅

- **学什么**：`ParallelAgent` 扇出同一 `input` 给多个子 Agent；各自 `outputKey`；`mergeOutputKey` + `DefaultMergeStrategy` 收拢。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.ParPipeline`
- **信号**：同时有 `pros` / `cons`；`merged` 为含二者的 Map。
- **对照 P1**：P1 串行 A→B；P2 并行 A∥B（至少 2 个子 Agent）。

### P3. LoopPipeline ✅

- **学什么**：`LoopAgent` + 唯一 `subAgent` + `LoopMode.count(n)`（另有 `condition` / `array`）。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.LoopPipeline`
- **信号**：助手回复出现 2 轮；`outputKey=text` 为最后一轮。
- **对照**：P1 多 Agent 串一次；P3 同一 Agent 转多圈。

---

## 阶段 5 — 生产能力（R1～R3）

### R1. GraphCheckpoint ✅

- **学什么**：`ReactAgent.saver(new MemorySaver())` + `RunnableConfig.threadId(...)`；同 thread 多轮记忆，换 thread 新会话。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphCheckpoint`
- **信号**：同 thread 能答出「小明」；新 thread 答不知道。
- **注意**：`MemorySaver` 仅进程内；生产可换持久化 CheckpointSaver。对照 S2 HITL 也依赖 saver + threadId。

### R2. GraphStream ✅

- **学什么**：`ReactAgent.stream(...)` 消费 `Flux<NodeOutput>`：`StreamingOutput.chunk()` 为 token；其它为节点边界。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphStream`
- **信号**：先/后有 `[graph] node=`；中间正文逐渐打出；`chunks > 0`。
- **对照**：A2=手写图节点里 ChatClient 流；R2=Agent 自带图的 `stream()`；R1=`call` 等全文。

### R3. GraphHitl ✅

- **学什么**：节点实现 `InterruptableAction.interruptAfter`；`CompileConfig` + `MemorySaver`；中断后控制台输入审批 → `updateState` + `resume`。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphHitl`  
  中断后输入 `y`/`n`（或 通过/拒绝）。
- **信号**：① 停在 `review`；② 你输入审批；③ resume 后通过→「已发布」，拒绝→「未发布」。
- **对照**：S2=ReactAgent 工具级 `HumanInTheLoopHook`；R3=手写图节点级 `interruptAfter`。

---

## 当前进度

✅ …B1；**B2**（AsMixedAgents）。  
桥接三课完成：B0 接线，B1 加工具，B2 同一张图混挂 SAA `ReactAgent` 与 `AgentScopeAgent`。

---

## 阶段 6 — 多智能体模式（M1～M6）

Routing → Handoffs → Supervisor → Subagents → Skills → Debate。  
实现以 **纯 SAA** 为主；文档里若示例用 AgentScope，本阶段先按 SAA 等价写法落地。

### M1. RoutingDemo ✅

- **学什么**：`LlmRoutingAgent` + 多个 `ReactAgent`（`description` 供路由、`{agentName_input}` 接子问题）；框架选 1～N 个专家并行，再 `merged_result`。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.RoutingDemo`
- **信号**：Java 问答路由含 `java_expert`；Python 问答含 `python_expert`；都有「答案」。
- **对照**：W3=规则关键词分边；M1=LLM 路由（Pipeline 糖）。

### M2. HandoffsDemo ✅

- **学什么**：两个 `ReactAgent.asNode()`；交接工具 `returnDirect=true` + `ToolContextHelper.getStateForUpdate` 写 `active_agent`；条件边按 `active_agent` 跳转。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.HandoffsDemo`
- **信号**：登录问题出现 `[handoff] sales → support`；报价问题留在 `sales_agent`。
- **对照**：M1=入口一次分流；M2=对话中途 Agent 主动交棒。

### M3. SupervisorDemo ✅

- **学什么**：专家 `ReactAgent` 用 `AgentTool.getFunctionToolCallback` 包成工具；主管只看到 `schedule_event` / `manage_email`，自己调专家再汇总。专家可 `inputType(String.class)`，工具入参是 `input`。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.SupervisorDemo`
- **信号**：只排期时出现 `[schedule_event]`；排期+发信时再出现 `[manage_email]`；最终回复来自主管。
- **对照**：M1=入口分流；M2=交棒换人；M3=主管始终握对话，专家当工具。

### M4. SubagentsDemo ✅

- **学什么**：`SubAgentInterceptor` 给主 Agent 注入 `task` 工具；`addSubAgent` 注册子 `ReactAgent`；调用时带 `description` + `subagent_type`。子 Agent 在隔离上下文干活，只把短结论交回。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.SubagentsDemo`
- **信号**：Java 题出现 `[java-notes]`；对比题再出现 `[python-notes]`；最终回复来自 lead。
- **对照**：M3=每个专家一个工具名；M4=一个 `task`，用 `subagent_type` 选人。

### M5. SkillsDemo ✅

- **学什么**：`ClasspathSkillRegistry` 从 `resources/skills/*/SKILL.md` 加载；`SkillsAgentHook` 注入简介 + `read_skill`。提示里只有 description，需要表结构时再读全文。技能名用小写+连字符。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.SkillsDemo`
- **信号**：销售题 `[read_skill] sales-analytics`；库存题 `[read_skill] inventory-management`；回复是 SQL。
- **对照**：M4=派给另一个 Agent；M5=同一个 Agent 按需加载说明书。

### M6. DebateDemo ✅

- **学什么**：正方 / 反方 `ReactAgent` 轮流发言，共享 `transcript`（SAA 无 MsgHub，用记录代替）；裁判最后裁决。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.DebateDemo`
- **信号**：两轮都有正方、反方发言；最后有「裁判:」。
- **对照**：M3=主管派工；M6=多方对同一议题互相回应。AgentScope 官方用 MsgHub 广播，本课纯 SAA 等价。

---

## 阶段 7 — 加深（X1～X5）

嵌套图、RAG、MCP、A2A、Studio——按需。

### X1. NestedGraph ✅

- **学什么**：子图先单独 `compile`，再 `parent.addNode("writing", compiledSubGraph)`；父/子共用 `topic`/`draft`/`final`；`getGraph(MERMAID, title, printSubGraph=true)` 导出结构。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.NestedGraph`
- **信号**：父图 Mermaid 里出现 `subgraph writing`；顺序 `[父图] prepare` → `[子图] draft/polish` → `[父图] wrap`；`result` 带「成稿」。
- **对照**：W1=扁平串行节点；X1=一段拓扑收成可复用子图，再挂进父图当一个节点。

### X2. GraphRag ✅

- **学什么**：知识写入 `SimpleVectorStore`；图上 `retrieve` 用 `SearchRequest` 做相似度检索并写 `hits`/`context`；条件边命中走 `generate`，未命中走 `miss`。检索节点不调聊天模型。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphRag`
- **信号**：StateGraph 问句 `retrieve → stategraph` 后 `generate`；食堂问句 `未命中` 后 `miss`，答案是「知识库没有相关资料」。
- **对照**：W4=内存关键词表；X2=向量库检索进图。配置 `OPENAI_EMBEDDING_MODEL` 后走真向量；方舟 `doubao-embedding-vision-*` 走 `/embeddings/multimodal`。未配置时用本地哈希向量，图结构不变。

### X3. GraphMcp ✅

- **学什么**：`StdioClientTransport` 拉起 MCP 子进程，用 stdin/stdout 传 JSON-RPC；客户端 `initialize` / `listTools` 后，用 `SyncMcpToolCallbackProvider` 把远端工具变成 `ToolCallback`；图节点 `mcp` 把这些回调交给 `ChatClient.tools(...)`。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphMcp`
- **信号**：先看到 `[mcp] 发现工具: lookup_course`；问句进入 `[node] mcp` 后再出现 `[mcp] lookup_course`；`answer` 依据课程表。
- **对照**：A3=同进程 `@Tool`；X3=工具在 MCP 子进程里，图节点只看见 `ToolCallback`。接到 HTTP MCP 服务时，把传输换成 Streamable HTTP 即可。

### X4. A2aDemo ✅

- **学什么**：`spring-ai-alibaba-starter-a2a-nacos` 把唯一的 `ReactAgent` Bean 导出成 A2A 服务：`GET /.well-known/agent.json` 出示 AgentCard，`POST /a2a` 收 JSON-RPC。`registry.enabled` 把卡片登记到 Nacos；`discovery.enabled` 让 `AgentCardProvider` 按名字取回卡片。客户端 `A2aRemoteAgent.builder().agentCardProvider(...)` 发现后 `invoke`；`asNode()` 把远程 Agent 挂进本地图，节点 id 必须等于 Agent 名。
- **跑**：先保证 Nacos 3.x 在 `127.0.0.1:8848`（Demo 会在 8848 未开时尝试 `/tmp/saa-nacos/nacos` 或 Docker `nacos/nacos-server:v3.3.0`）。再执行 `mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.A2aDemo`
- **信号**：Nacos 注册 `course_tutor` 成功；well-known 卡片 `url` 为 `http://127.0.0.1:18080/a2a`；`[nacos] 发现 course_tutor`；`[remote]` 与 `[graph]` 都有中文回答。
- **对照**：M3=同进程把专家包成工具；X4=对方是另一个进程里的 Agent，先拿卡片再 JSON-RPC。`server.card.name` 必须与 `ReactAgent.name` 一致。本课卡片关掉 `streaming`，这样 `invoke` 直接得到正文。本地 ReactAgent 用 `outputKey("answer")`，A2A Server 会把该键的值写进 artifact。

### X5. StudioDemo ✅

- **学什么**：`spring-ai-alibaba-studio` 把容器里的 `Agent` Bean 扫进 Chat UI。打开 `/chatui/index.html` 选 `studio_tutor` 即可对话；页面背后走 `/list-apps` 和 `/run_sse`。Admin 是另一套平台，管 Prompt、数据集、评估和 Trace，启动要 MySQL、Elasticsearch、Nacos、Redis、RocketMQ。本课只跑嵌入式 Studio。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.StudioDemo`  
  然后打开 `http://127.0.0.1:18081/chatui/index.html`。学完 Ctrl+C。
- **信号**：`GET /chatui/index.html → 200`；`/list-apps` 含 `studio_tutor`；页面能收到中文回答。
- **对照**：S1=`ReactAgent.call` 打在控制台；X5=同一个 Agent 挂到浏览器 Chat UI。本模块 classpath 上还有 A2A starter，Studio 配置里关掉 Nacos 注册发现，并排除 DashScope 自动配置，模型继续走 `OPENAI_*`。

---

## 阶段 8 — AgentScope 桥接（最后）

会了 SAA 图与 ReactAgent 之后再学：

| 课 | 内容 |
|----|------|
| **B0** | `AgentScopeAgent.fromBuilder` / `asNode`；桥的是 `ReActAgent` 不是 Harness |
| **B1** | 桥接节点 + AgentScope Toolkit |
| **B2** | 同一张图里：SAA ReactAgent + AgentScopeAgent 混挂 |

依赖：`spring-ai-alibaba-starter-agentscope`（传递 agentscope-core **1.0.9**，与 `harness-learn` 2.1 beta 隔离）。

### B0. AsBridgeDemo ✅

- **学什么**：`AgentScopeAgent.fromBuilder(ReActAgent.builder()...)` 把 AgentScope `ReActAgent` 包成 SAA `BaseAgent`。`call` 返回 `AssistantMessage`；`asNode()` 后就是普通图节点，节点 id 等于 Agent 名。模型用 AgentScope 自己的 `OpenAIChatModel`，读同一套 `OPENAI_*`。本模块 classpath 是 agentscope-core **1.0.9**。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.AsBridgeDemo`
- **信号**：`ReActAgent jar` 指向 `agentscope-core-1.0.9.jar`；`[call]` 与 `[graph]` 都有中文回答。
- **对照**：S1=`ReactAgent.call` 用 Spring AI `ChatModel`；B0=同一套 `call` / `asNode`，里面跑的是 AgentScope `ReActAgent`。`instruction` 可用 `{input}` 从 state 取值。

### B1. AsBridgeToolDemo ✅

- **学什么**：工具挂在 AgentScope `Toolkit` 上，再交给 `ReActAgent.builder().toolkit(...)`。桥接节点进图后，图只负责编排；真正调工具的是内部 `ReActAgent`。本模块同时有 Spring AI 2.1 的 victools 5 和 agentscope-core 1.0.9 的 victools 4.38，`@Tool` 自动生成 Schema 会碰到 `SchemaGenerator.generateSchema` 签名冲突，所以本课用 `AgentTool` 手写参数 Schema，再 `registerAgentTool`。
- **跑**：`mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.AsBridgeToolDemo`
- **信号**：`[toolkit] [lookup_course]`；`[call]` 前出现 `[tool] lookup_course name=B0`；`[graph]` 前出现 `[tool] lookup_course name=B1`；两段回答都依据工具结果。
- **对照**：A3=图节点里 `ChatClient.tools`；B1=工具在 AgentScope Toolkit 里，SAA 图只看见桥接节点。

### B2. AsMixedAgents ✅

- **学什么**：同一张 `StateGraph` 里同时 `addNode` SAA `ReactAgent.asNode()` 和 `AgentScopeAgent.asNode()`。图只认节点和边。SAA 节点用 Spring AI `ChatModel`，AgentScope 节点用 AgentScope `OpenAIChatModel`，两边读同一套 `OPENAI_*`。前一节点 `outputKey("draft")`，后一节点 `instruction` 里用 `{draft}` 读草稿。
- **跑**：`mvn -q -pl saa-graph compile exec:java -Dexec.mainClass=io.agentscope.saa.learn.AsMixedAgents`
- **信号**：`[saa] draft` 是讲解；`[scope] review` 是对这段草稿的审稿意见。
- **对照**：W1/P1=同一框架里的两个节点串行；B2=同一拓扑，两端换成两套 Agent 实现。官方 handoffs 示例也是这个挂法：销售用 SAA `ReactAgent`，客服用 `AgentScopeAgent`。

---

## 推荐顺序

```
E0 → E1
  → A1 → A2 → A3
  → S1 → S2
  → W1 → W2 → W3 → W4
  → P1 → P2 → P3
  → R1 → R2 → R3
  → M1 → … → M6
  → X… 按需
  → B0 → B1 → B2   ← 桥接最后
```

原则：

1. 先图骨架，再 **Spring AI 进节点**，再 ReactAgent / 多节点。  
2. 先手写边，再 Pipeline。  
3. 动态模式（Handoffs/Supervisor）放在固定拓扑之后。  
4. **AgentScope 桥接整段垫底**，不挡主线。

---

## 易混概念

| 概念 | 一句话 |
|------|--------|
| Spring AI `ChatModel` | 调模型的原子能力；可直接写在图节点里 |
| SAA `ReactAgent` | SAA 自己的 Agent；主线智能体节点 |
| `AgentScopeAgent` | **最后学的桥**：把 AgentScope ReAct 挂进 SAA 图 |
| `StateGraph` | 编排层（边、状态、编译） |
| HarnessAgent | 长跑 AgentScope；不在本主线 |

---
