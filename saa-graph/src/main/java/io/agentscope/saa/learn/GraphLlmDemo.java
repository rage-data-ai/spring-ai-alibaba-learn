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
 * A1 — 图节点里调 Spring AI（ChatModel / ChatClient），仍是手写 StateGraph。
 *
 * <pre>
 * START → ask_llm → END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphLlmDemo
 * </pre>
 */
public final class GraphLlmDemo {
    public static void main(String[] args) throws GraphStateException {
        System.out.println("=== A1 GraphLlmDemo ===");

        ChatModel chatModel = LearnChatModels.create();
        ChatClient chatClient = ChatClient.builder(chatModel).build();

        CompiledGraph graph = new StateGraph("llm-demo", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("question", new ReplaceStrategy());
            keys.put("answer", new ReplaceStrategy());
            keys.put("steps", new AppendStrategy());
            return keys;
        })
                .addNode("ask_llm", node_async(state -> {
                    String question = state.value("question", String.class)
                            .orElse("用一句话介绍 Spring AI Alibaba Graph");
                    System.out.println("[node] ask_llm ← " + question);

                    String answer = chatClient.prompt()
                            .system("你是简洁的助教，用中文回答，不超过两句话。")
                            .user(question)
                            .call()
                            .content();

                    return Map.of(
                            "answer", answer == null ? "" : answer,
                            "steps", List.of("ask_llm"));
                }))
                .addEdge(START, "ask_llm")
                .addEdge("ask_llm", END)
                .compile();

        OverAllState result = graph.invoke(Map.of(
                        "question", "用一句话说明 StateGraph 是做什么的？"))
                .orElseThrow(() -> new IllegalStateException("empty state"));

        System.out.println("steps  = " + result.value("steps").orElse(List.of()));
        System.out.println("answer = " + result.value("answer").orElse(""));
        System.out.println();
        System.out.println("A1 OK — 图骨架同 E1，节点里换成了 Spring AI ChatClient.call。");
        System.out.println("下一课：A2 流式 / A3 工具。");
        System.exit(0); // OkHttp 非守护线程，否则 JVM 不退出
    }

    private GraphLlmDemo() {}
}
