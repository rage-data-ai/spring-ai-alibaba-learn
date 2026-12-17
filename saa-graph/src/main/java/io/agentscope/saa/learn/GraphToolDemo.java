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
 * A3 — 图节点里 Spring AI 工具调用（{@code @Tool} + {@code ChatClient.tools(...)}）。
 *
 * <pre>
 * START → with_tools → END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphToolDemo
 * </pre>
 */
public final class GraphToolDemo {
    public static void main(String[] args) throws GraphStateException {
        System.out.println("=== A3 GraphToolDemo ===");

        ChatModel chatModel = LearnChatModels.create();
        DemoTools tools = new DemoTools();
        ChatClient chatClient = ChatClient.builder(chatModel).build();

        CompiledGraph graph = new StateGraph("tool-demo", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("question", new ReplaceStrategy());
            keys.put("answer", new ReplaceStrategy());
            keys.put("steps", new AppendStrategy());
            return keys;
        })
                .addNode("with_tools", node_async(state -> {
                    String question = state.value("question", String.class).orElse("");
                    System.out.println("[node] with_tools ← " + question);

                    String answer = chatClient.prompt()
                            .system("""
                                    你是笔记助手。需要读写笔记时必须调用工具 saveNote / readNote。
                                    用中文简短回答用户。
                                    """)
                            .user(question)
                            .tools(tools)
                            .call()
                            .content();

                    return Map.of(
                            "answer", answer == null ? "" : answer,
                            "steps", List.of("with_tools"));
                }))
                .addEdge(START, "with_tools")
                .addEdge("with_tools", END)
                .compile();

        OverAllState result = graph.invoke(Map.of(
                        "question",
                        "先用工具保存一条笔记，标题是「图学习」，内容是「A3 学工具调用」；"
                                + "然后再读出来，告诉我内容是什么。"))
                .orElseThrow(() -> new IllegalStateException("empty state"));

        System.out.println("steps  = " + result.value("steps").orElse(List.of()));
        System.out.println("answer = " + result.value("answer").orElse(""));
        System.out.println();
        System.out.println("A3 OK — 期望日志出现 [tool] saveNote 与 [tool] readNote。");
        System.out.println("下一课：S1 FirstReactAgent。");
        System.exit(0);
    }

    private GraphToolDemo() {}
}
