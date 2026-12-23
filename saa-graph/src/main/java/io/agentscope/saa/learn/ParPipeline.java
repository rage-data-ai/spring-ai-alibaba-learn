package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.ParallelAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;

import java.util.List;

/**
 * P2 — {@link ParallelAgent}：同一输入扇出给多个子 Agent，再合并结果。
 *
 * <pre>
 *              ┌─ pros → outputKey=pros
 * input ───────┤
 *              └─ cons → outputKey=cons
 *                    ↓ merge → merged
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.ParPipeline
 * </pre>
 */
public final class ParPipeline {
    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== P2 ParPipeline ===");

        ChatModel chatModel = LearnChatModels.create();

        ReactAgent pros = ReactAgent.builder()
                .name("pros")
                .model(chatModel)
                .instruction("只写优点，一两句中文，不要写缺点。主题：{input}")
                .outputKey("pros")
                .build();

        ReactAgent cons = ReactAgent.builder()
                .name("cons")
                .model(chatModel)
                .instruction("只写缺点/风险，一两句中文，不要写优点。主题：{input}")
                .outputKey("cons")
                .build();

        ParallelAgent pipeline = ParallelAgent.builder()
                .name("par_pipeline")
                .description("并行写优缺点")
                .mergeOutputKey("merged")
                .mergeStrategy(new ParallelAgent.DefaultMergeStrategy())
                .subAgents(List.of(pros, cons))
                .build();

        OverAllState state = pipeline.invoke("微服务架构")
                .orElseThrow(() -> new IllegalStateException("empty state"));

        Object prosValue = state.value("pros").orElse(null);
        Object consValue = state.value("cons").orElse(null);
        System.out.println("pros = " + (prosValue instanceof AssistantMessage am ? am.getText() : String.valueOf(prosValue)));
        System.out.println("cons = " + (consValue instanceof AssistantMessage am ? am.getText() : String.valueOf(consValue)));
        Object merged = state.value("merged").orElse(null);
        if (merged instanceof java.util.Map<?, ?> map) {
            System.out.println("merged.keys = " + map.keySet());
        } else {
            System.out.println("merged = " + merged);
        }
        System.out.println();
        System.out.println("P2 OK — 对照 P1：并行扇出，各 outputKey 互不覆盖。");
        System.out.println("下一课：P3 LoopPipeline（LoopAgent）。");
        System.exit(0);
    }

    private ParPipeline() {}
}
