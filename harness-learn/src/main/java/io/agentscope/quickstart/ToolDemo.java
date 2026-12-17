package io.agentscope.quickstart;

import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.core.message.UserMessage;
import java.nio.file.Path;

/**
 * 下一课：工具调用。
 *
 * <p>ReAct 循环 = 推理 → 调工具 → 再推理 → 回复。Harness 用同一套 Toolkit。
 *
 * <pre>
 * export ANTHROPIC_API_KEY=...
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.ToolDemo
 * </pre>
 */
public class ToolDemo {
    public static void main(String[] args) {
        NoteTools noteTools = new NoteTools();
        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(noteTools);

        System.out.println("========== ReAct + Toolkit ==========");
        runReAct(toolkit);

        System.out.println();
        System.out.println("========== Harness + 同一 Toolkit ==========");
        runHarness(toolkit);

        System.out.println();
        System.out.println("本地工具对象里的笔记（不经过模型）：");
        System.out.println(noteTools.listNotes());
    }

    private static void runReAct(Toolkit toolkit) {
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("tool-react")
                .build();

        try (ReActAgent agent = ReActAgent.builder()
                .name("tool-react")
                .agentId("tool-react")
                .sysPrompt(
                        """
                        You are a note-taking assistant.
                        Always use tools for time and note storage.
                        Reply in Chinese, briefly.
                        """)
                .model(VenusModels.create())
                .toolkit(toolkit)
                .journalEnabled(false)
                .build()) {

            // 流式观察：何时开始调工具、最终文本怎么出来
            System.out.println("--- stream: 查时间并记一条笔记 ---");
            agent.streamEvents(
                            """
                            先用工具查 Asia/Shanghai 当前时间，\
                            再把「Alice 今天准备 tech talk」存成笔记，\
                            最后用 list_notes 核对。
                            """,
                            ctx)
                    .doOnNext(event -> {
                        if (event.getType() == AgentEventType.TOOL_CALL_START) {
                            System.out.println(
                                    "\n[tool] " + ((ToolCallStartEvent) event).getToolCallName());
                        } else if (event.getType() == AgentEventType.TEXT_BLOCK_DELTA) {
                            System.out.print(((TextBlockDeltaEvent) event).getDelta());
                        }
                    })
                    .blockLast();
            System.out.println();

            Msg reply = agent.call("现在一共有几条笔记？第一条写了什么？", ctx).block();
            System.out.println("[ReAct reply] " + reply.getTextContent());
        }
    }

    private static void runHarness(Toolkit toolkit) {
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("tool-harness")
                .build();

        HarnessAgent.Builder builder = HarnessAgent.builder()
                .name("tool-harness")
                .agentId("tool-harness")
                .sysPrompt(
                        """
                        You are a note-taking assistant.
                        Prefer tools for time and notes.
                        Reply in Chinese, briefly.
                        """)
                .model(VenusModels.create())
                .toolkit(toolkit)
                .workspace(Path.of(".agentscope/workspace-tools"));

        try (HarnessAgent agent = builder.build()) {
            Msg reply = agent.call(
                            new UserMessage("用 list_notes 看一下现在有哪些笔记，并告诉我条数。"),
                            ctx)
                    .block();
            System.out.println("[Harness reply] " + reply.getTextContent());
        }
    }
}
