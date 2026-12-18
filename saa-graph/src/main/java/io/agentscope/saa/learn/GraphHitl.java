package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.CompileConfig;
import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.action.AsyncNodeActionWithConfig;
import com.alibaba.cloud.ai.graph.action.InterruptableAction;
import com.alibaba.cloud.ai.graph.action.InterruptionMetadata;
import com.alibaba.cloud.ai.graph.checkpoint.config.SaverConfig;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Scanner;
import java.util.concurrent.CompletableFuture;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

/**
 * R3 — 图级 HITL：{@code review} 节点 {@code interruptAfter} 后，从控制台读人审，
 * 再 {@code updateState} + {@code resume}（对照 S2 工具级 HITL）。
 *
 * <pre>
 * START → draft → review(中断) → 控制台审批 → publish → END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphHitl
 * # 中断后输入 y / n（或 通过 / 拒绝）
 * </pre>
 */
public final class GraphHitl {
    public static void main(String[] args) throws Exception {
        System.out.println("=== R3 GraphHitl ===");
        System.out.println("流程: draft → review(中断) → 你审批 → publish");
        System.out.println();

        ChatModel chatModel = LearnChatModels.create();
        ChatClient chat = ChatClient.builder(chatModel).build();
        MemorySaver saver = new MemorySaver();

        CompiledGraph graph = new StateGraph("hitl", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("topic", new ReplaceStrategy());
            keys.put("draft", new ReplaceStrategy());
            keys.put("approved", new ReplaceStrategy());
            keys.put("published", new ReplaceStrategy());
            return keys;
        })
                .addNode("draft", node_async(state -> {
                    String topic = state.value("topic", String.class).orElse("");
                    String draft = chat.prompt()
                            .system("你是写作者。围绕主题写一句中文草稿，不要解释。")
                            .user(topic)
                            .call()
                            .content();
                    return Map.of("draft", draft == null ? "" : draft);
                }))
                .addNode("review", new ReviewGate())
                .addNode("publish", node_async(state -> {
                    boolean ok = !Boolean.FALSE.equals(state.value("approved").orElse(true));
                    String draft = state.value("draft", String.class).orElse("");
                    return Map.of("published", ok ? draft : "");
                }))
                .addEdge(START, "draft")
                .addEdge("draft", "review")
                .addEdge("review", "publish")
                .addEdge("publish", END)
                .compile(CompileConfig.builder()
                        .saverConfig(SaverConfig.builder().register(saver).build())
                        .build());

        RunnableConfig config = RunnableConfig.builder().threadId("r3-hitl").build();

        // ① 跑到 review，自动中断
        Optional<NodeOutput> first = graph.invokeAndGetOutput(
                Map.of("topic", "用一句话介绍图级 HITL"), config);

        if (first.isEmpty() || !(first.get() instanceof InterruptionMetadata pause)) {
            System.err.println("未中断，退出。输出: " + first.orElse(null));
            System.exit(1);
            return;
        }

        String draft = String.valueOf(pause.state().value("draft").orElse(""));
        System.out.println("① 中断 @ " + pause.node());
        System.out.println("   待审草稿: " + oneLine(draft));
        System.out.println();

        // ② 控制台人审
        boolean approved = askApprove();
        System.out.println();

        RunnableConfig afterReview = graph.updateState(config, Map.of("approved", approved));

        // ③ resume 继续跑 publish
        RunnableConfig resume = RunnableConfig.builder(afterReview)
                .resume()
                .addMetadata(RunnableConfig.HUMAN_FEEDBACK_METADATA_KEY,
                        approved ? "approved" : "rejected")
                .build();
        OverAllState end = graph.invoke((Map<String, Object>) null, resume)
                .orElseThrow(() -> new IllegalStateException("resume 无结果"));

        String published = String.valueOf(end.value("published").orElse(""));
        System.out.println("③ resume → publish");
        if (published.isBlank()) {
            System.out.println("   结果: 未发布");
        } else {
            System.out.println("   结果: 已发布 — " + oneLine(published));
        }
        System.out.println();
        System.out.println("R3 OK。下一课：M1 RoutingDemo。");
        System.exit(0);
    }

    /** 从 stdin 读审批：y/通过 → true；n/拒绝 → false。 */
    private static boolean askApprove() {
        System.out.print("② 请审批 [y=通过 / n=拒绝]: ");
        System.out.flush();
        Scanner in = new Scanner(System.in);
        while (true) {
            if (!in.hasNextLine()) {
                System.out.println("拒绝（无输入）");
                return false;
            }
            String line = in.nextLine().trim().toLowerCase();
            if (line.equals("y") || line.equals("yes")
                    || line.equals("通过") || line.equals("同意") || line.equals("ok")) {
                System.out.println("   → 通过");
                return true;
            }
            if (line.equals("n") || line.equals("no")
                    || line.equals("拒绝") || line.equals("驳回")) {
                System.out.println("   → 拒绝");
                return false;
            }
            System.out.print("   请输入 y 或 n: ");
            System.out.flush();
        }
    }

    /** review：跑完后 interruptAfter，把控制权交给人。 */
    static final class ReviewGate implements AsyncNodeActionWithConfig, InterruptableAction {
        @Override
        public CompletableFuture<Map<String, Object>> apply(OverAllState state, RunnableConfig config) {
            return CompletableFuture.completedFuture(Map.of());
        }

        @Override
        public Optional<InterruptionMetadata> interrupt(
                String nodeId, OverAllState state, RunnableConfig config) {
            return Optional.empty();
        }

        @Override
        public Optional<InterruptionMetadata> interruptAfter(
                String nodeId,
                OverAllState state,
                Map<String, Object> actionResult,
                RunnableConfig config) {
            return Optional.of(InterruptionMetadata.builder(nodeId, state)
                    .addMetadata("reason", "awaiting_human_review")
                    .build());
        }
    }

    private static String oneLine(String t) {
        if (t == null) {
            return "";
        }
        return t.replace('\n', ' ').trim();
    }

    private GraphHitl() {}
}
