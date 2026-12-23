package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.GraphRepresentation;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;

import java.util.HashMap;
import java.util.Map;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

/**
 * X1 — 嵌套图：子图先单独 compile，再 {@code addNode("writing", compiledSubGraph)} 挂进父图；
 * {@code getGraph(MERMAID)} 导出结构。
 *
 * <pre>
 * 父图: START → prepare → writing(子图) → wrap → END
 * 子图: START → draft → polish → END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.NestedGraph
 * </pre>
 */
public final class NestedGraph {
    public static void main(String[] args) throws GraphStateException {
        System.out.println("=== X1 NestedGraph ===");
        System.out.println("流程: prepare → writing(子图: draft→polish) → wrap");
        System.out.println();

        CompiledGraph writing = buildWritingSubgraph();
        CompiledGraph parent = buildParent(writing);

        System.out.println("--- 子图 Mermaid ---");
        System.out.println(writing.getGraph(GraphRepresentation.Type.MERMAID, "writing", true).content());
        System.out.println("--- 父图 Mermaid（展开子图）---");
        System.out.println(parent.getGraph(GraphRepresentation.Type.MERMAID, "parent", true).content());

        OverAllState state = parent.invoke(Map.of("topic", "StateGraph"))
                .orElseThrow(() -> new IllegalStateException("empty state"));

        System.out.println("topic  = " + state.value("topic").orElse(""));
        System.out.println("draft  = " + state.value("draft").orElse(""));
        System.out.println("final  = " + state.value("final").orElse(""));
        System.out.println("result = " + state.value("result").orElse(""));
        System.out.println();
        System.out.println("X1 OK — 子图是父图上的一个节点；Mermaid 能看出嵌套。");
        System.out.println("下一课：X2 GraphRag。");
        System.exit(0);
    }

    /** 子图：写草稿再润色。父图只把它当成一个节点。 */
    private static CompiledGraph buildWritingSubgraph() throws GraphStateException {
        return new StateGraph("writing", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("topic", new ReplaceStrategy());
            keys.put("draft", new ReplaceStrategy());
            keys.put("final", new ReplaceStrategy());
            return keys;
        })
                .addNode("draft", node_async(state -> {
                    String topic = state.value("topic", String.class).orElse("");
                    String draft = "关于「" + topic + "」的草稿";
                    System.out.println("  [子图] draft → " + draft);
                    return Map.of("draft", draft);
                }))
                .addNode("polish", node_async(state -> {
                    String draft = state.value("draft", String.class).orElse("");
                    String polished = draft + "（已润色）";
                    System.out.println("  [子图] polish → " + polished);
                    return Map.of("final", polished);
                }))
                .addEdge(START, "draft")
                .addEdge("draft", "polish")
                .addEdge("polish", END)
                .compile();
    }

    private static CompiledGraph buildParent(CompiledGraph writing) throws GraphStateException {
        return new StateGraph("parent", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("topic", new ReplaceStrategy());
            keys.put("draft", new ReplaceStrategy());
            keys.put("final", new ReplaceStrategy());
            keys.put("result", new ReplaceStrategy());
            return keys;
        })
                .addNode("prepare", node_async(state -> {
                    String topic = state.value("topic", String.class).orElse("");
                    System.out.println("[父图] prepare ← " + topic);
                    return Map.of("topic", topic.trim());
                }))
                .addNode("writing", writing)
                .addNode("wrap", node_async(state -> {
                    String polished = state.value("final", String.class).orElse("");
                    String result = "【成稿】" + polished;
                    System.out.println("[父图] wrap → " + result);
                    return Map.of("result", result);
                }))
                .addEdge(START, "prepare")
                .addEdge("prepare", "writing")
                .addEdge("writing", "wrap")
                .addEdge("wrap", END)
                .compile();
    }

    private NestedGraph() {}
}
