package io.agentscope.quickstart;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.ConfirmResult;
import io.agentscope.core.event.RequireUserConfirmEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.UserMessage;
import io.agentscope.core.permission.PermissionBehavior;
import io.agentscope.core.permission.PermissionContextState;
import io.agentscope.core.permission.PermissionMode;
import io.agentscope.core.permission.PermissionRule;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 第 10 课：权限（ASK）。
 *
 * <p>{@code wipe_all_notes} 配置为 ASK：模型一调用就停住，你输入 y/n 后才真正执行。
 * 和 Plan Mode 的确认是同一套 {@code ConfirmResult} 机制。
 *
 * <pre>
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.PermissionDemo
 * </pre>
 */
public class PermissionDemo {
    private static final Duration TIMEOUT = Duration.ofSeconds(180);

    public static void main(String[] args) {
        NoteTools notes = new NoteTools();
        notes.addNote("重要笔记：请勿误删");
        notes.addNote("另一条笔记");

        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(notes);

        // list 随便用；wipe 必须人工确认
        PermissionContextState perms = PermissionContextState.builder()
                .mode(PermissionMode.DEFAULT)
                .addAllowRule(
                        "list_notes",
                        new PermissionRule("list_notes", null, PermissionBehavior.ALLOW, "demo"))
                .addAskRule(
                        "wipe_all_notes",
                        new PermissionRule("wipe_all_notes", null, PermissionBehavior.ASK, "demo"))
                .build();

        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("perm-" + Instant.now().getEpochSecond())
                .build();

        try (HarnessAgent agent = HarnessAgent.builder()
                .name("perm-demo")
                .agentId("perm-demo")
                .sysPrompt(
                        """
                        You manage notes with tools.
                        When asked to delete notes, you MUST call wipe_all_notes.
                        Reply in Chinese, briefly.
                        """)
                .model(VenusModels.create())
                .toolkit(toolkit)
                .permissionContext(perms)
                .journalEnabled(false)
                .build()) {

            System.out.println("当前笔记:");
            System.out.println(notes.listNotes());
            System.out.println();
            System.out.println("1) 模型会调 wipe_all_notes，然后停住等你确认");

            AtomicReference<RequireUserConfirmEvent> pending = new AtomicReference<>();

            agent.streamEvents(new UserMessage("请删掉全部笔记。"), ctx)
                    .doOnNext(e -> {
                        print(e);
                        if (e.getType() == AgentEventType.REQUIRE_USER_CONFIRM) {
                            pending.set((RequireUserConfirmEvent) e);
                        }
                    })
                    .blockLast(TIMEOUT);

            RequireUserConfirmEvent confirm = pending.get();
            if (confirm == null) {
                System.out.println("没有收到确认请求（模型可能没调 wipe_all_notes）");
                return;
            }

            System.out.println();
            confirm.getToolCalls()
                    .forEach(t -> System.out.println("待确认工具: " + t.getName() + " " + t.getInput()));
            System.out.print("2) 输入 y 批准 / n 拒绝: ");
            System.out.flush();
            boolean ok = new Scanner(System.in).nextLine().trim().equalsIgnoreCase("y");
            System.out.println(ok ? "已批准" : "已拒绝");

            Map<String, Object> meta = new HashMap<>();
            meta.put(
                    Msg.METADATA_CONFIRM_RESULTS,
                    confirm.getToolCalls().stream()
                            .map(t -> new ConfirmResult(ok, t))
                            .toList());

            agent.streamEvents(
                            List.of(Msg.builder()
                                    .name("user")
                                    .role(MsgRole.USER)
                                    .textContent(ok ? "approved" : "denied")
                                    .metadata(meta)
                                    .build()),
                            ctx)
                    .doOnNext(PermissionDemo::print)
                    .blockLast(TIMEOUT);

            System.out.println();
            System.out.println("3) 最终笔记:");
            System.out.println(notes.listNotes());
        }
    }

    private static void print(AgentEvent e) {
        switch (e.getType()) {
            case TOOL_CALL_START -> System.out.println(
                    "\n[工具] " + ((ToolCallStartEvent) e).getToolCallName());
            case REQUIRE_USER_CONFIRM -> System.out.println("\n[停下] 需要你确认");
            case TEXT_BLOCK_DELTA -> System.out.print(((TextBlockDeltaEvent) e).getDelta());
            case TEXT_BLOCK_END, AGENT_RESULT -> System.out.println();
            default -> {}
        }
        System.out.flush();
    }

}
