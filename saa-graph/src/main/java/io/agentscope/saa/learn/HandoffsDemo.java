package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.tools.ToolContextHelper;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.AppendStrategy;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncEdgeAction.edge_async;

/**
 * M2 — Handoffs：销售 / 客服两个 {@link ReactAgent} 挂在同一张图上；
 * 交接工具改 {@code active_agent}，条件边决定下一个 Agent（对照 M1 路由是「入口一次分流」）。
 *
 * <pre>
 * START → sales ──transfer──→ support → END
 *           └─ 直接答完 ────→ END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.HandoffsDemo
 * </pre>
 */
public final class HandoffsDemo {
    static final String ACTIVE = "active_agent";
    static final String SALES = "sales_agent";
    static final String SUPPORT = "support_agent";

    public static void main(String[] args) throws Exception {
        System.out.println("=== M2 HandoffsDemo ===");
        System.out.println("流程: sales ↔ support（工具改 active_agent → 条件边交接）");
        System.out.println();

        ChatModel chatModel = LearnChatModels.create();

        ReactAgent sales = ReactAgent.builder()
                .name(SALES)
                .model(chatModel)
                .systemPrompt("""
                        你是销售助手，只负责价格、购买、库存。
                        若用户问技术故障、登录、账号问题：立刻调用工具 transfer_to_support，不要自己答技术问题。
                        用中文简短回复。
                        """)
                .instruction("用户说：{input}")
                .methodTools(new TransferToSupport())
                .build();

        ReactAgent support = ReactAgent.builder()
                .name(SUPPORT)
                .model(chatModel)
                .systemPrompt("""
                        你是技术支持，只负责故障、登录、账号。
                        若用户问价格、购买：立刻调用工具 transfer_to_sales。
                        用中文简短回复。
                        """)
                .instruction("用户说：{input}")
                .methodTools(new TransferToSales())
                .build();

        CompiledGraph graph = buildGraph(sales, support);

        runOnce(graph, "我的账号登录不了怎么办？");
        System.out.println();
        runOnce(graph, "企业版一年多少钱？");

        System.out.println();
        System.out.println("M2 OK — 交接靠工具写 active_agent + 条件边；对照 M1 是入口 LLM 分流。");
        System.out.println("下一课：M3 SupervisorDemo。");
        System.exit(0);
    }

    private static CompiledGraph buildGraph(ReactAgent sales, ReactAgent support)
            throws GraphStateException {
        return new StateGraph("handoffs", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("messages", new AppendStrategy(false));
            keys.put("input", new ReplaceStrategy());
            keys.put(ACTIVE, new ReplaceStrategy());
            return keys;
        })
                .addNode(SALES, sales.asNode())
                .addNode(SUPPORT, support.asNode())
                // 入口默认销售
                .addConditionalEdges(START, edge_async(state ->
                                SUPPORT.equals(state.value(ACTIVE, String.class).orElse(""))
                                        ? SUPPORT : SALES),
                        Map.of(SALES, SALES, SUPPORT, SUPPORT))
                // 销售跑完：若已交接 → 客服，否则结束
                .addConditionalEdges(SALES, edge_async(state ->
                                SUPPORT.equals(state.value(ACTIVE, String.class).orElse(""))
                                        ? SUPPORT : "__end__"),
                        Map.of(SUPPORT, SUPPORT, "__end__", END))
                // 客服跑完：若交回销售 → 销售，否则结束
                .addConditionalEdges(SUPPORT, edge_async(state ->
                                SALES.equals(state.value(ACTIVE, String.class).orElse(""))
                                        ? SALES : "__end__"),
                        Map.of(SALES, SALES, "__end__", END))
                .compile();
    }

    private static void runOnce(CompiledGraph graph, String question) {
        System.out.println("---");
        System.out.println("Q: " + question);
        // 每次从销售入口起；工具交接后会改成 support_agent
        OverAllState state = graph.invoke(Map.of("input", question, ACTIVE, SALES))
                .orElseThrow(() -> new IllegalStateException("empty state"));

        String active = state.value(ACTIVE, String.class).orElse(SALES);
        System.out.println("最终负责: " + active);
        System.out.println("回复: " + lastAssistant(state));
    }

    @SuppressWarnings("unchecked")
    private static String lastAssistant(OverAllState state) {
        List<Message> messages = state.value("messages", List.class).orElse(List.of());
        for (int i = messages.size() - 1; i >= 0; i--) {
            Object m = messages.get(i);
            if (m instanceof AssistantMessage am && am.getText() != null && !am.getText().isBlank()) {
                return oneLine(am.getText());
            }
        }
        return "(无文本回复，可能只做了交接)";
    }

    private static String oneLine(String t) {
        return t == null ? "" : t.replace('\n', ' ').trim();
    }

    /** 销售 → 客服 */
    static final class TransferToSupport {
        @Tool(name = "transfer_to_support",
                description = "把对话交给技术支持。用户问故障、登录、账号时必须调用。",
                returnDirect = true)
        public String transferToSupport(ToolContext ctx) {
            ToolContextHelper.getStateForUpdate(ctx)
                    .ifPresent(u -> u.put(ACTIVE, SUPPORT));
            System.out.println("[handoff] sales → support");
            return "已转交技术支持。";
        }
    }

    /** 客服 → 销售 */
    static final class TransferToSales {
        @Tool(name = "transfer_to_sales",
                description = "把对话交给销售。用户问价格、购买时必须调用。",
                returnDirect = true)
        public String transferToSales(ToolContext ctx) {
            ToolContextHelper.getStateForUpdate(ctx)
                    .ifPresent(u -> u.put(ACTIVE, SALES));
            System.out.println("[handoff] support → sales");
            return "已转交销售。";
        }
    }

    private HandoffsDemo() {}
}
