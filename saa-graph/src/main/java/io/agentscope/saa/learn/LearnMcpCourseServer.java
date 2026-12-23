package io.agentscope.saa.learn;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities;
import io.modelcontextprotocol.spec.McpSchema.Tool;

import java.util.List;
import java.util.Map;

/**
 * X3 教学用 MCP 服务：暴露 {@code lookup_course}。
 * 由 {@link GraphMcp} 作为子进程拉起，走 stdin/stdout 的 MCP JSON-RPC。
 * 日志只能打到 stderr，stdout 专供协议消息。
 *
 * <pre>
 * java -cp ... io.agentscope.saa.learn.LearnMcpCourseServer
 * </pre>
 */
public final class LearnMcpCourseServer {
    private static final Map<String, String> COURSES = Map.of(
            "NestedGraph", "把一段子拓扑先 compile，再挂进父图当一个节点。",
            "GraphRag", "先向量检索知识库，命中后再让模型依据资料回答。",
            "GraphMcp", "MCP 服务暴露工具，图节点用 Spring AI ToolCallback 去发现并调用。");

    public static void main(String[] args) throws InterruptedException {
        McpSyncServer server = start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::closeGracefully));
        Thread.currentThread().join();
    }

    static McpSyncServer start() {
        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "name", Map.of(
                                "type", "string",
                                "description", "课程名，例如 GraphMcp")),
                "required", List.of("name"),
                "additionalProperties", false);

        return McpServer.sync(new StdioServerTransportProvider(McpJsonDefaults.getMapper()))
                .serverInfo("saa-learn-course", "1.0.0")
                .capabilities(ServerCapabilities.builder().tools(true).build())
                .toolCall(
                        Tool.builder("lookup_course", schema)
                                .description("按课程名查询本学习路线里这门课讲什么。回答课程问题前必须先调用。")
                                .build(),
                        (exchange, request) -> {
                            Object raw = request.arguments() == null ? null : request.arguments().get("name");
                            String name = raw == null ? "" : raw.toString().trim();
                            System.err.println("[mcp] lookup_course name=" + name);
                            String text = COURSES.getOrDefault(name, "课程表里没有「" + name + "」。");
                            return CallToolResult.builder().addTextContent(text).build();
                        })
                .build();
    }

    private LearnMcpCourseServer() {}
}
