package io.agentscope.quickstart;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.message.UserMessage;
import io.agentscope.harness.agent.HarnessAgent;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

/**
 * 第 9 课：Skills。
 *
 * <p>Skill = {@code skills/&lt;name&gt;/SKILL.md}。系统提示里只有名称+简介；
 * 要用全文须调内置工具 {@code load_skill_through_path}。
 *
 * <pre>
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.SkillDemo
 * </pre>
 */
public class SkillDemo {
    private static final Path WORKSPACE = Path.of("workspace-skill");
    private static final Duration TIMEOUT = Duration.ofSeconds(180);

    public static void main(String[] args) {
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("skill-" + Instant.now().getEpochSecond())
                .build();

        try (HarnessAgent agent = HarnessAgent.builder()
                .name("skill-demo")
                .agentId("skill-demo")
                .sysPrompt("Follow the workspace instructions.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .build()) {

            agent.streamEvents(
                            new UserMessage(
                                    """
                                    帮我写一份会议纪要，主题：AgentScope Skill 学习。
                                    结论：Skill 要先 load 再按模板输出。
                                    待办：跑通 SkillDemo。
                                    下次：学权限系统。
                                    """),
                            ctx)
                    .doOnNext(SkillDemo::print)
                    .blockLast(TIMEOUT);

            System.out.println();
            System.out.println("可改 workspace-skill/skills/meeting-note/SKILL.md 后再跑，看输出是否跟着变。");
        }
    }

    private static void print(AgentEvent e) {
        switch (e.getType()) {
            case TOOL_CALL_START -> System.out.println(
                    "\n[工具] " + ((ToolCallStartEvent) e).getToolCallName());
            case TEXT_BLOCK_DELTA -> System.out.print(((TextBlockDeltaEvent) e).getDelta());
            case TEXT_BLOCK_END, AGENT_RESULT -> System.out.println();
            default -> {}
        }
        System.out.flush();
    }
}
