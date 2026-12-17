package io.agentscope.quickstart;

import io.agentscope.core.agent.ExecutionIdentity;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.AgentResultEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.event.ToolResultStartEvent;
import io.agentscope.core.event.ToolResultTextDeltaEvent;
import io.agentscope.core.message.UserMessage;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.subagent.SubagentDeclaration;
import io.agentscope.harness.agent.tool.AgentSpawnTool;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

/**
 * 下一课：Subagent 委派（流式事件带类型标签，便于区分工具结果 vs 模型文本）。
 *
 * <pre>
 * export ANTHROPIC_API_KEY=...
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.SubagentDemo
 * </pre>
 */
public class SubagentDemo {
    private static final Path WORKSPACE = Path.of("workspace-subagent");
    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(180);

    public static void main(String[] args) {
        String runId = Long.toString(Instant.now().getEpochSecond());
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("subagent-" + runId)
                .put(AgentSpawnTool.CTX_FORCE_SYNC, true)
                .put(AgentSpawnTool.CTX_FORCE_SYNC_TIMEOUT_SECONDS, 120)
                .build();

        try (HarnessAgent agent = HarnessAgent.builder()
                .name("orchestrator")
                .agentId("orchestrator")
                .sysPrompt("Follow the workspace instructions.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .subagent(SubagentDeclaration.builder()
                        .name("summarizer")
                        .description("把长文本提炼成恰好 3 条中文要点；不要自己回答编排类问题。")
                        .inlineAgentsBody(
                                """
                                你是 summarizer 子 Agent。
                                只做一件事：把用户给的文本提炼成恰好 3 条中文短要点（用 - 列表）。
                                不要寒暄，不要超过 3 条。
                                """)
                        .steps(6)
                        .build())
                .build()) {

            System.out.println("Workspace = " + WORKSPACE.toAbsolutePath());
            System.out.println("标签说明:");
            System.out.println("  [TOOL_CALL]          主 Agent 发起工具（如 agent_spawn）");
            System.out.println("  [TOOL_RESULT...]     工具返回值（子 Agent 结果在这里）");
            System.out.println("  [TEXT ...]           模型正在说的话（看 who= 主/子）");
            System.out.println("  [AGENT_RESULT]       主 Agent 本轮最终回答");
            System.out.println();
            System.out.println("========== stream ==========");

            agent.streamEvents(
                            new UserMessage(
                                    """
                                    请总结下面这段文字的要点（必须委派 summarizer）：

                                    AgentScope Harness 把 Workspace、工具、长期记忆、Compaction、Subagent \
                                    编排成一体。主 Agent 可以保持短上下文，把费时或专职的子任务交给子 Agent；\
                                    子 Agent 不共享主对话历史，结果以工具返回值交回。
                                    """),
                            ctx)
                    .doOnNext(SubagentDemo::printEvent)
                    .blockLast(CALL_TIMEOUT);

            System.out.println();
        }
    }

    private static void printEvent(AgentEvent event) {
        AgentEventType type = event.getType();
        String who = who(event);

        switch (type) {
            case TOOL_CALL_START -> {
                ToolCallStartEvent e = (ToolCallStartEvent) event;
                System.out.println();
                System.out.println("[TOOL_CALL] who=" + who + " name=" + e.getToolCallName()
                        + " id=" + e.getToolCallId());
            }
            case TOOL_RESULT_START -> {
                ToolResultStartEvent e = (ToolResultStartEvent) event;
                System.out.println();
                System.out.println("[TOOL_RESULT_START] who=" + who + " name=" + e.getToolCallName()
                        + " id=" + e.getToolCallId());
            }
            case TOOL_RESULT_TEXT_DELTA -> {
                ToolResultTextDeltaEvent e = (ToolResultTextDeltaEvent) event;
                // 同一结果块连续增量，不重复打标签行
                System.out.print(e.getDelta());
            }
            case TOOL_RESULT_END -> {
                ToolResultEndEvent e = (ToolResultEndEvent) event;
                System.out.println();
                System.out.println("[TOOL_RESULT_END] who=" + who + " name=" + e.getToolCallName()
                        + " state=" + e.getState());
            }
            case TEXT_BLOCK_START -> {
                System.out.println();
                System.out.print("[TEXT_START who=" + who + "] ");
            }
            case TEXT_BLOCK_DELTA -> {
                System.out.print(((TextBlockDeltaEvent) event).getDelta());
            }
            case TEXT_BLOCK_END -> {
                System.out.println();
                System.out.println("[TEXT_END who=" + who + "]");
            }
            case AGENT_RESULT -> {
                AgentResultEvent e = (AgentResultEvent) event;
                String text = e.getResult() == null ? "<null>" : e.getResult().getTextContent();
                System.out.println();
                System.out.println("[AGENT_RESULT] who=" + who);
                System.out.println(text);
            }
            case MODEL_CALL_START -> System.out.println("\n[MODEL_CALL_START] who=" + who);
            case MODEL_CALL_END -> System.out.println("[MODEL_CALL_END] who=" + who);
            case AGENT_START -> System.out.println("\n[AGENT_START] who=" + who);
            case AGENT_END -> System.out.println("[AGENT_END] who=" + who);
            case TOOL_CALL_DELTA, TOOL_PROGRESS, TOOL_RESULT_DATA_DELTA, THINKING_BLOCK_DELTA,
                    DATA_BLOCK_DELTA -> {
                // 高频增量，跳过以免刷屏
            }
            default -> System.out.println("\n[" + type + "] who=" + who);
        }
        System.out.flush();
    }

    /** 优先用 execution.agentId，其次 event.source。 */
    private static String who(AgentEvent event) {
        ExecutionIdentity exec = event.getExecution();
        if (exec != null && exec.agentId() != null && !exec.agentId().isBlank()) {
            return exec.agentId();
        }
        String source = event.getSource();
        if (source != null && !source.isBlank()) {
            return source;
        }
        return "?";
    }
}
