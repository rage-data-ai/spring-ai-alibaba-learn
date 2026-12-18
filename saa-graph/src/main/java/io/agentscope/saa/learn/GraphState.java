package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.AppendStrategy;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

/**
 * W2 — KeyStrategy 刻意对比（无 LLM）。
 *
 * <p>同一图里两个节点都写 {@code last} 与 {@code trail}：
 * <ul>
 *   <li>{@code ReplaceStrategy} → 只保留最后一次</li>
 *   <li>{@code AppendStrategy} → 按次追加成列表</li>
 * </ul>
 *
 * <pre>
 * START → a → b → END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphState
 * </pre>
 */
public final class GraphState {
    public static void main(String[] args) throws GraphStateException {
        System.out.println("=== W2 GraphState ===");

        CompiledGraph graph = new StateGraph("key-strategy", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("last", new ReplaceStrategy());   // 覆盖
            keys.put("trail", new AppendStrategy()); // 追加
            return keys;
        })
                .addNode("a", node_async(state -> {
                    System.out.println("[node] a 写入 last=A, trail=[A]");
                    return Map.of(
                            "last", "A",
                            "trail", List.of("A"));
                }))
                .addNode("b", node_async(state -> {
                    System.out.println("[node] b 写入 last=B, trail=[B]");
                    return Map.of(
                            "last", "B",
                            "trail", List.of("B"));
                }))
                .addEdge(START, "a")
                .addEdge("a", "b")
                .addEdge("b", END)
                .compile();

        OverAllState result = graph.invoke(Map.of())
                .orElseThrow(() -> new IllegalStateException("empty state"));

        Object last = result.value("last").orElse(null);
        Object trail = result.value("trail").orElse(null);

        System.out.println();
        System.out.println("last  (Replace) = " + last + "   ← 期望只有 B");
        System.out.println("trail (Append)  = " + trail + "   ← 期望 [A, B]");
        System.out.println();
        System.out.println("W2 OK — 同一返回 Map，策略决定是覆盖还是追加。");
        System.out.println("下一课：W3 GraphBranch（条件边）。");
        System.exit(0);
    }

    private GraphState() {}
}
