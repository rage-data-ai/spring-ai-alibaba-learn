package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;

/**
 * S1 — SAA {@link ReactAgent} 最小闭环（无工具、无手写图）。
 *
 * <p>内部仍跑在 Graph Runtime 上；本课只体会 {@code builder → call}。
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.FirstReactAgent
 * </pre>
 */
public final class FirstReactAgent {
    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== S1 FirstReactAgent ===");

        ChatModel chatModel = LearnChatModels.create();

        ReactAgent agent = ReactAgent.builder()
                .name("first_react")
                .model(chatModel)
                .instruction("你是简洁的学习助手。用一两句中文回答。")
                .build();

        AssistantMessage reply = agent.call("用一句话说明 ReactAgent 和手写 StateGraph 节点调 ChatClient 有什么不同？");

        System.out.println("answer = " + reply.getText());
        System.out.println();
        System.out.println("S1 OK — ReactAgent.call 返回 AssistantMessage。");
        System.out.println("下一课：S2 ReactToolHitl（工具 + 权限）。");
        System.exit(0);
    }

    private FirstReactAgent() {}
}
