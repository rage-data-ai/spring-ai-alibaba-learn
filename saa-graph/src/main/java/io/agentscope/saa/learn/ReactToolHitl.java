package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.action.InterruptionMetadata;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.hook.hip.HumanInTheLoopHook;
import com.alibaba.cloud.ai.graph.agent.hook.hip.ToolConfig;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;

import java.util.List;
import java.util.Optional;

/**
 * S2 — ReactAgent 工具 + 人机确认（HITL）。
 *
 * <p>{@code listNotes} 直接执行；{@code wipeAllNotes} 经 {@link HumanInTheLoopHook} 中断，
 * 人工反馈后再用同一 {@code threadId} 恢复。对照 Harness {@code PermissionDemo}。
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.ReactToolHitl
 * # 拒绝删除：-Dhitl.reject=true
 * </pre>
 */
public final class ReactToolHitl {
    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== S2 ReactToolHitl ===");

        boolean reject = Boolean.parseBoolean(System.getProperty("hitl.reject", "false"));

        DemoTools notes = new DemoTools();
        notes.seed("重要笔记", "请勿误删");
        notes.seed("学习笔记", "S2 HITL");
        System.out.println("初始笔记: " + notes.snapshot());

        ChatModel chatModel = LearnChatModels.create();
        MemorySaver saver = new MemorySaver();

        HumanInTheLoopHook hitl = HumanInTheLoopHook.builder()
                .approvalOn(
                        "wipeAllNotes",
                        ToolConfig.builder().description("删除全部笔记，需人工批准").build())
                .build();

        ReactAgent agent = ReactAgent.builder()
                .name("hitl_notes")
                .model(chatModel)
                .instruction("""
                        你是笔记助手。
                        用户要求删除笔记时：立刻调用工具 wipeAllNotes，不要用文字再问用户确认。
                        审批由系统拦截，不是你的职责。
                        用中文简短回答。
                        """)
                .methodTools(notes)
                .hooks(hitl)
                .saver(saver)
                .build();

        String threadId = "s2-hitl";
        RunnableConfig config = RunnableConfig.builder().threadId(threadId).build();

        System.out.println();
        System.out.println("1) 调用 Agent，期望在 wipeAllNotes 处中断…");
        Optional<NodeOutput> first = agent.invokeAndGetOutput(
                "请立刻调用 wipeAllNotes 删除全部笔记，不要先问我。", config);

        if (first.isEmpty() || !(first.get() instanceof InterruptionMetadata interruption)) {
            System.err.println("未中断:");
            printTrace(first.orElse(null));
            System.exit(1);
            return;
        }

        System.out.println("中断前:");
        printTrace(interruption);
        System.out.println("待确认: "
                + interruption.toolFeedbacks().stream()
                        .map(InterruptionMetadata.ToolFeedback::getName)
                        .toList());

        InterruptionMetadata feedback = reject
                ? rejectAll(interruption, "用户拒绝删除")
                : approveAll(interruption);
        System.out.println();
        System.out.println("2) 决策: " + (reject ? "REJECTED" : "APPROVED")
                + "（-Dhitl.reject=true 可拒绝）");

        System.out.println();
        System.out.println("3) 恢复后:");
        Optional<NodeOutput> done = agent.invokeAndGetOutput("", resumeWith(config, feedback));
        printTrace(done.orElse(null));
        System.out.println("笔记: " + notes.snapshot());
        System.out.println();
        System.out.println("S2 OK。下一课：W1 GraphSequential。");
        System.exit(0);
    }

    /** 官方示例同款：把中断里每条工具调用都标成 APPROVED。 */
    private static InterruptionMetadata approveAll(InterruptionMetadata interruption) {
        InterruptionMetadata.Builder builder = InterruptionMetadata.builder(interruption);
        interruption.toolFeedbacks().forEach(tf -> builder.addToolFeedback(
                InterruptionMetadata.ToolFeedback.builder(tf)
                        .result(InterruptionMetadata.ToolFeedback.FeedbackResult.APPROVED)
                        .build()));
        return builder.build();
    }

    /** 官方示例同款：全部 REJECTED，并写入拒绝原因。 */
    private static InterruptionMetadata rejectAll(InterruptionMetadata interruption, String reason) {
        InterruptionMetadata.Builder builder = InterruptionMetadata.builder(interruption);
        interruption.toolFeedbacks().forEach(tf -> builder.addToolFeedback(
                InterruptionMetadata.ToolFeedback.builder(tf)
                        .result(InterruptionMetadata.ToolFeedback.FeedbackResult.REJECTED)
                        .description(reason)
                        .build()));
        return builder.build();
    }

    /** 官方示例同款：沿用原 config（含 threadId），挂上人工反馈。 */
    private static RunnableConfig resumeWith(RunnableConfig thread, InterruptionMetadata feedback) {
        return RunnableConfig.builder(thread).addHumanFeedback(feedback).build();
    }

    /** 只打关键步骤：用户话 / 调工具 / 工具结果 / 最终回复（跳过 instruction）。 */
    @SuppressWarnings("unchecked")
    private static void printTrace(NodeOutput output) {
        if (output == null || output.state() == null) {
            System.out.println("  (空)");
            return;
        }
        List<Message> messages = output.state().value("messages", List.class).orElse(List.of());
        for (Object raw : messages) {
            if (raw instanceof UserMessage um) {
                String t = um.getText();
                if (t != null && t.contains("你是笔记助手")) {
                    continue; // 跳过 system instruction
                }
                System.out.println("  用户: " + oneLine(t));
            } else if (raw instanceof AssistantMessage am) {
                if (am.hasToolCalls()) {
                    System.out.println("  模型→工具: "
                            + am.getToolCalls().stream().map(AssistantMessage.ToolCall::name).toList());
                }
                if (am.getText() != null && !am.getText().isBlank()) {
                    System.out.println("  模型: " + oneLine(am.getText()));
                }
            } else if (raw instanceof ToolResponseMessage tr) {
                tr.getResponses().forEach(r ->
                        System.out.println("  工具: " + r.name() + " → " + oneLine(r.responseData())));
            } else if (raw instanceof Message m) {
                String t = m.getText();
                if (t != null && t.contains("你是笔记助手")) {
                    continue;
                }
            }
        }
    }

    private static String oneLine(String t) {
        if (t == null) {
            return "";
        }
        return t.replace('\n', ' ').trim();
    }

    private ReactToolHitl() {}
}
