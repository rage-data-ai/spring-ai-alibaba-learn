package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.action.InterruptionMetadata;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.hook.hip.HumanInTheLoopHook;
import com.alibaba.cloud.ai.graph.agent.hook.hip.ToolConfig;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.springframework.ai.chat.model.ChatModel;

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
                        你是笔记助手。用户要删笔记时必须调用 wipeAllNotes。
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
        Optional<NodeOutput> first = agent.invokeAndGetOutput("请删掉全部笔记。", config);

        if (first.isEmpty() || !(first.get() instanceof InterruptionMetadata interruption)) {
            System.err.println("未中断。实际输出: " + first.orElse(null));
            System.err.println("笔记仍为: " + notes.snapshot());
            System.exit(1);
            return;
        }

        System.out.println("已中断，待确认工具:");
        interruption.toolFeedbacks().forEach(tf ->
                System.out.println("  - " + tf.getName() + " args=" + tf.getArguments()));

        InterruptionMetadata.ToolFeedback.FeedbackResult decision = reject
                ? InterruptionMetadata.ToolFeedback.FeedbackResult.REJECTED
                : InterruptionMetadata.ToolFeedback.FeedbackResult.APPROVED;
        System.out.println();
        System.out.println("2) 模拟人工决策: " + decision
                + "（真实场景用控制台/UI；本课默认批准，-Dhitl.reject=true 可拒绝）");

        InterruptionMetadata.Builder feedbackBuilder = InterruptionMetadata.builder()
                .nodeId(interruption.node())
                .state(interruption.state());
        interruption.toolFeedbacks().forEach(tf -> feedbackBuilder.addToolFeedback(
                InterruptionMetadata.ToolFeedback.builder(tf).result(decision).build()));

        RunnableConfig resume = RunnableConfig.builder()
                .threadId(threadId)
                .addHumanFeedback(feedbackBuilder.build())
                .build();

        System.out.println();
        System.out.println("3) 同一 threadId 恢复执行…");
        Optional<NodeOutput> done = agent.invokeAndGetOutput("", resume);
        System.out.println("resume output = " + done.map(Object::toString).orElse("(empty)"));
        System.out.println("最终笔记: " + notes.snapshot());
        System.out.println();
        System.out.println("S2 OK — listNotes 免审；wipeAllNotes 需 HITL；批准后才真正执行。");
        System.out.println("下一课：W1 GraphSequential。");
        System.exit(0);
    }

    private ReactToolHitl() {}
}
