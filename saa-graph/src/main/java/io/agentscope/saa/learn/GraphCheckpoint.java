package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;

/**
 * R1 — Checkpoint + {@code threadId}：多轮会话状态持久（进程内 {@link MemorySaver}）。
 *
 * <p>同 threadId → 记得上一轮；换 threadId → 新会话。
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphCheckpoint
 * </pre>
 */
public final class GraphCheckpoint {
    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== R1 GraphCheckpoint ===");

        ChatModel chatModel = LearnChatModels.create();
        MemorySaver saver = new MemorySaver();

        ReactAgent agent = ReactAgent.builder()
                .name("memory_demo")
                .model(chatModel)
                .instruction("你是助教。结合对话历史简短用中文回答。若用户问你他的名字，从历史里找。")
                .saver(saver)
                .build();

        String thread = "r1-session-A";
        RunnableConfig same = RunnableConfig.builder().threadId(thread).build();

        System.out.println("--- 同 threadId=" + thread + " ---");
        AssistantMessage r1 = agent.call("我叫小明，请记住。", same);
        System.out.println("轮1: " + r1.getText());

        AssistantMessage r2 = agent.call("我叫什么名字？", same);
        System.out.println("轮2: " + r2.getText());

        System.out.println();
        System.out.println("--- 换 threadId=r1-session-B（应不记得）---");
        RunnableConfig other = RunnableConfig.builder().threadId("r1-session-B").build();
        AssistantMessage r3 = agent.call("我叫什么名字？", other);
        System.out.println("新会话: " + r3.getText());

        System.out.println();
        System.out.println("R1 OK — saver + 同 threadId = 多轮记忆；换 thread = 新状态。");
        System.out.println("下一课：R2 GraphStream。");
        System.exit(0);
    }

    private GraphCheckpoint() {}
}
