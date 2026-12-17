package io.agentscope.quickstart;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.UserMessage;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.memory.MemoryConfig;
import io.agentscope.harness.agent.memory.compaction.CompactionConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * 演示每轮 Flush + {@code flushBeforeCompact}（compaction 前再 Flush 一次）。
 *
 * <pre>
 * export ANTHROPIC_API_KEY=...
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.MemoryDemo
 * </pre>
 */
public class MemoryDemo {
    private static final Path WORKSPACE = Path.of("workspace-memory");
    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(90);

    public static void main(String[] args) throws Exception {
        // 清空旧日报，避免和「每轮 Flush」产物混在一起（MEMORY.md 留给 consolidation）
        clearDailyLedgers(WORKSPACE.resolve("bob").resolve("memory"));

        Instant runStart = Instant.now();
        HarnessAgent.Builder builder = HarnessAgent.builder()
                .name("memory-demo")
                .agentId("memory-demo")
                .sysPrompt("Follow the workspace instructions. Keep answers in one short sentence.")
                .model(VenusModels.create())
                .workspace(WORKSPACE)
                .enableLongTermMemory()
                // 每轮结束后 Flush；compaction 触发时 flushBeforeCompact 还会再 Flush 一次
                .memory(MemoryConfig.builder()
                        .flushTrigger(MemoryConfig.FlushTrigger.always())
                        .consolidationMinGap(Duration.ZERO)
                        .build())
                .compaction(CompactionConfig.builder()
                        // 上下文消息数（含 user/assistant）达到阈值就压缩
                        .triggerMessages(3)
                        .keepMessages(1)
                        .keepTokens(0)
                        .flushBeforeCompact(true)
                        .build());

        System.out.println("Workspace = " + WORKSPACE.toAbsolutePath());
        System.out.println("runStart  = " + runStart);
        System.out.println("策略: per-call Flush=ALWAYS, flushBeforeCompact=ON, triggerMessages=3");
        System.out.println("期望: 每轮追加日报；轮次够了再 compaction → 压缩前再 Flush");
        System.out.println();

        String runId = Long.toString(runStart.getEpochSecond());

        System.out.println("========== 1) 会话 A：堆轮次触发 compaction + flushBeforeCompact ==========");
        RuntimeContext sessionA = ctx("memory-a-" + runId);
        // 每轮大约 +2 条消息；第 2 轮推理时通常已 >= 3，会触发压缩
        String[] turns = {
            "我叫 Bob，住在杭州。请记住。",
            "我今天要准备 AgentScope Memory 的分享。",
            "请用一句话确认我的名字和城市。",
            "再确认今天的任务是什么。",
            "最后再问一次：我叫什么？住哪？今天做什么？"
        };
        try (HarnessAgent agent = builder.build()) {
            for (int i = 0; i < turns.length; i++) {
                String label = "A" + (i + 1);
                System.out.println("[" + label + "] 请求中... " + turns[i]);
                System.out.flush();
                Msg reply = call(agent, turns[i], sessionA);
                System.out.println("[" + label + "] " + text(reply));
                System.out.println();
            }
        }

        System.out.println("等待 flush / consolidation 落盘（5s）...");
        Thread.sleep(5_000);

        System.out.println();
        System.out.println("========== 2) 磁盘记忆（日报 = 每轮 Flush + compact 前 Flush） ==========");
        printMemoryFiles(WORKSPACE);

        System.out.println();
        System.out.println("========== 3) 会话 B（新 sessionId）：跨会话回忆 ==========");
        RuntimeContext sessionB = ctx("memory-b-" + runId);
        try (HarnessAgent agent = builder.build()) {
            String q = "我们好像没在这个会话里聊过。我叫什么？住哪？今天在准备什么？";
            System.out.println("[B1] 请求中... " + q);
            System.out.flush();
            Msg reply = call(agent, q, sessionB);
            System.out.println("[B1] " + text(reply));
        }

        System.out.println();
        System.out.println("看日报:");
        System.out.println("  " + WORKSPACE.resolve("bob/memory").toAbsolutePath());
    }

    private static void clearDailyLedgers(Path dailyDir) throws IOException {
        if (!Files.isDirectory(dailyDir)) {
            return;
        }
        try (Stream<Path> files = Files.list(dailyDir)) {
            files.filter(p -> p.getFileName().toString().endsWith(".md")).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                    System.out.println("已清空旧日报: " + p);
                } catch (IOException e) {
                    System.out.println("清空失败: " + p + " -> " + e.getMessage());
                }
            });
        }
    }

    private static Msg call(HarnessAgent agent, String userText, RuntimeContext ctx) {
        Msg reply = agent.call(new UserMessage(userText), ctx).block(CALL_TIMEOUT);
        if (reply == null) {
            throw new IllegalStateException(
                    "LLM 调用超时（" + CALL_TIMEOUT.getSeconds() + "s）。检查网关 / API Key。");
        }
        return reply;
    }

    private static RuntimeContext ctx(String sessionId) {
        return RuntimeContext.builder().userId("bob").sessionId(sessionId).build();
    }

    private static String text(Msg reply) {
        return reply == null ? "<null>" : reply.getTextContent();
    }

    private static void printMemoryFiles(Path workspace) throws IOException {
        Path memoryMd = findReadable(workspace, "MEMORY.md");
        if (memoryMd != null) {
            System.out.println("--- " + relativize(workspace, memoryMd) + " ---");
            System.out.println(Files.readString(memoryMd));
        } else {
            System.out.println("(还没有 MEMORY.md)");
        }

        Path dailyDir = findDir(workspace, "memory");
        if (dailyDir == null || !Files.isDirectory(dailyDir)) {
            System.out.println("(还没有 memory/ 日报 — compaction 可能未触发)");
            return;
        }
        try (Stream<Path> files = Files.list(dailyDir)) {
            var mdFiles = files.filter(p -> p.getFileName().toString().endsWith(".md"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
            if (mdFiles.isEmpty()) {
                System.out.println("(memory/ 下无 .md — flushBeforeCompact 未写入)");
                return;
            }
            for (Path p : mdFiles) {
                System.out.println("--- " + relativize(workspace, p) + " ---");
                System.out.println(Files.readString(p));
            }
        }
    }

    private static Path findReadable(Path workspace, String name) {
        Path underUser = workspace.resolve("bob").resolve(name);
        if (Files.isRegularFile(underUser)) {
            return underUser;
        }
        Path direct = workspace.resolve(name);
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        try (Stream<Path> walk = Files.walk(workspace, 4)) {
            return walk.filter(p -> p.getFileName().toString().equals(name) && Files.isRegularFile(p))
                    .findFirst()
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static Path findDir(Path workspace, String name) {
        Path underUser = workspace.resolve("bob").resolve(name);
        if (Files.isDirectory(underUser)) {
            return underUser;
        }
        Path direct = workspace.resolve(name);
        if (Files.isDirectory(direct)) {
            return direct;
        }
        try (Stream<Path> walk = Files.walk(workspace, 4)) {
            return walk.filter(p -> p.getFileName().toString().equals(name) && Files.isDirectory(p))
                    .findFirst()
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static String relativize(Path workspace, Path file) {
        try {
            return workspace.toAbsolutePath().relativize(file.toAbsolutePath()).toString();
        } catch (Exception e) {
            return file.toString();
        }
    }
}
