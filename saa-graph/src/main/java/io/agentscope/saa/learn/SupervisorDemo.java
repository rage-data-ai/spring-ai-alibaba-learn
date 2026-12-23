package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.agent.AgentTool;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;

/**
 * M3 — Supervisor：主管 {@link ReactAgent} 把专家当成工具调用，自己汇总回复。
 *
 * <p>对照 M1：Routing 是入口一次分流；Supervisor 可按任务反复派工再汇总。
 * 对照 M2：Handoffs 是把对话所有权交出去；Supervisor 始终握着对话。
 *
 * <pre>
 * 用户 → supervisor
 *          ├─ schedule_event → 日程专家（内部再调日历 stub）
 *          └─ manage_email   → 邮件专家（内部再调发信 stub）
 *        → 主管汇总给用户
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.SupervisorDemo
 * </pre>
 */
public final class SupervisorDemo {
    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== M3 SupervisorDemo ===");
        System.out.println("流程: 用户 → 主管 → 调专家工具 → 汇总");
        System.out.println();

        ChatModel chatModel = LearnChatModels.create();

        ReactAgent calendarAgent = ReactAgent.builder()
                .name("schedule_event")
                .description("用自然语言安排日历：解析时间、查空闲、创建日程。")
                .model(chatModel)
                .systemPrompt("""
                        你是日程助手。把自然语言时间理解清楚。
                        需要时调用 get_available_time_slots；创建日程必须调用 create_calendar_event。
                        最后用一句中文确认排了什么。
                        """)
                .methodTools(new CalendarStubTools())
                .inputType(String.class)
                .build();

        ReactAgent emailAgent = ReactAgent.builder()
                .name("manage_email")
                .description("用自然语言发邮件：整理收件人、主题和正文。")
                .model(chatModel)
                .systemPrompt("""
                        你是邮件助手。根据请求写好主题和正文。
                        发送必须调用 send_email。
                        最后用一句中文确认发给了谁、主题是什么。
                        """)
                .methodTools(new EmailStubTools())
                .inputType(String.class)
                .build();

        ReactAgent supervisor = ReactAgent.builder()
                .name("supervisor")
                .model(chatModel)
                .systemPrompt("""
                        你是主管助手。自己不直接排期、也不直接发信。
                        日程相关：必须调用工具 schedule_event。
                        邮件相关：必须调用工具 manage_email。
                        两件事都有就两个工具都调。最后用中文把专家结果汇总给用户。
                        """)
                .tools(
                        AgentTool.getFunctionToolCallback(calendarAgent),
                        AgentTool.getFunctionToolCallback(emailAgent))
                .build();

        runOnce(supervisor, "帮我订明天上午 9 点的站会，一小时。");
        System.out.println();
        runOnce(supervisor, "订下周二下午 2 点设计评审，并给设计组发邮件提醒他们先看新稿。");

        System.out.println();
        System.out.println("M3 OK — 主管握着对话，专家只作为工具被调用。");
        System.out.println("下一课：M4 SubagentsDemo。");
        System.exit(0);
    }

    private static void runOnce(ReactAgent supervisor, String question) throws GraphRunnerException {
        System.out.println("---");
        System.out.println("Q: " + question);
        AssistantMessage reply = supervisor.call(question);
        System.out.println("回复: " + oneLine(reply.getText()));
    }

    private static String oneLine(String t) {
        return t == null ? "" : t.replace('\n', ' ').trim();
    }

    /** 日程 stub：真实环境换成日历 API。 */
    static final class CalendarStubTools {
        @Tool(name = "create_calendar_event", description = "创建日历事件。时间用可读字符串即可。")
        public String createCalendarEvent(
                @ToolParam(description = "标题") String title,
                @ToolParam(description = "开始时间") String startTime,
                @ToolParam(description = "结束时间") String endTime) {
            System.out.println("  [schedule_event] 创建: " + title + " " + startTime + " ~ " + endTime);
            return "已创建日程：" + title + "，" + startTime + " 到 " + endTime;
        }

        @Tool(name = "get_available_time_slots", description = "查询某天空闲时段。")
        public String getAvailableTimeSlots(
                @ToolParam(description = "日期") String date) {
            System.out.println("  [schedule_event] 查空闲: " + date);
            return "空闲: 09:00, 14:00, 16:00";
        }
    }

    /** 邮件 stub：真实环境换成发信 API。 */
    static final class EmailStubTools {
        @Tool(name = "send_email", description = "发送邮件。")
        public String sendEmail(
                @ToolParam(description = "收件人，多个用逗号分隔") String to,
                @ToolParam(description = "主题") String subject,
                @ToolParam(description = "正文") String body) {
            System.out.println("  [manage_email] 发送 → " + to + " | " + subject);
            return "已发送邮件给 " + to + "，主题：" + subject;
        }
    }

    private SupervisorDemo() {}
}
