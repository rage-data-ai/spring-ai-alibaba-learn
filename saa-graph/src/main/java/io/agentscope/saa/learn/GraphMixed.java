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
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

/**
 * W4 — 确定性节点 + LLM 混排（≈ Dify：检索/规则 → 生成）。
 *
 * <pre>
 * START → normalize → retrieve → answer → END
 *         规则清洗      本地检索     LLM 生成
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphMixed
 * </pre>
 */
public final class GraphMixed {
    /** 假装知识库；真实项目可换成向量检索 / DB。 */
    private static final Map<String, String> KB = Map.of(
            "stategraph", "StateGraph 用节点和边描述有状态工作流，compile 后 invoke/stream 执行。",
            "reactagent", "ReactAgent 是 SAA 的 ReAct Agent，内部跑在 Graph Runtime 上，支持工具与 HITL。",
            "keystrategy", "KeyStrategy 决定多节点写同一 key 时是 Replace 覆盖还是 Append 追加。");

    public static void main(String[] args) throws GraphStateException {
        System.out.println("=== W4 GraphMixed ===");

        ChatModel chatModel = LearnChatModels.create();
        ChatClient chat = ChatClient.builder(chatModel).build();

        CompiledGraph graph = new StateGraph("mixed", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("question", new ReplaceStrategy());
            keys.put("normalized", new ReplaceStrategy());
            keys.put("context", new ReplaceStrategy());
            keys.put("answer", new ReplaceStrategy());
            keys.put("steps", new ReplaceStrategy());
            return keys;
        })
                .addNode("normalize", node_async(state -> {
                    String q = state.value("question", String.class).orElse("").trim().toLowerCase();
                    // 规则：去标点、压空白
                    String normalized = q.replaceAll("[？?！!。．.\\s]+", " ").trim();
                    System.out.println("[node] normalize → " + normalized);
                    return Map.of(
                            "normalized", normalized,
                            "steps", List.of("normalize"));
                }))
                .addNode("retrieve", node_async(state -> {
                    String normalized = state.value("normalized", String.class).orElse("");
                    String context = KB.entrySet().stream()
                            .filter(e -> normalized.contains(e.getKey()))
                            .map(Map.Entry::getValue)
                            .findFirst()
                            .orElse("（知识库未命中）");
                    System.out.println("[node] retrieve → " + context);
                    return Map.of(
                            "context", context,
                            "steps", List.of("normalize", "retrieve"));
                }))
                .addNode("answer", node_async(state -> {
                    String question = state.value("question", String.class).orElse("");
                    String context = state.value("context", String.class).orElse("");
                    System.out.println("[node] answer ← 带着 context 调 LLM");
                    String answer = chat.prompt()
                            .system("""
                                    你是助教。必须依据「资料」回答，用一两句中文。
                                    资料未命中时如实说不知道，不要编造。
                                    """)
                            .user("资料：\n" + context + "\n\n问题：" + question)
                            .call()
                            .content();
                     return Map.of(
                            "answer", answer == null ? "" : answer,
                            "steps", List.of("normalize", "retrieve", "answer"));
                }))
                .addEdge(START, "normalize")
                .addEdge("normalize", "retrieve")
                .addEdge("retrieve", "answer")
                .addEdge("answer", END)
                .compile();

        runOnce(graph, "StateGraph 是做什么的？");
        System.out.println();
        runOnce(graph, "今天中午食堂吃什么？"); // 应未命中

        System.out.println();
        System.out.println("W4 OK — 规则/检索节点不调模型；answer 才调 LLM。");
        System.out.println("下一课：P1 SeqPipeline（SequentialAgent）。");
        System.exit(0);
    }

    private static void runOnce(CompiledGraph graph, String question) {
        System.out.println("---");
        System.out.println("Q: " + question);
        OverAllState result = graph.invoke(Map.of("question", question))
                .orElseThrow(() -> new IllegalStateException("empty state"));
        System.out.println("steps   = " + result.value("steps").orElse(List.of()));
        System.out.println("context = " + result.value("context").orElse(""));
        System.out.println("answer  = " + result.value("answer").orElse(""));
    }

    private GraphMixed() {}
}
