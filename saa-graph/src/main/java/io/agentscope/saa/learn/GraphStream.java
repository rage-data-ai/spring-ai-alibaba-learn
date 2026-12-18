package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import com.alibaba.cloud.ai.graph.streaming.StreamingOutput;
import org.springframework.ai.chat.model.ChatModel;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * R2 — {@link ReactAgent#stream}：图级流式事件（节点边界 + token 块）。
 *
 * <p>对照 A2：A2 是手写图节点里塞 {@code ChatClient.stream}；本课是 Agent 自带 Graph 的
 * {@code stream()}。对照 R1：R1 用 {@code call} 等全文；本课边生成边收。
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphStream
 * </pre>
 */
public final class GraphStream {
    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== R2 GraphStream ===");

        ChatModel chatModel = LearnChatModels.create();

        ReactAgent agent = ReactAgent.builder()
                .name("stream_demo")
                .model(chatModel)
                .instruction("用两三句中文简短回答。")
                .build();

        AtomicInteger chunks = new AtomicInteger();
        StringBuilder assembled = new StringBuilder();

        System.out.println("--- stream 开始 ---");
        agent.stream("StateGraph 和普通 if-else 流程差在哪？")
                .doOnNext(output -> onEvent(output, chunks, assembled))
                .blockLast(Duration.ofSeconds(90));

        System.out.println();
        System.out.println("--- stream 结束 ---");
        System.out.println("chunks ≈ " + chunks.get() + ", assembled.length = " + assembled.length());
        System.out.println();
        System.out.println("R2 OK — stream 同时给出节点事件与 StreamingOutput.chunk。");
        System.out.println("下一课：R3 GraphHitl（图级 HITL）。");
        System.exit(0);
    }

    private static void onEvent(NodeOutput output, AtomicInteger chunks, StringBuilder assembled) {
        if (output instanceof StreamingOutput<?> so) {
            String piece = so.chunk();
            if (piece != null && !piece.isEmpty()) {
                System.out.print(piece);
                assembled.append(piece);
                chunks.incrementAndGet();
            }
            return;
        }
        // 非流式块：节点完成等边界事件
        String node = output.node();
        if (node != null && !node.isBlank()) {
            System.out.println();
            System.out.println("[graph] node=" + node);
        }
    }

    private GraphStream() {}
}
