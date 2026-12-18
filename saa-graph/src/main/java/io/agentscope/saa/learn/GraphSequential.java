package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.AppendStrategy;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

/**
 * W1 — 两 LLM 节点串行，靠 state 传结果（≈ Dify 两节点串联）。
 *
 * <pre>
 * START → writer → polisher → END
 *         ↓ draft    ↓ final
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphSequential
 * </pre>
 */
public final class GraphSequential {
    public static void main(String[] args) throws GraphStateException {
        System.out.println("=== W1 GraphSequential ===");

        ChatModel chatModel = LearnChatModels.create();
        ChatClient chat = ChatClient.builder(chatModel).build();

        CompiledGraph graph = new StateGraph("sequential", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("topic", new ReplaceStrategy());
            keys.put("draft", new ReplaceStrategy());
            keys.put("final", new ReplaceStrategy());
            keys.put("steps", new AppendStrategy());
            return keys;
        })
                .addNode("writer", node_async(state -> {
                    String topic = state.value("topic", String.class).orElse("");
                    System.out.println("[node] writer ← " + topic);
                    String draft = chat.prompt()
                            .system("你是写作者。围绕主题写一句中文草稿，不要解释。")
                            .user(topic)
                            .call()
                            .content();
                    System.out.println("[node] writer → draft: " + draft);
                    return Map.of(
                            "draft", draft == null ? "" : draft,
                            "steps", List.of("writer"));
                }))
                .addNode("polisher", node_async(state -> {
                    String draft = state.value("draft", String.class).orElse("");
                    System.out.println("[node] polisher ← draft");
                    String polished = chat.prompt()
                            .system("你是润色编辑。把草稿改得更通顺，只输出改写后的一句话。")
                            .user(draft)
                            .call()
                            .content();
                    System.out.println("[node] polisher → final: " + polished);
                    return Map.of(
                            "final", polished == null ? "" : polished,
                            "steps", List.of("polisher"));
                }))
                .addEdge(START, "writer")
                .addEdge("writer", "polisher")
                .addEdge("polisher", END)
                .compile();

        OverAllState result = graph.invoke(Map.of("topic", "用一句话介绍 StateGraph"))
                .orElseThrow(() -> new IllegalStateException("empty state"));

        System.out.println();
        System.out.println("steps = " + result.value("steps").orElse(List.of()));
        System.out.println("draft = " + result.value("draft").orElse(""));
        System.out.println("final = " + result.value("final").orElse(""));
        System.out.println();
        System.out.println("W1 OK — writer 的 draft 被 polisher 读到；边决定顺序。");
        System.out.println("下一课：W2 GraphState（KeyStrategy）。");
        System.exit(0);
    }

    private GraphSequential() {}
}
