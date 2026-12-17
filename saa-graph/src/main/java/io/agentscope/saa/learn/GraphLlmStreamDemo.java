package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.AppendStrategy;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import com.alibaba.cloud.ai.graph.streaming.StreamingOutput;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

/**
 * A2 — 图节点里 Spring AI 流式；用 {@code graph.stream} 消费 token 级输出。
 *
 * <p>对照 A1：A1 是 {@code call()} 一次拿全文；本课是边生成边打印。
 *
 * <pre>
 * START → ask_llm_stream → END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphLlmStreamDemo
 * </pre>
 */
public final class GraphLlmStreamDemo {
    public static void main(String[] args) throws GraphStateException {
        System.out.println("=== A2 GraphLlmStreamDemo ===");

        ChatModel chatModel = LearnChatModels.create();
        ChatClient chatClient = ChatClient.builder(chatModel).build();

        CompiledGraph graph = new StateGraph("llm-stream-demo", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("question", new ReplaceStrategy());
            keys.put("messages", new AppendStrategy());
            return keys;
        })
                .addNode("ask_llm_stream", node_async(new StreamLlmNode(chatClient)))
                .addEdge(START, "ask_llm_stream")
                .addEdge("ask_llm_stream", END)
                .compile();

        System.out.print("[stream] ");
        StringBuilder assembled = new StringBuilder();
        graph.stream(Map.of("question", "用两三句话说明 StateGraph 和普通 if-else 流程有什么不同？"))
                .doOnNext(output -> {
                    if (output instanceof StreamingOutput<?> chunk && chunk.chunk() != null) {
                        String piece = chunk.chunk();
                        System.out.print(piece);
                        assembled.append(piece);
                    } else if (!(output instanceof StreamingOutput<?>)) {
                        // 节点边界事件，可忽略；需要时打印 node id
                        String node = nodeId(output);
                        if (node != null) {
                            System.out.println();
                            System.out.println("[graph] node=" + node);

                        }
                    }
                })
                .blockLast(Duration.ofSeconds(90));

        System.out.println();
        System.out.println();
        System.out.println("assembled.length = " + assembled.length());
        System.out.println("A2 OK — 图用 stream()；节点返回 ChatClient 的流，框架拆成 StreamingOutput。");
        System.out.println("下一课：A3 GraphToolDemo（工具调用）。");
        System.exit(0); // OkHttp 非守护线程，否则 JVM 不退出
    }

    private static String nodeId(NodeOutput output) {
        try {
            return output.node();
        } catch (Exception e) {
            return null;
        }
    }

    /** 官方味道：节点里 stream().chatResponse()，把 Flux 放进 state。 */
    static final class StreamLlmNode implements NodeAction {
        private final ChatClient chatClient;

        StreamLlmNode(ChatClient chatClient) {
            this.chatClient = chatClient;
        }

        @Override
        public Map<String, Object> apply(OverAllState state) {
            String question = state.value("question", String.class)
                    .orElse("介绍一下 Spring AI");
            System.out.println("[node] ask_llm_stream ← " + question);

            Flux<ChatResponse> responses = chatClient.prompt()
                    .system("你是简洁的助教，用中文回答。")
                    .user(question)
                    .stream()
                    .chatResponse();

            return Map.of("messages", responses);
        }
    }

    private GraphLlmStreamDemo() {}
}
