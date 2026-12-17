package io.agentscope.quickstart;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.UserMessage;
import io.agentscope.harness.agent.HarnessAgent;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

/**
 * 第 14 课加深：Journal lease（同 session 只能有一个 writer）。
 *
 * <p>Journal 给每个 session/thread 一把「写租约」。同一时刻两个 {@link HarnessAgent}
 * 抢同一 session 会报 {@code Thread already has an active writer}。
 * 本地多轮对话：共用一个 agent 实例；Web：每请求一个 agent，但同一 session 不要并发。
 *
 * <pre>
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.JournalLeaseDemo
 * </pre>
 */
public class JournalLeaseDemo {
    private static final Path WORKSPACE = Path.of("workspace-journal");
    private static final Duration TIMEOUT = Duration.ofSeconds(120);

    public static void main(String[] args) {
        String sessionId = "lease-" + Instant.now().getEpochSecond();
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId(sessionId)
                .build();

        System.out.println("sessionId = " + sessionId);
        System.out.println();

        demoOneAgentMultiTurn(ctx);
        demoTwoAgentsSameSessionConflict(ctx);
    }

    /** 正确：一个实例串行多轮，租约一直在自己手里。 */
    private static void demoOneAgentMultiTurn(RuntimeContext ctx) {
        System.out.println("========== 1) 正确：同一 agent 多轮 ==========");

        try (HarnessAgent agent = HarnessAgent.builder()
                .name("lease-ok")
                .agentId("lease-ok")
                .sysPrompt("Reply in Chinese, one short sentence.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .build()) {

            var r1 = agent.call(new UserMessage("我叫 Alice。"), ctx).block(TIMEOUT);
            System.out.println("第1轮: " + (r1 == null ? "<null>" : r1.getTextContent()));

            var r2 = agent.call(new UserMessage("我叫什么名字？"), ctx).block(TIMEOUT);
            System.out.println("第2轮: " + (r2 == null ? "<null>" : r2.getTextContent()));
            System.out.println("（应能记住 Alice）");
        }
        System.out.println();
    }

    /**
     * 错误示范：agent1 还没 close，又用同一 session 建 agent2 并调用 → 抢租约失败。
     */
    private static void demoTwoAgentsSameSessionConflict(RuntimeContext ctx) {
        System.out.println("========== 2) 冲突：两 agent 同时占同一 session ==========");

        try (HarnessAgent agent1 = HarnessAgent.builder()
                .name("lease-a")
                .agentId("lease-a")
                .sysPrompt("Reply briefly.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .build()) {

            // agent1 先占住 writer 租约
            agent1.call(new UserMessage("ping"), ctx).block(TIMEOUT);
            System.out.println("agent1 已占用 session 写租约");

            try (HarnessAgent agent2 = HarnessAgent.builder()
                    .name("lease-b")
                    .agentId("lease-b")
                    .sysPrompt("Reply briefly.")
                    .model(VenusModels.create())
                    .workspace(WORKSPACE)
                    .build()) {

                System.out.println("agent2 尝试同 session 再写…");
                agent2.call(new UserMessage("pong"), ctx).block(TIMEOUT);
                System.out.println("（若看到这行，说明没冲突到——少见）");
            } catch (Exception e) {
                Throwable t = root(e);
                System.out.println("预期异常: " + t.getClass().getSimpleName());
                System.out.println("信息: " + t.getMessage());
                System.out.println("（常见文案含 active writer / ownership / lease）");
            }
        }
        System.out.println();
        System.out.println("结论：同 session 不要并发开多个 HarnessAgent；多轮共用一个实例。");
    }

    private static Throwable root(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t;
    }
}
