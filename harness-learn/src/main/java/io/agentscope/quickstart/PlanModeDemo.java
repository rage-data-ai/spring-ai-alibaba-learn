package io.agentscope.quickstart;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.AgentResultEvent;
import io.agentscope.core.event.ConfirmResult;
import io.agentscope.core.event.RequireUserConfirmEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.message.GenerateReason;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.message.UserMessage;
import io.agentscope.harness.agent.HarnessAgent;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Plan Mode：规划 → 你输入 y/n → 批准后由模型自己写文件。
 *
 * <pre>
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.PlanModeDemo
 * </pre>
 */
public class PlanModeDemo {
    private static final Path WORKSPACE = Path.of("workspace-plan");
    private static final Duration TIMEOUT = Duration.ofSeconds(180);

    public static void main(String[] args) {
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("plan-" + Instant.now().getEpochSecond())
                .build();

        try (HarnessAgent agent = HarnessAgent.builder()
                .name("plan-demo")
                .agentId("plan-demo")
                .sysPrompt("Follow the workspace instructions.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .enablePlanMode()
                .build()) {

            AtomicReference<RequireUserConfirmEvent> pending = new AtomicReference<>();
            AtomicReference<Msg> lastResult = new AtomicReference<>();

            System.out.println("1) 模型先规划，调到 plan_exit 会停住等你确认");
            agent.streamEvents(
                            new UserMessage(
                                    """
                                    请用 Plan Mode：在 notes/hello.md 写一行「你好，Plan Mode」。
                                    先 plan_enter、plan_write，再 plan_exit；我确认后你再创建文件。
                                    """),
                            ctx)
                    .doOnNext(e -> {
                        print(e);
                        if (e.getType() == AgentEventType.REQUIRE_USER_CONFIRM) {
                            pending.set((RequireUserConfirmEvent) e);
                        }
                        if (e.getType() == AgentEventType.AGENT_RESULT) {
                            lastResult.set(((AgentResultEvent) e).getResult());
                        }
                    })
                    .blockLast(TIMEOUT);

            RequireUserConfirmEvent confirm = pending.get();
            if (confirm == null) {
                confirm = fromAsking(lastResult.get());
            }
            if (confirm == null) {
                System.out.println("没有收到确认请求（可能没调 plan_exit）");
                return;
            }

            System.out.println();
            System.out.print("2) 输入 y 批准 / n 拒绝: ");
            System.out.flush();
            boolean ok = new Scanner(System.in).nextLine().trim().equalsIgnoreCase("y");
            System.out.println(ok ? "已批准，模型继续执行…" : "已拒绝");

            Map<String, Object> meta = new HashMap<>();
            meta.put(
                    Msg.METADATA_CONFIRM_RESULTS,
                    confirm.getToolCalls().stream()
                            .map(t -> new ConfirmResult(ok, t))
                            .toList());

            agent.streamEvents(
                            List.of(Msg.builder()
                                    .name("user")
                                    .role(MsgRole.USER)
                                    .textContent(ok ? "approved" : "denied")
                                    .metadata(meta)
                                    .build()),
                            ctx)
                    .doOnNext(PlanModeDemo::print)
                    .blockLast(TIMEOUT);

            System.out.println();
            System.out.println("3) 结束（批准后文件应由模型自动创建，可打开 workspace-plan/notes/hello.md 查看）");
        }
    }

    private static void print(AgentEvent e) {
        switch (e.getType()) {
            case TOOL_CALL_START -> System.out.println(
                    "[工具] " + ((ToolCallStartEvent) e).getToolCallName());
            case REQUIRE_USER_CONFIRM -> System.out.println("[停下] 等待你确认");
            case TEXT_BLOCK_DELTA -> System.out.print(((TextBlockDeltaEvent) e).getDelta());
            case TEXT_BLOCK_END, AGENT_RESULT -> System.out.println();
            default -> {}
        }
        System.out.flush();
    }

    private static RequireUserConfirmEvent fromAsking(Msg msg) {
        if (msg == null || msg.getGenerateReason() != GenerateReason.PERMISSION_ASKING) {
            return null;
        }
        List<ToolUseBlock> asking = msg.getContent().stream()
                .filter(ToolUseBlock.class::isInstance)
                .map(ToolUseBlock.class::cast)
                .toList();
        return asking.isEmpty() ? null : new RequireUserConfirmEvent(msg.getId(), asking);
    }
}
