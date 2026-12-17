package io.agentscope.quickstart;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.ConfirmResult;
import io.agentscope.core.event.RequireUserConfirmEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.event.ToolResultTextDeltaEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.UserMessage;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.tools.McpServerConfig;
import io.agentscope.harness.agent.tools.ToolsConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 第 11 课：MCP。
 *
 * <p>非只读 MCP 默认 ASK：模型调 {@code echo_upper} 后停住，你输入 y/n 批准后才真正执行。
 *
 * <pre>
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.McpDemo
 * </pre>
 */
public class McpDemo {
    private static final Path WORKSPACE = Path.of("workspace-mcp");
    private static final Path MCP_SCRIPT = Path.of("mcp-servers/echo_mcp.py");
    private static final Duration TIMEOUT = Duration.ofSeconds(180);

    public static void main(String[] args) {
        Path script = MCP_SCRIPT.toAbsolutePath().normalize();
        if (!Files.isRegularFile(script)) {
            throw new IllegalStateException("找不到 MCP 脚本: " + script);
        }

        McpServerConfig echo = new McpServerConfig();
        echo.setTransport("stdio");
        echo.setCommand("python3");
        echo.setArgs(List.of(script.toString()));
        echo.setRequired(true);

        ToolsConfig toolsConfig = new ToolsConfig();
        toolsConfig.setMcpServers(Map.of("echo", echo));

        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("mcp-" + Instant.now().getEpochSecond())
                .build();

        try (HarnessAgent agent = HarnessAgent.builder()
                .name("mcp-demo")
                .agentId("mcp-demo")
                .sysPrompt("Follow the workspace instructions.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .toolsConfig(toolsConfig)
                .mcpServerRegistrationListener(r -> System.out.println(
                        "MCP 注册: " + r.serverName() + " " + r.status()))
                .build()) {

            System.out.println("含 echo_upper? " + agent.getToolkit().getToolNames().contains("echo_upper"));
            System.out.println();
            System.out.println("1) 模型会调 echo_upper，然后因 MCP 默认 ASK 停住");

            AtomicReference<RequireUserConfirmEvent> pending = new AtomicReference<>();

            agent.streamEvents(
                            new UserMessage(
                                    "调用 echo_upper，参数 text=agentscope。"
                                            + "只输出工具返回值，不要解释。"),
                            ctx)
                    .doOnNext(e -> {
                        print(e);
                        if (e.getType() == AgentEventType.REQUIRE_USER_CONFIRM) {
                            pending.set((RequireUserConfirmEvent) e);
                        }
                    })
                    .blockLast(TIMEOUT);

            RequireUserConfirmEvent confirm = pending.get();
            if (confirm == null) {
                System.out.println("没有收到确认请求（模型可能没调 echo_upper）");
                return;
            }

            System.out.println();
            confirm.getToolCalls()
                    .forEach(t -> System.out.println("待确认: " + t.getName() + " " + t.getInput()));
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
                    .doOnNext(McpDemo::print2)
                    .blockLast(TIMEOUT);

            System.out.println();
        }
    }

    private static void print(AgentEvent e) {
        switch (e.getType()) {
            case TOOL_CALL_START -> System.out.println(
                    "\n[工具] " + ((ToolCallStartEvent) e).getToolCallName());
            case REQUIRE_USER_CONFIRM -> System.out.println("\n[停下] 需要你确认");
            case TOOL_RESULT_START -> System.out.print("\n[工具结果] ");
            case TOOL_RESULT_TEXT_DELTA -> System.out.print(
                    ((ToolResultTextDeltaEvent) e).getDelta());
            case TOOL_RESULT_END -> System.out.println();
            case TEXT_BLOCK_DELTA -> System.out.print(((TextBlockDeltaEvent) e).getDelta());
            case TEXT_BLOCK_END, AGENT_RESULT -> System.out.println();
            default -> {}
        }
        System.out.flush();
    }

    private static void print2(AgentEvent e) {
        switch (e.getType()) {
            case TOOL_CALL_START -> System.out.println(
                    "\n[工具] " + ((ToolCallStartEvent) e).getToolCallName());
            case REQUIRE_USER_CONFIRM -> System.out.println("\n[停下] 需要你确认");
            case TOOL_RESULT_START -> System.out.print("\n[工具结果] ");
            case TOOL_RESULT_TEXT_DELTA -> System.out.print(
                    ((ToolResultTextDeltaEvent) e).getDelta());
            case TOOL_RESULT_END -> System.out.println();
            case TEXT_BLOCK_DELTA -> System.out.print(((TextBlockDeltaEvent) e).getDelta());
            case TEXT_BLOCK_END, AGENT_RESULT -> System.out.println();
            default -> {}
        }
        System.out.flush();
    }
}
