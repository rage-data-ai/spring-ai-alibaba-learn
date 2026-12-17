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
 * 下一课：Task List（待办清单）。
 *
 * <p>{@code enableTaskList()} 会挂上 {@code todo_write} 等工具；每轮推理前还会提醒当前待办。
 * 和 Plan Mode 不同：这里不暂停等人确认，只是让模型自己勾进度。
 *
 * <pre>
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.TaskListDemo
 * </pre>
 */
public class TaskListDemo {
    private static final Path WORKSPACE = Path.of("workspace-todo");
    private static final Duration TIMEOUT = Duration.ofSeconds(180);

    public static void main(String[] args) {
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("todo-" + Instant.now().getEpochSecond())
                .build();

        try (HarnessAgent agent = HarnessAgent.builder()
                .name("todo-demo")
                .agentId("todo-demo")
                .sysPrompt("Follow the workspace instructions.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .enableTaskList(true)
                .build()) {

            System.out.println("期望看到 [工具] todo_write（建清单 / 更新状态）");
            System.out.println();

            agent.streamEvents(
                            new UserMessage(
                                    """
                                    请处理三件事（用 todo_write 管理进度，不要一次说完就结束）：
                                    1) 用一句话解释什么是 Task List
                                    2) 用一句话说明它和 Plan Mode 的区别
                                    3) 用一句话给出使用建议
                                    全部完成后做个简短总结。
                                    """),
                            ctx)
                    .doOnNext(TaskListDemo::print)
                    .blockLast(TIMEOUT);

            System.out.println();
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
