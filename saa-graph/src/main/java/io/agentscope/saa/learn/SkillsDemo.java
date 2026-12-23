package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.hook.skills.SkillsAgentHook;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import com.alibaba.cloud.ai.graph.skills.registry.SkillRegistry;
import com.alibaba.cloud.ai.graph.skills.registry.classpath.ClasspathSkillRegistry;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatModel;

import java.util.List;
import java.util.Optional;

/**
 * M5 — Skills：提示里只放技能简介；需要细节时再 {@code read_skill} 加载 {@code SKILL.md}。
 *
 * <p>对照 M4：Subagents 把活派给另一个 Agent；Skills 仍是同一个 Agent，按需加载说明书。
 *
 * <pre>
 * 用户 → sql_assistant（只看见技能 description）
 *          └─ read_skill("sales-analytics" / "inventory-management")
 *        → 按 SKILL.md 写 SQL
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.SkillsDemo
 * </pre>
 */
public final class SkillsDemo {
    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== M5 SkillsDemo ===");
        System.out.println("流程: 用户 → 看技能简介 → read_skill → 写 SQL");
        System.out.println();

        ChatModel chatModel = LearnChatModels.create();

        SkillRegistry registry = ClasspathSkillRegistry.builder()
                .classpathPath("skills")
                .build();

        SkillsAgentHook skillsHook = SkillsAgentHook.builder()
                .skillRegistry(registry)
                .build();

        System.out.println("已加载技能: " + skillsHook.listSkills().stream()
                .map(s -> s.getName())
                .toList());
        System.out.println();

        ReactAgent agent = ReactAgent.builder()
                .name("sql_assistant")
                .model(chatModel)
                .systemPrompt("""
                        你是 SQL 助手。系统提示里只有技能简介，没有表结构。
                        写 SQL 前必须先调用 read_skill，skill 名用 sales-analytics 或 inventory-management。
                        读完技能后只输出一条 SQL，不要解释。
                        """)
                .hooks(skillsHook)
                .build();

        runOnce(agent, "写出：最近完成订单金额超过 1000 的客户姓名。");
        System.out.println();
        runOnce(agent, "写出：库存合计低于补货点、且未停售的商品。");

        System.out.println();
        System.out.println("M5 OK — 简介常驻提示；全文按需 read_skill。");
        System.out.println("下一课：M6 DebateDemo。");
        System.exit(0);
    }

    private static void runOnce(ReactAgent agent, String question) throws GraphRunnerException {
        System.out.println("---");
        System.out.println("Q: " + question);
        Optional<NodeOutput> out = agent.invokeAndGetOutput(question);
        printSkillReads(out.orElse(null));
        System.out.println("回复: " + lastText(out.orElse(null)));
    }

    @SuppressWarnings("unchecked")
    private static void printSkillReads(NodeOutput output) {
        if (output == null || output.state() == null) {
            System.out.println("  (无输出)");
            return;
        }
        List<Message> messages = output.state().value("messages", List.class).orElse(List.of());
        boolean any = false;
        for (Object raw : messages) {
            if (raw instanceof AssistantMessage am && am.hasToolCalls()) {
                for (AssistantMessage.ToolCall call : am.getToolCalls()) {
                    if ("read_skill".equals(call.name())) {
                        any = true;
                        System.out.println("  [read_skill] " + oneLine(call.arguments()));
                    }
                }
            } else if (raw instanceof ToolResponseMessage tr) {
                tr.getResponses().forEach(r -> {
                    if ("read_skill".equals(r.name())) {
                        System.out.println("  [skill] 已加载 " + snippet(r.responseData()));
                    }
                });
            }
        }
        if (!any) {
            System.out.println("  (未调用 read_skill)");
        }
    }

    @SuppressWarnings("unchecked")
    private static String lastText(NodeOutput output) {
        if (output == null || output.state() == null) {
            return "";
        }
        List<Message> messages = output.state().value("messages", List.class).orElse(List.of());
        for (int i = messages.size() - 1; i >= 0; i--) {
            Object m = messages.get(i);
            if (m instanceof AssistantMessage am && am.getText() != null && !am.getText().isBlank()) {
                return oneLine(am.getText());
            }
        }
        return "";
    }

    private static String snippet(String body) {
        if (body == null) {
            return "";
        }
        String t = body.replace('\n', ' ').trim();
        return t.length() > 60 ? t.substring(0, 60) + "…" : t;
    }

    private static String oneLine(String t) {
        return t == null ? "" : t.replace('\n', ' ').trim();
    }

    private SkillsDemo() {}
}
