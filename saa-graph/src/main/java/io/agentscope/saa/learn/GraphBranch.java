package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncEdgeAction.edge_async;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

/**
 * W3 — 条件边：分类后进不同专家。
 *
 * <pre>
 * START → classify ──java──→ java_expert ──→ END
 *                  └──python→ python_expert ─┘
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphBranch
 * </pre>
 */
public final class GraphBranch {
    public static void main(String[] args) throws GraphStateException {
        System.out.println("=== W3 GraphBranch ===");

        ChatModel chatModel = LearnChatModels.create();
        ChatClient chat = ChatClient.builder(chatModel).build();

        CompiledGraph graph = new StateGraph("branch", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("question", new ReplaceStrategy());
            keys.put("route", new ReplaceStrategy());
            keys.put("answer", new ReplaceStrategy());
            // 本课用 Replace 写「完整路径」，避免多次 invoke 时 Append 串台
            keys.put("steps", new ReplaceStrategy());
            return keys;
        })
                // 规则分类（本课盯条件边；W4 可换成 LLM 分类）
                .addNode("classify", node_async(state -> {
                    String q = state.value("question", String.class).orElse("").toLowerCase();
                    String route = q.contains("python") || q.contains("py ") ? "python" : "java";
                    System.out.println("[node] classify → route=" + route);
                    return Map.of("route", route, "steps", List.of("classify"));
                }))
                .addNode("java_expert", node_async(state -> {
                    String q = state.value("question", String.class).orElse("");
                    System.out.println("[node] java_expert");
                    String answer = chat.prompt()
                            .system("你是 Java 专家。用一两句中文回答，提到 Java。")
                            .user(q)
                            .call()
                            .content();
                    return Map.of(
                            "answer", answer == null ? "" : answer,
                            "steps", List.of("classify", "java_expert"));
                }))
                .addNode("python_expert", node_async(state -> {
                    String q = state.value("question", String.class).orElse("");
                    System.out.println("[node] python_expert");
                    String answer = chat.prompt()
                            .system("你是 Python 专家。用一两句中文回答，提到 Python。")
                            .user(q)
                            .call()
                            .content();
                    return Map.of(
                            "answer", answer == null ? "" : answer,
                            "steps", List.of("classify", "python_expert"));
                }))
                .addEdge(START, "classify")
                .addConditionalEdges(
                        "classify",
                        edge_async(state -> state.value("route", String.class).orElse("java")),
                        Map.of(
                                "java", "java_expert",
                                "python", "python_expert"))
                .addEdge("java_expert", END)
                .addEdge("python_expert", END)
                .compile();

        runOnce(graph, "Java 里 HashMap 和 ConcurrentHashMap 差在哪？");
        System.out.println();
        runOnce(graph, "Python 列表和元组有什么区别？");

        System.out.println();
        System.out.println("W3 OK — classify 的 route 决定走哪条边。");
        System.out.println("下一课：W4 GraphMixed（规则 + LLM 混排）。");
        System.exit(0);
    }

    private static void runOnce(CompiledGraph graph, String question) {
        System.out.println("---");
        System.out.println("Q: " + question);
        OverAllState result = graph.invoke(Map.of("question", question))
                .orElseThrow(() -> new IllegalStateException("empty state"));
        System.out.println("steps  = " + result.value("steps").orElse(List.of()));
        System.out.println("answer = " + result.value("answer").orElse(""));
    }

    private GraphBranch() {}
}
