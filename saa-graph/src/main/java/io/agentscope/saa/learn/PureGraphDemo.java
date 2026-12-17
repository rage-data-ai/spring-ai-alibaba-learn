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
 * E1 — 纯函数最小 StateGraph（无 LLM、无 AgentScope）。
 *
 * <pre>
 * START → greet → shout → END
 * </pre>
 *
 * 盯：steps 路径、final 文本；建立「图 = 写死流水线」直觉。
 *
 * <pre>
 * cd saa-graph
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.saa.learn.PureGraphDemo
 * </pre>
 */
public final class PureGraphDemo {
    public static void main(String[] args) throws GraphStateException {
        System.out.println("=== E1 PureGraphDemo ===");

        CompiledGraph graph = new StateGraph("pure-demo", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("input", new ReplaceStrategy());
            keys.put("text", new ReplaceStrategy());
            keys.put("steps", new AppendStrategy());
            return keys;
        })
                .addNode("greet", node_async(state -> {
                    String input = state.value("input", String.class).orElse("");
                    return Map.of(
                            "text", "hello, " + input,
                            "steps", List.of("greet"));
                }))
                .addNode("shout", node_async(state -> {
                    String text = state.value("text", String.class).orElse("");
                    return Map.of(
                            "text", text.toUpperCase(),
                            "steps", List.of("shout"));
                }))
                .addEdge(START, "greet")
                .addEdge("greet", "shout")
                .addEdge("shout", END)
                .compile();

        OverAllState result = graph.invoke(Map.of("input", "agentscope graph"))
                .orElseThrow(() -> new IllegalStateException("graph returned empty state"));

        System.out.println("steps = " + result.value("steps").orElse(List.of()));
        System.out.println("text  = " + result.value("text").orElse(""));
        System.out.println();
        System.out.println("E1 OK — 期望 steps=[greet, shout]，text=HELLO, AGENTSCOPE GRAPH");
        System.out.println("下一课：B0 AsBridgeDemo（AgentScopeAgent 桥接）。");
    }

    private PureGraphDemo() {}
}
