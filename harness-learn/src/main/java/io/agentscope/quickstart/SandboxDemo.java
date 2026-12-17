package io.agentscope.quickstart;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.event.ToolResultTextDeltaEvent;
import io.agentscope.core.message.UserMessage;
import io.agentscope.core.permission.PermissionContextState;
import io.agentscope.core.permission.PermissionMode;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.IsolationScope;
import io.agentscope.harness.agent.filesystem.spec.LocalFilesystemSpec;
import io.agentscope.harness.agent.sandbox.impl.docker.DockerFilesystemSpec;
import io.agentscope.harness.agent.sandbox.snapshot.LocalSnapshotSpec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 第 12 课：Sandbox 文件系统。
 *
 * <p>对照两种模式：
 *
 * <ul>
 *   <li>Local（默认）：{@code write_file} / {@code execute} 落在本机 {@code workspace}
 *   <li>Docker Sandbox：同样工具跑在容器里，本机 workspace 上往往找不到那份业务文件
 * </ul>
 *
 * <p>本课用 {@code BYPASS} 跳过权限确认（权限已在 Permission / MCP 课学过），只盯「文件落哪」。
 * 需要本机 Docker，并已能拉取 {@code ubuntu:24.04}。
 *
 * <pre>
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.SandboxDemo
 * </pre>
 */
public class SandboxDemo {
    private static final Path WORKSPACE = Path.of("workspace-sandbox");
    private static final Duration TIMEOUT = Duration.ofSeconds(240);
    private static final String MARKER = "out/sandbox-marker.txt";

    public static void main(String[] args) throws Exception {
        Files.createDirectories(WORKSPACE);
        // 本课只盯落点，不纠缠 ASK
        PermissionContextState bypass = PermissionContextState.builder()
                .mode(PermissionMode.BYPASS)
                .build();

        System.out.println("Workspace = " + WORKSPACE.toAbsolutePath());
        System.out.println("Docker? 请确保本机 docker 可用（第 2 段会起容器）");
        System.out.println();

        demoLocal(bypass);
        demoDockerSandbox(bypass);
    }

    /** Local：工具写文件 → 本机 workspace 下能找到。 */
    private static void demoLocal(PermissionContextState perms) throws Exception {
        System.out.println("========== 1) Local filesystem（写到本机 workspace） ==========");

        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("sandbox-local-" + Instant.now().getEpochSecond())
                .build();

        try (HarnessAgent agent = HarnessAgent.builder()
                .name("sandbox-local")
                .agentId("sandbox-local")
                .sysPrompt("Follow the workspace instructions.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .filesystem(new LocalFilesystemSpec())
                .permissionContext(perms)
                .journalEnabled(false)
                .build()) {

            agent.streamEvents(
                            new UserMessage(
                                    "用 write_file 创建文件 "
                                            + MARKER
                                            + "，内容恰好一行：LOCAL-HOST。"
                                            + "不要用 execute。完成后只说「写完了」。"),
                            ctx)
                    .doOnNext(SandboxDemo::print)
                    .blockLast(TIMEOUT);
            System.out.println();
        }

        List<Path> hits = findUnder(WORKSPACE, "sandbox-marker.txt");
        System.out.println("本机搜索 sandbox-marker.txt → 命中 " + hits.size() + " 个:");
        for (Path p : hits) {
            System.out.println("  " + p.toAbsolutePath());
            System.out.println("  内容: " + Files.readString(p).trim());
        }
        if (hits.isEmpty()) {
            System.out.println("  （未找到：模型可能没调 write_file，看上面的 [工具] 日志）");
        }
        System.out.println();
    }

    /**
     * Docker：分 3 次提问。Docker 客户端不支持 {@code RETAIN}，改用 {@link LocalSnapshotSpec}：
     * 每次调用仍会销毁容器，但结束时打快照、下次启动再恢复，上一问写的文件还在。
     */
    private static void demoDockerSandbox(PermissionContextState perms) throws Exception {
        System.out.println("========== 2) Docker Sandbox（分 3 问 + LocalSnapshot） ==========");
        System.out.println("Docker 不支持 RETAIN；用 LocalSnapshotSpec 跨调用恢复工作区文件");
        System.out.println();

        Path snapshotDir = WORKSPACE.resolve(".sandbox-snapshots").toAbsolutePath();
        Files.createDirectories(snapshotDir);

        // 三次提问共用同一 session → 同一隔离键，才能命中同一份 snapshot
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("sandbox-docker-" + Instant.now().getEpochSecond())
                .build();

        try (HarnessAgent agent = HarnessAgent.builder()
                .name("sandbox-docker")
                .agentId("sandbox-docker")
                .sysPrompt("Follow the workspace instructions.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .filesystem(new DockerFilesystemSpec()
                        .image("ubuntu:24.04")
                        .memorySizeBytes(512L * 1024 * 1024)
                        .snapshotSpec(new LocalSnapshotSpec(snapshotDir))
                        .isolationScope(IsolationScope.SESSION))
                .permissionContext(perms)
                .journalEnabled(false)
                .build()) {

            System.out.println("--- 问1: write_file ---");
            agent.streamEvents(
                            new UserMessage(
                                    "用 write_file 创建 "
                                            + MARKER
                                            + "，内容恰好一行：IN-DOCKER。"
                                            + "不要用 execute。完成后只说「写完了」。"),
                            ctx)
                    .doOnNext(SandboxDemo::print)
                    .blockLast(TIMEOUT);
            System.out.println();

            System.out.println("--- 问2: uname ---");
            agent.streamEvents(
                            new UserMessage("只用 execute 运行：uname -s。把输出原样告诉我。"),
                            ctx)
                    .doOnNext(SandboxDemo::print)
                    .blockLast(TIMEOUT);
            System.out.println();

            System.out.println("--- 问3: cat 上一问写的文件 ---");
            agent.streamEvents(
                            new UserMessage(
                                    "只用 execute 运行：cat "
                                            + MARKER
                                            + "。把输出原样告诉我。"),
                            ctx)
                    .doOnNext(SandboxDemo::print)
                    .blockLast(TIMEOUT);
            System.out.println();
        }

        List<Path> hits = findUnder(WORKSPACE, "sandbox-marker.txt");
        System.out.println("本机再搜 sandbox-marker.txt（含第 1 段留下的）→ " + hits.size() + " 个");
        System.out.println("说明：问3 能 cat 到 IN-DOCKER = snapshot 恢复成功；本机搜到的多半是 Local 段的 LOCAL-HOST。");
        System.out.println("快照目录: " + WORKSPACE.resolve(".sandbox-snapshots").toAbsolutePath());
        System.out.println();
    }

    private static List<Path> findUnder(Path root, String fileName) throws Exception {
        List<Path> hits = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return hits;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().equals(fileName))
                    .forEach(hits::add);
        }
        return hits;
    }

    private static void print(AgentEvent e) {
        switch (e.getType()) {
            case TOOL_CALL_START -> System.out.println(
                    "\n[工具] " + ((ToolCallStartEvent) e).getToolCallName());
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
