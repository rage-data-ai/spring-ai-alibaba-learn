package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.flow.agent.LlmRoutingAgent;
import com.alibaba.cloud.ai.graph.agent.flow.node.RoutingMergeNode;
import com.alibaba.cloud.ai.graph.agent.flow.node.RoutingNode;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;

import java.util.List;

/**
 * M1 — {@link LlmRoutingAgent}：LLM 看问题选专家（可一人或多并行），再 merge。
 *
 * <p>对照 W3：W3 是规则/关键词分边；本课路由由模型决定。
 *
 * <pre>
 * 问题 → router(LLM) ─┬→ java_expert ──┐
 *                     └→ python_expert ─┴→ merge → 答案
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.RoutingDemo
 * </pre>
 */
public final class RoutingDemo {
    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== M1 RoutingDemo ===");
        System.out.println("流程: 问题 → LLM 路由 → 专家 → merge");
        System.out.println();

        ChatModel chatModel = LearnChatModels.create();

        ReactAgent javaExpert = ReactAgent.builder()
                .name("java_expert")
                .description("回答 Java / JVM / 并发集合等问题")
                .model(chatModel)
                .instruction("你是 Java 专家。用一两句中文回答，务必提到 Java。问题：{java_expert_input}")
                .outputKey("java_out")
                .build();

        ReactAgent pythonExpert = ReactAgent.builder()
                .name("python_expert")
                .description("回答 Python / 列表元组 / GIL 等问题")
                .model(chatModel)
                .instruction("你是 Python 专家。用一两句中文回答，务必提到 Python。问题：{python_expert_input}")
                .outputKey("python_out")
                .build();

        LlmRoutingAgent router = LlmRoutingAgent.builder()
                .name("router")
                .description("按问题领域路由到 Java 或 Python 专家")
                .model(chatModel)
                .fallbackAgent("java_expert")
                .subAgents(List.of(javaExpert, pythonExpert))
                .build();

        runOnce(router, "Java 里 HashMap 和 ConcurrentHashMap 差在哪？");
        System.out.println();
        runOnce(router, "Python 列表和元组有什么区别？");

        System.out.println();
        System.out.println("M1 OK — 对照 W3：路由从规则换成 LLM；Pipeline 糖是 LlmRoutingAgent。");
        System.out.println("下一课：M2 HandoffsDemo。");
        System.exit(0);
    }

    private static void runOnce(LlmRoutingAgent router, String question) throws GraphRunnerException {
        System.out.println("---");
        System.out.println("Q: " + question);

        OverAllState state = router.invoke(question)
                .orElseThrow(() -> new IllegalStateException("empty state"));

        Object selected = state.value(RoutingNode.selectionKey(router.name())).orElse(List.of());
        System.out.println("路由: " + selected);
        Object answer = state.value(RoutingMergeNode.DEFAULT_MERGED_OUTPUT_KEY).orElse("");
        String answerText = answer instanceof AssistantMessage am ? am.getText() : String.valueOf(answer);
        System.out.println("答案: " + oneLine(answerText));
    }

    private static String oneLine(String t) {
        if (t == null) {
            return "";
        }
        return t.replace('\n', ' ').trim();
    }

    private RoutingDemo() {}
}
