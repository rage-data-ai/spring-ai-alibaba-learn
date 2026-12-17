package io.agentscope.quickstart;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.UserMessage;
import io.agentscope.harness.agent.HarnessAgent;
import java.nio.file.Path;

/**
 * 学习 Workspace：人设、知识、skill 都以文件形式放在 workspace 里。
 *
 * <p>编辑 {@code workspace-learn/AGENTS.md} / {@code knowledge/} / {@code skills/} 后重新运行即可看到变化；
 * 不必改 Java。下一轮 call 会重新加载文件。
 *
 * <pre>
 * export ANTHROPIC_API_KEY=...
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.WorkspaceDemo
 * </pre>
 */
public class WorkspaceDemo {
    private static final Path WORKSPACE = Path.of("workspace-learn");

    public static void main(String[] args) {
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("workspace-learn")
                .build();

        HarnessAgent.Builder builder = HarnessAgent.builder()
                .name("workspace-learn")
                .agentId("workspace-learn")
                // sysPrompt 可以很短：详细人设放在 AGENTS.md
                .sysPrompt("Follow the workspace instructions.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .additionalContextFile("SOUL.md");

        System.out.println("Workspace = " + WORKSPACE.toAbsolutePath());
        System.out.println();

        // 同一 session 串行调用：共用一个实例，避免 journal “active writer” 冲突
        try (HarnessAgent agent = builder.build()) {
            // 1) AGENTS.md 人设
            System.out.println("========== 1) AGENTS.md 人设 ==========");
            Msg reply = agent.call(new UserMessage("你是谁？用一句话介绍自己。"), ctx).block();
            System.out.println(reply.getTextContent());

            // 2) knowledge 产品事实
            System.out.println();
            System.out.println("========== 2) knowledge 产品事实 ==========");
            reply = agent.call(new UserMessage("VenusNote 当前版本是多少？口号是什么？"), ctx)
                    .block();
            System.out.println(reply.getTextContent());

            // 3) skill：准备 tech talk 大纲
            System.out.println();
            System.out.println("========== 3) skill talk-outline ==========");
            agent.streamEvents(
                            new UserMessage("帮我准备一个 AgentScope Workspace 主题的 tech talk 大纲。"),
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
        }

        // 4) 关掉 workspace 注入做对照
        System.out.println();
        System.out.println("========== 4) disableWorkspaceContext 对照 ==========");
        System.out.println("期望：不再强调安星笔记助手 / VenusNote 人设。");
        try (HarnessAgent agent = HarnessAgent.builder()
                .name("workspace-off")
                .agentId("workspace-off")
                .sysPrompt("You are a generic assistant. Reply in Chinese, briefly.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .disableWorkspaceContext()
                .build()) {
            Msg reply = agent.call(new UserMessage("你是谁？用一句话介绍自己。"), ctx).block();
            System.out.println(reply.getTextContent());
        }
    }
}
