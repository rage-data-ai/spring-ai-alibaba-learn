package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.agent.agentscope.AgentScopeAgent;
import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.AppendStrategy;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.model.OpenAIChatModel;
import org.springframework.ai.chat.messages.AssistantMessage;

import java.util.HashMap;
import java.util.Map;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;

/**
 * B0 — AgentScopeAgent 桥接：把 AgentScope {@link ReActAgent} 包成 SAA {@link AgentScopeAgent}，
 * 既能 {@code call}，也能 {@code asNode()} 挂进 {@link StateGraph}。
 *
 * <p>桥的是 AgentScope {@code ReActAgent}（本模块传递的 agentscope-core 1.0.9），
 * 与 {@code harness-learn} 的 HarnessAgent 2.1 beta 分开。
 *
 * <pre>
 * ReActAgent.Builder
 *   → AgentScopeAgent.fromBuilder(...)
 *   → call(...)
 *   → START → scope_tutor → END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.AsBridgeDemo
 * </pre>
 */
public final class AsBridgeDemo {
    static final String AGENT = "scope_tutor";

    public static void main(String[] args) throws Exception {
        System.out.println("=== B0 AsBridgeDemo ===");
        System.out.println("流程: ReActAgent.Builder → AgentScopeAgent.fromBuilder → call / asNode");
        System.out.println();

        String apiKey = LearnChatModels.env("OPENAI_API_KEY");
        if (apiKey == null) {
            System.err.println("B0 需要 .env 里的 OPENAI_API_KEY / OPENAI_BASE_URL / OPENAI_MODEL。");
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
        System.out.println("[scope] AgentScope OpenAI 兼容 → " + modelName + " @ " + baseUrl);
        System.out.println("[scope] ReActAgent jar: " + ReActAgent.class.getProtectionDomain()
                .getCodeSource().getLocation());
        System.out.println();

        // AgentScope 自己的 ChatModel，和 LearnChatModels.create() 返回的 Spring AI ChatModel 不是同一个类型。
        OpenAIChatModel scopeModel = OpenAIChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .baseUrl(baseUrl)
                .stream(false)
                .build();

        ReActAgent.Builder scopeBuilder = ReActAgent.builder()
                .name(AGENT)
                .sysPrompt("""
                        你是本仓库的课程助教。用一两句中文回答。
                        本课主题是 AgentScopeAgent：把 AgentScope 的 ReActAgent 接到 Spring AI Alibaba 的 StateGraph。
                        """)
                .model(scopeModel);

        AgentScopeAgent bridge = AgentScopeAgent.fromBuilder(scopeBuilder)
                .name(AGENT)
                .description("把 AgentScope ReActAgent 接到 SAA")
                .instruction("用户说：{input}")
                .outputKey("answer")
                .build();

        System.out.println("[call] AgentScopeAgent.call");
        AssistantMessage callReply = bridge.call("用一句话说明 AgentScopeAgent 在本课做什么？");
        System.out.println("[call] " + callReply.getText());
        System.out.println();

        CompiledGraph graph = new StateGraph("as-bridge", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("input", new ReplaceStrategy());
            keys.put("answer", new ReplaceStrategy());
            keys.put("messages", new AppendStrategy());
            return keys;
        })
                .addNode(AGENT, bridge.asNode())
                .addEdge(START, AGENT)
                .addEdge(AGENT, END)
                .compile();

        System.out.println("[graph] START → " + AGENT + " → END");
        OverAllState result = graph.invoke(Map.of("input", "挂进 StateGraph 之后，编排层还认不认这是普通节点？"))
                .orElseThrow(() -> new IllegalStateException("empty state"));
        Object graphValue = result.value("answer").orElse("");
        String graphText;
        if (graphValue instanceof AssistantMessage message) {
            graphText = message.getText();
        } else {
            graphText = graphValue == null ? "" : graphValue.toString();
        }
        System.out.println("[graph] " + graphText);
        System.out.println();
        System.out.println("B0 OK — AgentScope ReActAgent 经 AgentScopeAgent 桥接后，既能 call，也能当图节点。");
        System.out.println("下一课：B1 AsBridgeToolDemo（桥接 + Toolkit）。");
        System.exit(0);
    }

    private AsBridgeDemo() {}
}
