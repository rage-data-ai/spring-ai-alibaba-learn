package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.extension.interceptor.SubAgentInterceptor;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * M4 — Subagents：主 Agent 用 {@code task} 工具把子任务派给隔离上下文的子 Agent，
 * 只收回简洁结果再汇总。
 *
 * <p>对照 M3：Supervisor 把每个专家暴露成独立工具名；
 * Subagents 只有一个 {@code task}，用 {@code subagent_type} 选人。
 *
 * <pre>
 * 用户 → lead
 *          └─ task(subagent_type=java-notes / python-notes)
 *                └─ 子 Agent 在自己的上下文里查资料 → 短结论
 *        → lead 汇总
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.SubagentsDemo
 * </pre>
 */
public final class SubagentsDemo {
    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== M4 SubagentsDemo ===");
        System.out.println("流程: 用户 → lead → task 派子 Agent → 汇总");
        System.out.println();

        ChatModel chatModel = LearnChatModels.create();

        ReactAgent javaNotes = ReactAgent.builder()
                .name("java-notes")
                .description("查阅 Java 知识点，返回一两句结论")
                .model(chatModel)
                .systemPrompt("""
                        你是 Java 资料员。必须先调用 lookup_java，再根据结果用一两句中文回答。
                        不要编造资料库里没有的细节。
                        """)
                .methodTools(new JavaNotes())
                .build();

        ReactAgent pythonNotes = ReactAgent.builder()
                .name("python-notes")
                .description("查阅 Python 知识点，返回一两句结论")
                .model(chatModel)
                .systemPrompt("""
                        你是 Python 资料员。必须先调用 lookup_python，再根据结果用一两句中文回答。
                        不要编造资料库里没有的细节。
                        """)
                .methodTools(new PythonNotes())
                .build();

        SubAgentInterceptor subagents = SubAgentInterceptor.builder()
                .defaultModel(chatModel)
                .includeGeneralPurpose(false)
                .addSubAgent("java-notes", javaNotes)
                .addSubAgent("python-notes", pythonNotes)
                .systemPrompt("""
                        你有 task 工具，用来把独立子任务交给子 Agent。
                        可用类型只有：java-notes、python-notes。
                        调用时必须同时给出 description（详细任务）和 subagent_type。
                        自己不要直接回答 Java / Python 知识题。
                        """)
                .build();

        ReactAgent lead = ReactAgent.builder()
                .name("lead")
                .model(chatModel)
                .systemPrompt("""
                        你是调研主管。Java 题必须 task 给 java-notes；Python 题必须 task 给 python-notes。
                        两边都问就调两次 task，最后用中文把两边结论汇总给用户。
                        """)
                .interceptors(subagents)
                .build();

        runOnce(lead, "Java 里 HashMap 线程安全吗？");
        System.out.println();
        runOnce(lead, "分别说明 Java HashMap 线程安全和 Python GIL，并对比一句。");

        System.out.println();
        System.out.println("M4 OK — 主 Agent 只看见 task；子 Agent 在隔离上下文里干活。");
        System.out.println("下一课：M5 SkillsDemo。");
        System.exit(0);
    }

    private static void runOnce(ReactAgent lead, String question) throws GraphRunnerException {
        System.out.println("---");
        System.out.println("Q: " + question);
        AssistantMessage reply = lead.call(question);
        System.out.println("回复: " + oneLine(reply.getText()));
    }

    private static String oneLine(String t) {
        return t == null ? "" : t.replace('\n', ' ').trim();
    }

    static final class JavaNotes {
        @Tool(name = "lookup_java", description = "按关键词查 Java 本地资料。")
        public String lookupJava(@ToolParam(description = "关键词，如 HashMap") String topic) {
            System.out.println("  [java-notes] lookup_java ← " + topic);
            String t = topic == null ? "" : topic.toLowerCase();
            if (t.contains("hashmap") || t.contains("hash map") || t.contains("线程")) {
                return "HashMap 非线程安全；多线程共享请用 ConcurrentHashMap。";
            }
            return "资料库未命中：" + topic;
        }
    }

    static final class PythonNotes {
        @Tool(name = "lookup_python", description = "按关键词查 Python 本地资料。")
        public String lookupPython(@ToolParam(description = "关键词，如 GIL") String topic) {
            System.out.println("  [python-notes] lookup_python ← " + topic);
            String t = topic == null ? "" : topic.toLowerCase();
            if (t.contains("gil")) {
                return "CPython 的 GIL 让同一进程里同一时刻通常只有一个线程执行 Python 字节码。";
            }
            return "资料库未命中：" + topic;
        }
    }

    private SubagentsDemo() {}
}
