package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.LoopAgent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.loop.LoopMode;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;

import java.util.List;

/**
 * P3 — {@link LoopAgent}：同一子 Agent 按策略循环（本课固定 2 次）。
 *
 * <pre>
 * LoopAgent (count=2)
 *   └─ refiner  (每轮改一句，outputKey=text)
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.LoopPipeline
 * </pre>
 */
public final class LoopPipeline {
    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== P3 LoopPipeline ===");

        ChatModel chatModel = LearnChatModels.create();

        ReactAgent refiner = ReactAgent.builder()
                .name("refiner")
                .model(chatModel)
                .instruction("你是改写助手。把句子改得更简洁，只输出改写后的一句话，不要解释。内容：{input}")
                .outputKey("text")
                .build();

        LoopAgent loop = LoopAgent.builder()
                .name("loop_pipeline")
                .description("固定循环 2 次润色")
                .subAgent(refiner)
                .loopStrategy(LoopMode.count(2))
                .build();

        OverAllState state = loop.invoke("StateGraph 用节点和边编排有状态工作流，适合做复杂的大模型应用流程。")
                .orElseThrow(() -> new IllegalStateException("empty state"));

        System.out.println("各轮助手回复:");
        printAssistantRounds(state);
        Object textValue = state.value("text").orElse(null);
        String text;
        if (textValue instanceof AssistantMessage am) {
            String t = am.getText();
            text = (t == null || t.isBlank()) ? "(空)" : t;
        } else {
            text = textValue == null ? "(null)" : String.valueOf(textValue);
        }
        System.out.println("outputKey text = " + text);
        System.out.println();
        System.out.println("P3 OK — LoopMode.count(n)；也可用 condition / array。");
        System.out.println("下一课：阶段 5 R1 GraphCheckpoint，或说「继续」。");
        System.exit(0);
    }

    @SuppressWarnings("unchecked")
    private static void printAssistantRounds(OverAllState state) {
        List<Message> messages = state.value("messages", List.class).orElse(List.of());
        int round = 0;
        for (Object m : messages) {
            if (m instanceof AssistantMessage am) {
                round++;
                String t = am.getText();
                System.out.println("  #" + round + " " + ((t == null || t.isBlank()) ? "(空)" : t));
            }
        }
        if (round == 0) {
            System.out.println("  (无助手消息)");
        }
    }

    private LoopPipeline() {}
}
