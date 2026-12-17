package io.agentscope.quickstart;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.message.UserMessage;
import io.agentscope.harness.agent.HarnessAgent;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import reactor.core.publisher.ConnectableFlux;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * 用 AgentScope {@code streamEvents} 演示冷流 vs 几种热流。
 *
 * <pre>
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.HotFluxDemo
 * </pre>
 */
public class HotFluxDemo {
    private static final Duration TIMEOUT = Duration.ofSeconds(180);
    /** 早到先攒够这么多 TEXT_DELTA，再让晚到入座（才能看到「部分」）。 */
    private static final int JOIN_AFTER_TEXT_DELTAS = 8;

    public static void main(String[] args) throws Exception {
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("hot-" + Instant.now().getEpochSecond())
                .build();

        try (HarnessAgent agent = HarnessAgent.builder()
                .name("hot-demo")
                .agentId("hot-demo")
                .sysPrompt("Follow the user. No extra explanation.")
                .model(VenusModels.create())
                .journalEnabled(false)
                .build()) {

            demoCold(agent, ctx);
            demoShare(agent, ctx);
            demoPublishEarlyVsLate(agent, ctx);
            demoReplay(agent, ctx);
        }
    }

    /** 冷流：两次 subscribe ≈ 两次上游启动。 */
    private static void demoCold(HarnessAgent agent, RuntimeContext ctx) {
        System.out.println("========== 1) 冷流：两次订阅 = 开跑两次 ==========");
        AtomicInteger starts = new AtomicInteger();

        Flux<AgentEvent> cold = source(agent, ctx, "用一个词回答：冷流")
                .doOnSubscribe(s -> System.out.println("  [上游启动 #" + starts.incrementAndGet() + "]"));

        System.out.println("  订阅A 文本: " + textOf(cold));
        System.out.println("  订阅B 文本: " + textOf(cold));
        System.out.println("  上游启动次数: " + starts.get() + "（应为 2）");
        System.out.println();
    }

    /** autoConnect(2)：两听众齐了才开播，上游一次。 */
    private static void demoShare(HarnessAgent agent, RuntimeContext ctx) {
        System.out.println("========== 2) autoConnect(2)：两听众齐了才开播 ==========");
        AtomicInteger starts = new AtomicInteger();

        Flux<AgentEvent> hot = source(agent, ctx, "用一个词回答：分享")
                .doOnSubscribe(s -> System.out.println("  [上游启动 #" + starts.incrementAndGet() + "]"))
                .publish()
                .autoConnect(2);

        AtomicInteger countA = new AtomicInteger();
        AtomicInteger countB = new AtomicInteger();
        StringBuilder textA = new StringBuilder();
        StringBuilder textB = new StringBuilder();

        Mono<Void> a = hot.doOnNext(e -> {
                    countA.incrementAndGet();
                    appendText(textA, e);
                })
                .then();
        Mono<Void> b = hot.doOnNext(e -> {
                    countB.incrementAndGet();
                    appendText(textB, e);
                })
                .then();
        Mono.when(a, b).block(TIMEOUT);

        System.out.println("  听众A 事件数=" + countA.get() + " 文本=" + textA);
        System.out.println("  听众B 事件数=" + countB.get() + " 文本=" + textB);
        System.out.println("  上游启动次数: " + starts.get() + "（应为 1）");
        System.out.println();
    }

    /**
     * AgentScope {@code streamEvents} + publish：中途入座只看到后半段文本。
     *
     * <pre>
     * 早到 subscribe → connect
     * 等早到先收到若干 TEXT_DELTA → 晚到再 subscribe
     * 早到：较完整；晚到：只有后面部分，且更短
     * </pre>
     */
    private static void demoPublishEarlyVsLate(HarnessAgent agent, RuntimeContext ctx)
            throws Exception {
        System.out.println("========== 3) publish + streamEvents：中途入座只看到部分 ==========");
        AtomicInteger starts = new AtomicInteger();

        // 刻意要较长流式输出，才有「中途」可卡
        ConnectableFlux<AgentEvent> published = source(
                        agent,
                        ctx,
                        "从 1 数到 40，数字之间用空格隔开，不要写别的内容。")
                .doOnSubscribe(s -> System.out.println("  [上游启动 #" + starts.incrementAndGet() + "]"))
                .publish();

        StringBuilder earlyText = new StringBuilder();
        StringBuilder lateText = new StringBuilder();
        AtomicInteger earlyDeltas = new AtomicInteger();
        AtomicInteger lateDeltas = new AtomicInteger();

        CountDownLatch midPoint = new CountDownLatch(1); // 早到已收到足够 delta
        CountDownLatch earlyDone = new CountDownLatch(1);
        CountDownLatch lateDone = new CountDownLatch(1);

        // 早到入座
        published
                .doOnNext(e -> {
                    if (e.getType() == AgentEventType.TEXT_BLOCK_DELTA) {
                        appendText(earlyText, e);
                        if (earlyDeltas.incrementAndGet() == JOIN_AFTER_TEXT_DELTAS) {
                            midPoint.countDown();
                        }
                    }
                })
                .doOnComplete(earlyDone::countDown)
                .doOnError(err -> {
                    midPoint.countDown();
                    earlyDone.countDown();
                })
                .subscribe();

        published.connect(); // 开播 streamEvents

        if (!midPoint.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
            throw new IllegalStateException(
                    "等不到足够的 TEXT_DELTA（模型可能一下子吐完了），无法演示中途入座");
        }
        System.out.println(
                "  早到已先收到 " + earlyDeltas.get() + " 个 TEXT_DELTA，文本前缀=[" + earlyText + "]");
        System.out.println("  → 晚到现在入座");

        // 晚到中途入座：只能看到之后的 delta
        published
                .doOnNext(e -> {
                    if (e.getType() == AgentEventType.TEXT_BLOCK_DELTA) {
                        lateDeltas.incrementAndGet();
                        appendText(lateText, e);
                    }
                })
                .doOnComplete(lateDone::countDown)
                .doOnError(err -> lateDone.countDown())
                .subscribe();

        if (!earlyDone.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)
                || !lateDone.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
            throw new IllegalStateException("等待 streamEvents 结束超时");
        }

        System.out.println("  早到全文: " + earlyText);
        System.out.println("  晚到全文: " + lateText);
        System.out.println(
                "  早到 TEXT_DELTA="
                        + earlyDeltas.get()
                        + "，晚到 TEXT_DELTA="
                        + lateDeltas.get()
                        + "（晚到应更少）");
        System.out.println("  上游启动次数: " + starts.get() + "（应为 1）");
        System.out.println();
    }

    /** replay：晚到也能回放。 */
    private static void demoReplay(HarnessAgent agent, RuntimeContext ctx) throws Exception {
        System.out.println("========== 4) replay：晚到也能回放 ==========");
        AtomicInteger starts = new AtomicInteger();

        ConnectableFlux<AgentEvent> replayed = source(agent, ctx, "用一个词回答：回放")
                .doOnSubscribe(s -> System.out.println("  [上游启动 #" + starts.incrementAndGet() + "]"))
                .replay();

        StringBuilder early = new StringBuilder();
        CountDownLatch earlyDone = new CountDownLatch(1);
        replayed
                .doOnNext(e -> appendText(early, e))
                .doOnComplete(earlyDone::countDown)
                .doOnError(e -> earlyDone.countDown())
                .subscribe();
        replayed.connect();
        if (!earlyDone.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
            throw new IllegalStateException("replay 早到等待超时");
        }

        StringBuilder late = new StringBuilder();
        AtomicInteger lateCount = new AtomicInteger();
        replayed
                .doOnNext(e -> {
                    if (e.getType() == AgentEventType.TEXT_BLOCK_DELTA) {
                        lateCount.incrementAndGet();
                        appendText(late, e);
                    }
                })
                .take(Duration.ofSeconds(2))
                .blockLast(Duration.ofSeconds(3));

        System.out.println("  早到听众 文本=" + early);
        System.out.println("  晚到听众 TEXT_DELTA=" + lateCount.get() + " 文本=" + late + "（应能回放）");
        System.out.println("  上游启动次数: " + starts.get() + "（应为 1）");
        System.out.println();
    }

    private static Flux<AgentEvent> source(HarnessAgent agent, RuntimeContext ctx, String prompt) {
        return agent.streamEvents(new UserMessage(prompt), ctx);
    }

    private static String textOf(Flux<AgentEvent> flux) {
        StringBuilder sb = new StringBuilder();
        flux.doOnNext(e -> appendText(sb, e)).blockLast(TIMEOUT);
        return sb.toString();
    }

    private static void appendText(StringBuilder sb, AgentEvent e) {
        if (e.getType() == AgentEventType.TEXT_BLOCK_DELTA) {
            sb.append(((TextBlockDeltaEvent) e).getDelta());
        }
    }
}
