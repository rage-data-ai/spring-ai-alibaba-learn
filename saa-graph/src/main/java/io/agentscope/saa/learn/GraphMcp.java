package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.AppendStrategy;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.mcp.McpToolNamePrefixGenerator;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

/**
 * X3 — MCP 进图：stdio 子进程暴露 {@code lookup_course}，
 * 图节点把发现到的工具交给 {@link ChatClient}。
 *
 * <pre>
 * START → mcp → END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphMcp
 * </pre>
 */
public final class GraphMcp {
    public static void main(String[] args) throws Exception {
        System.out.println("=== X3 GraphMcp ===");
        System.out.println("流程: mcp（ChatClient + MCP 工具）");
        System.out.println();

        StdioClientTransport transport = startCourseServer();
        System.out.println("[mcp] StdioClientTransport 已拉起子进程 → lookup_course");

        try (McpSyncClient mcp = McpClient.sync(transport)
                .requestTimeout(Duration.ofSeconds(20))
                .build()) {
            mcp.initialize();

            String discovered = mcp.listTools().tools().stream()
                    .map(tool -> tool.name())
                    .collect(Collectors.joining(", "));
            System.out.println("[mcp] 发现工具: " + discovered);

            CallToolResult preview = mcp.callTool(CallToolRequest.builder("lookup_course")
                    .arguments(Map.of("name", "GraphMcp"))
                    .build());
            String previewText = preview == null || preview.content() == null ? ""
                    : preview.content().stream()
                    .filter(TextContent.class::isInstance)
                    .map(content -> ((TextContent) content).text())
                    .collect(Collectors.joining());
            System.out.println("[mcp] 直连 lookup_course → " + previewText);
            System.out.println();

            ToolCallback[] tools = wrap(SyncMcpToolCallbackProvider.builder()
                    .mcpClients(mcp)
                    .toolNamePrefixGenerator(McpToolNamePrefixGenerator.noPrefix())
                    .build()
                    .getToolCallbacks());

            ChatModel chatModel = LearnChatModels.create();
            ChatClient chat = ChatClient.builder(chatModel).build();
            CompiledGraph graph = buildGraph(chat, tools);

            OverAllState result = graph.invoke(Map.of(
                            "question", "GraphMcp 这门课学什么？必须先查课程表再回答。"))
                    .orElseThrow(() -> new IllegalStateException("empty state"));

            System.out.println("steps  = " + result.value("steps").orElse(List.of()));
            System.out.println("answer = " + result.value("answer").orElse(""));
            System.out.println();
            System.out.println("X3 OK — 工具来自 MCP 服务，图节点只看见 ToolCallback。");
            System.out.println("下一课：X4 A2aDemo。");
        }
        System.exit(0);
    }

    private static CompiledGraph buildGraph(ChatClient chat, ToolCallback[] tools) throws GraphStateException {
        return new StateGraph("mcp", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("question", new ReplaceStrategy());
            keys.put("answer", new ReplaceStrategy());
            keys.put("steps", new AppendStrategy());
            return keys;
        })
                .addNode("mcp", node_async(state -> {
                    String question = state.value("question", String.class).orElse("");
                    System.out.println("[node] mcp ← " + question);
                    String answer = chat.prompt()
                            .system("""
                                    你是课程助教。回答课程内容前必须调用 lookup_course。
                                    只根据工具返回的内容，用一两句中文回答。
                                    """)
                            .user(question)
                            .tools((Object[]) tools)
                            .call()
                            .content();
                    return Map.of(
                            "answer", answer == null ? "" : answer,
                            "steps", List.of("mcp"));
                }))
                .addEdge(START, "mcp")
                .addEdge("mcp", END)
                .compile();
    }

    private static StdioClientTransport startCourseServer() {
        String javaBin = ProcessHandle.current().info().command().orElse("java");
        ServerParameters params = ServerParameters.builder(javaBin)
                .args("-cp", runtimeClasspath(), LearnMcpCourseServer.class.getName())
                .build();
        StdioClientTransport transport = new StdioClientTransport(params, McpJsonDefaults.getMapper());
        transport.setStdErrorHandler(line -> System.out.println(line));
        return transport;
    }

    /**
     * {@code mvn exec:java} 用独立 ClassLoader，{@code java.class.path} 往往只有 classworlds。
     * 从当前 ClassLoader 的 URL 拼出子进程能加载 MCP 服务的 classpath。
     */
    private static String runtimeClasspath() {
        Set<String> entries = new LinkedHashSet<>();
        addCodeSource(entries, GraphMcp.class);
        addCodeSource(entries, LearnMcpCourseServer.class);
        addCodeSource(entries, McpClient.class);
        addCodeSource(entries, McpJsonDefaults.class);
        addLoaderUrls(entries, Thread.currentThread().getContextClassLoader());
        addLoaderUrls(entries, GraphMcp.class.getClassLoader());
        String mx = ManagementFactory.getRuntimeMXBean().getClassPath();
        if (mx != null && !mx.isBlank()) {
            entries.addAll(Arrays.asList(mx.split(File.pathSeparator)));
        }
        String sys = System.getProperty("java.class.path");
        if (sys != null && !sys.isBlank()) {
            entries.addAll(Arrays.asList(sys.split(File.pathSeparator)));
        }
        return String.join(File.pathSeparator, entries);
    }

    private static void addLoaderUrls(Set<String> entries, ClassLoader loader) {
        ClassLoader current = loader;
        while (current != null) {
            if (current instanceof URLClassLoader urlClassLoader) {
                for (URL url : urlClassLoader.getURLs()) {
                    addUrl(entries, url);
                }
            }
            current = current.getParent();
        }
    }

    private static void addCodeSource(Set<String> entries, Class<?> type) {
        try {
            var source = type.getProtectionDomain().getCodeSource();
            if (source != null) {
                addUrl(entries, source.getLocation());
            }
        } catch (Exception ignored) {
            // 继续用 ClassLoader URL
        }
    }

    private static void addUrl(Set<String> entries, URL url) {
        if (url == null) {
            return;
        }
        try {
            entries.add(Path.of(url.toURI()).toString());
        } catch (Exception e) {
            entries.add(url.getPath());
        }
    }

    private static ToolCallback[] wrap(ToolCallback[] callbacks) {
        return Arrays.stream(callbacks).map(LoggingToolCallback::new).toArray(ToolCallback[]::new);
    }

    /** 把 MCP 工具调用打到学习日志，形状仍是普通 {@link ToolCallback}。 */
    private record LoggingToolCallback(ToolCallback delegate) implements ToolCallback {
        @Override
        public ToolDefinition getToolDefinition() {
            return delegate.getToolDefinition();
        }

        @Override
        public String call(String toolInput) {
            System.out.println("[mcp] " + delegate.getToolDefinition().name() + " " + toolInput);
            return delegate.call(toolInput);
        }
    }

    private GraphMcp() {}
}
