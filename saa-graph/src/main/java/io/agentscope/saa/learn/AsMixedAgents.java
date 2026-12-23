package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.agent.agentscope.AgentScopeAgent;
import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.state.strategy.AppendStrategy;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.model.OpenAIChatModel;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;

import java.util.HashMap;
import java.util.Map;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;

/**
 * B2 — 同一张 {@link StateGraph} 混挂 SAA {@link ReactAgent} 与 {@link AgentScopeAgent}。
 *
 * <p>图只认 {@code asNode()}。SAA 节点用 Spring AI {@link ChatModel}；
 * AgentScope 节点用 AgentScope {@link OpenAIChatModel}。两边读同一套 {@code OPENAI_*}，
 * 靠 state 键把草稿交给下一节点。
 *
 * <pre>
 * START → saa_tutor → scope_reviewer → END
 *            ↓ draft         ↓ review
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.AsMixedAgents
 * </pre>
 */
public final class AsMixedAgents {
    static final String SAA = "saa_tutor";
    static final String SCOPE = "scope_reviewer";

    public static void main(String[] args) throws Exception {
        System.out.println("=== B2 AsMixedAgents ===");
        System.out.println("流程: START → " + SAA + " (SAA ReactAgent) → " + SCOPE + " (AgentScopeAgent) → END");
        System.out.println();

        String apiKey = LearnChatModels.env("OPENAI_API_KEY");
        if (apiKey == null) {
            System.err.println("B2 需要 .env 里的 OPENAI_API_KEY / OPENAI_BASE_URL / OPENAI_MODEL。");
            System.exit(1);
        }
        String modelName = LearnChatModels.env("OPENAI_MODEL");
        if (modelName == null) {
            modelName = "deepseek-v4-flash-ga-260731";
        }
        String baseUrl = LearnChatModels.env("OPENAI_BASE_URL");
        if (baseUrl == null) {
            baseUrl = "https://ark.cn-beijing.volces.com/api/v3";
        }

        ChatModel saaModel = LearnChatModels.create();
        System.out.println("[saa] Spring AI ChatModel → " + saaModel.getClass().getSimpleName());

        OpenAIChatModel scopeModel = OpenAIChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .baseUrl(baseUrl)
                .stream(false)
                .build();
        System.out.println("[scope] AgentScope OpenAI 兼容 → " + modelName + " @ " + baseUrl);
        System.out.println("[scope] ReActAgent jar: " + ReActAgent.class.getProtectionDomain()
                .getCodeSource().getLocation());
        System.out.println();

        ReactAgent saaTutor = ReactAgent.builder()
                .name(SAA)
                .model(saaModel)
                .instruction("""
                        你是课程讲解员。用一两句中文解释用户的问题，不要提问。
                        问题：{input}
                        """)
                .outputKey("draft")
                .build();

        ReActAgent.Builder scopeBuilder = ReActAgent.builder()
                .name(SCOPE)
                .sysPrompt("""
                        你是课程审稿人。根据草稿判断讲解是否讲清主题，用一两句中文给出审稿意见。
                        不要重复整段草稿。
                        """)
                .model(scopeModel);

        AgentScopeAgent scopeReviewer = AgentScopeAgent.fromBuilder(scopeBuilder)
                .name(SCOPE)
                .description("审阅 SAA 节点写出的草稿")
                .instruction("请审阅下面这段草稿：{draft}")
                .outputKey("review")
                .build();

        CompiledGraph graph = new StateGraph("as-mixed", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("input", new ReplaceStrategy());
            keys.put("draft", new ReplaceStrategy());
            keys.put("review", new ReplaceStrategy());
            keys.put("messages", new AppendStrategy());
            return keys;
        })
                .addNode(SAA, saaTutor.asNode())
                .addNode(SCOPE, scopeReviewer.asNode())
                .addEdge(START, SAA)
                .addEdge(SAA, SCOPE)
                .addEdge(SCOPE, END)
                .compile();

        System.out.println("[graph] START → " + SAA + " → " + SCOPE + " → END");
        OverAllState result = graph.invoke(Map.of("input", "用一句话说明 StateGraph 在多智能体里负责什么？"))
                .orElseThrow(() -> new IllegalStateException("empty state"));

        Object draftValue = result.value("draft").orElse("");
        String draftText;
        if (draftValue instanceof AssistantMessage message) {
            draftText = message.getText();
        } else {
            draftText = draftValue == null ? "" : draftValue.toString();
        }
        Object reviewValue = result.value("review").orElse("");
        String reviewText;
        if (reviewValue instanceof AssistantMessage message) {
            reviewText = message.getText();
        } else {
            reviewText = reviewValue == null ? "" : reviewValue.toString();
        }

        System.out.println("[saa] draft = " + draftText);
        System.out.println("[scope] review = " + reviewText);
        System.out.println();

        if (draftText.isBlank() || reviewText.isBlank()) {
            throw new IllegalStateException("期望 draft 与 review 都有内容");
        }
        System.out.println("B2 OK — 同一张图里，SAA ReactAgent 与 AgentScopeAgent 都是普通节点，靠 state 传草稿。");
        System.out.println("桥接三课完成：B0 接线，B1 加工具，B2 混挂。");
        System.exit(0);
    }

    private AsMixedAgents() {}
}
