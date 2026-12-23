package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.SequentialAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;

import java.util.List;

/**
 * P1 — {@link SequentialAgent}：W1 串行拓扑的糖（子 Agent 用 SAA {@link ReactAgent}）。
 *
 * <pre>
 * SequentialAgent
 *   ├─ writer  → outputKey=draft
 *   └─ polisher → 读 {draft} → outputKey=final
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.SeqPipeline
 * </pre>
 */
public final class SeqPipeline {
    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== P1 SeqPipeline ===");

        ChatModel chatModel = LearnChatModels.create();

        // OpenAI 兼容（方舟）下可用 instruction 模板；{input}/{draft} 从 state 取值
        ReactAgent writer = ReactAgent.builder()
                .name("writer")
                .model(chatModel)
                .instruction("你是写作者。围绕主题写一句中文草稿，不要解释。主题：{input}")
                .outputKey("draft")
                .build();

        ReactAgent polisher = ReactAgent.builder()
                .name("polisher")
                .model(chatModel)
                .instruction("你是润色编辑。把草稿改得更通顺，只输出改写后的一句话。\n草稿：{draft}")
                .outputKey("final")
                .build();

        SequentialAgent pipeline = SequentialAgent.builder()
                .name("seq_pipeline")
                .description("先写草稿再润色")
                .subAgents(List.of(writer, polisher))
                .build();

        OverAllState state = pipeline.invoke("用一句话介绍 StateGraph")
                .orElseThrow(() -> new IllegalStateException("empty state"));

        Object draftValue = state.value("draft").orElse(null);
        Object finalValue = state.value("final").orElse(null);
        System.out.println("draft = " + (draftValue instanceof AssistantMessage am ? am.getText() : String.valueOf(draftValue)));
        System.out.println("final = " + (finalValue instanceof AssistantMessage am ? am.getText() : String.valueOf(finalValue)));
        System.out.println();
        System.out.println("P1 OK — 对照 W1：拓扑相同，SequentialAgent 省掉手写边。");
        System.out.println("下一课：P2 ParPipeline（ParallelAgent）。");
        System.exit(0);
    }

    private SeqPipeline() {}
}
