package io.agentscope.quickstart;

import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.UserMessage;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.extensions.model.anthropic.AnthropicChatModel;
import io.agentscope.harness.agent.HarnessAgent;
import java.nio.file.Path;

/**
 * 对比 ReActAgent 与 HarnessAgent。
 *
 * <p>两边用同一模型、同一两轮问题。重点看「关掉实例再建一个」后，第二轮还记不记得第一轮。
 *
 * <pre>
 * export ANTHROPIC_API_KEY=...
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.ModeCompare
 * </pre>
 */
public class ModeCompare {
    private static final String TURN1 = "My name is Alice. I am preparing a tech talk today.";
    private static final String TURN2 = "What is my name? What am I doing today?";

    public static void main(String[] args) {
        Model model = createVenusModel();

        System.out.println("========== 1) ReAct：同一实例连续两轮 ==========");
        System.out.println("期望：记得，因为对话还在当前 Agent 的内存里。");
        runReActSameInstance(model);

        System.out.println();
        System.out.println("========== 2) ReAct：每轮新建实例 ==========");
        System.out.println("期望：第二轮通常不记得。裸 ReAct 默认不做跨实例会话恢复。");
        runReActNewInstanceEachTurn(model);

        System.out.println();
        System.out.println("========== 3) Harness：每轮新建实例 ==========");
        System.out.println("期望：记得。相同 userId+sessionId 会从 journal/workspace 恢复。");
        runHarnessNewInstanceEachTurn(model);
    }

    /** 同一 ReActAgent 连续 call 两次：内存里有历史。 */
    private static void runReActSameInstance(Model model) {
        RuntimeContext ctx = ctx("react-same");
        try (ReActAgent agent = ReActAgent.builder()
                .name("react-same")
                .agentId("react-same")
                .sysPrompt("You are a note-taking assistant. Reply in Chinese, briefly.")
                .model(model)
                .journalEnabled(false)
                .build()) {
            agent.call(TURN1, ctx).block();
            Msg reply = agent.call(TURN2, ctx).block();
            printReply("ReAct same-instance", reply);
        }
    }

    /** 每轮 build 新的 ReActAgent：关掉 journal 后，新实例看不到上一轮。 */
    private static void runReActNewInstanceEachTurn(Model model) {
        RuntimeContext ctx = ctx("react-fresh");
        ReActAgent.Builder builder = ReActAgent.builder()
                .name("react-fresh")
                .agentId("react-fresh")
                .sysPrompt("You are a note-taking assistant. Reply in Chinese, briefly.")
                .model(model)
                .journalEnabled(false);

        try (ReActAgent agent = builder.build()) {
            agent.call(TURN1, ctx).block();
        }
        try (ReActAgent agent = builder.build()) {
            Msg reply = agent.call(TURN2, ctx).block();
            printReply("ReAct new-instance", reply);
        }
    }

    /** 每轮 build 新的 HarnessAgent：同一会话身份会恢复历史。 */
    private static void runHarnessNewInstanceEachTurn(Model model) {
        RuntimeContext ctx = ctx("harness-fresh");
        HarnessAgent.Builder builder = HarnessAgent.builder()
                .name("harness-fresh")
                .agentId("harness-fresh")
                .sysPrompt("You are a note-taking assistant. Reply in Chinese, briefly.")
                .model(model)
                .workspace(Path.of(".agentscope/workspace-compare"));

        try (HarnessAgent agent = builder.build()) {
            agent.call(new UserMessage(TURN1), ctx).block();
        }
        // 等上一个实例把 journal writer 租约释放干净
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try (HarnessAgent agent = builder.build()) {
            Msg reply = agent.call(new UserMessage(TURN2), ctx).block();
            printReply("Harness new-instance", reply);
        }
    }

    private static RuntimeContext ctx(String sessionId) {
        return RuntimeContext.builder().userId("alice").sessionId(sessionId).build();
    }

    private static void printReply(String label, Msg reply) {
        String text = reply == null ? "<null>" : reply.getTextContent();
        System.out.println("[" + label + "] " + text);
    }

    private static Model createVenusModel() {
        String apiKey = System.getenv("ANTHROPIC_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("请先设置环境变量 ANTHROPIC_API_KEY。");
            System.err.println("  export ANTHROPIC_API_KEY=your_api_key");
            System.err.println("  mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.ModeCompare");
            System.exit(1);
        }
        String modelName = System.getenv("ANTHROPIC_MODEL");
        if (modelName == null || modelName.isBlank()) {
            modelName = "GLM-5.3-Flash";
        }
        return AnthropicChatModel.builder()
                .apiKey(apiKey)
                .baseUrl("https://aigateway.venusgroup.com.cn/ai/zhipu/anthropic/v1/")
                .modelName(modelName)
                .stream(true)
                .defaultOptions(GenerateOptions.builder()
                        .additionalHeader("anthropic-version", "2023-06-01")
                        .build())
                .build();
    }
}
