package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.agent.agentscope.AgentScopeAgent;
import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.state.strategy.AppendStrategy;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.model.OpenAIChatModel;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import io.agentscope.core.tool.Toolkit;
import org.springframework.ai.chat.messages.AssistantMessage;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;

/**
 * B1 — 桥接节点 + AgentScope Toolkit：工具挂在 {@link ReActAgent.Builder#toolkit}，
 * 再经 {@link AgentScopeAgent} 进图。图节点本身不直接调工具。
 *
 * <p>本模块同时有 Spring AI 2.1（victools 5）和 agentscope-core 1.0.9（victools 4.38）。
 * {@code @Tool} 自动生成参数 Schema 会踩 {@code SchemaGenerator.generateSchema} 签名冲突，
 * 所以本课用 {@link AgentTool} 手写参数 Schema，再 {@code registerAgentTool}。
 *
 * <pre>
 * Toolkit.registerAgentTool → ReActAgent.Builder.toolkit
 *   → AgentScopeAgent.fromBuilder → START → scope_tools → END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.AsBridgeToolDemo
 * </pre>
 */
public final class AsBridgeToolDemo {
    static final String AGENT = "scope_tools";

    public static void main(String[] args) throws Exception {
        System.out.println("=== B1 AsBridgeToolDemo ===");
        System.out.println("流程: Toolkit → ReActAgent.Builder → AgentScopeAgent → 图节点");
        System.out.println();

        String apiKey = LearnChatModels.env("OPENAI_API_KEY");
        if (apiKey == null) {
            System.err.println("B1 需要 .env 里的 OPENAI_API_KEY / OPENAI_BASE_URL / OPENAI_MODEL。");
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

        CourseLookupTool tool = new CourseLookupTool();
        Toolkit toolkit = new Toolkit();
        toolkit.registerAgentTool(tool);
        System.out.println("[toolkit] " + toolkit.getToolNames());
        System.out.println();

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
                        凡是问某一课学什么，必须先调用 lookup_course，再根据工具返回作答。
                        """)
                .model(scopeModel)
                .toolkit(toolkit);

        AgentScopeAgent bridge = AgentScopeAgent.fromBuilder(scopeBuilder)
                .name(AGENT)
                .description("带 Toolkit 的 AgentScope 课程助教")
                .instruction("用户说：{input}")
                .outputKey("answer")
                .build();

        System.out.println("[call] AgentScopeAgent.call");
        AssistantMessage callReply = bridge.call("B0 学的是什么？先查课程表再回答。");
        System.out.println("[call] " + callReply.getText());
        System.out.println();

        CompiledGraph graph = new StateGraph("as-bridge-tool", () -> {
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
        OverAllState result = graph.invoke(Map.of("input", "B1 这课给桥接节点加了什么？先查课程表再回答。"))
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

        if (tool.hits.get() < 2) {
            throw new IllegalStateException("期望 call 与 graph 都调用 lookup_course，实际次数=" + tool.hits.get());
        }
        System.out.println("B1 OK — 工具在 AgentScope Toolkit 里，桥接节点调用时由内部 ReActAgent 执行。");
        System.out.println("下一课：B2 AsMixedAgents（同一张图混挂 SAA ReactAgent + AgentScopeAgent）。");
        System.exit(0);
    }

    /**
     * 手写 Schema 的 AgentScope 工具。参数 Map 直接交给模型，绕开 victools 自动生成。
     */
    public static final class CourseLookupTool implements AgentTool {
        final AtomicInteger hits = new AtomicInteger();

        @Override
        public String getName() {
            return "lookup_course";
        }

        @Override
        public String getDescription() {
            return "按课名查询本仓库课程说明。回答某一课学什么之前必须先调用。";
        }

        @Override
        public Map<String, Object> getParameters() {
            return Map.of(
                    "type", "object",
                    "properties", Map.of(
                            "name", Map.of(
                                    "type", "string",
                                    "description", "课名，例如 B0、B1")),
                    "required", List.of("name"));
        }

        @Override
        public Mono<ToolResultBlock> callAsync(ToolCallParam param) {
            hits.incrementAndGet();
            Object raw = param.getInput() == null ? null : param.getInput().get("name");
            String name = raw == null ? "" : raw.toString();
            String key = name.trim().toUpperCase();
            System.out.println("[tool] lookup_course name=" + key);
            String text = switch (key) {
                case "B0" -> "B0 把 AgentScope ReActAgent 经 AgentScopeAgent 接到 SAA 图上，可 call，也可 asNode。";
                case "B1" -> "B1 给桥接节点加上 AgentScope Toolkit；工具由内部 ReActAgent 调用。";
                default -> "课程表没有「" + name + "」。已知课名：B0、B1。";
            };
            return Mono.just(ToolResultBlock.text(text));
        }
    }

    private AsBridgeToolDemo() {}
}
