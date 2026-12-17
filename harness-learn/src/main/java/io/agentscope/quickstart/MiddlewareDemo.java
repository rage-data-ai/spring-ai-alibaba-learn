package io.agentscope.quickstart;

import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.message.UserMessage;
import io.agentscope.core.middleware.ActingInput;
import io.agentscope.core.middleware.AgentInput;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.middleware.ModelCallInput;
import io.agentscope.core.middleware.ReasoningInput;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * 第 13 课：Middleware / Hook。
 *
 * <p>Middleware = 插在 Agent 洋葱圈各层的钩子。Plan / Memory / Sandbox 生命周期等很多能力
 * 本质也是 middleware。本课只做一个打日志 + 改 system prompt 的例子。
 *
 * <pre>
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.quickstart.MiddlewareDemo
 * </pre>
 */
public class MiddlewareDemo {
    private static final Duration TIMEOUT = Duration.ofSeconds(120);

    public static void main(String[] args) {
        NoteTools notes = new NoteTools();
        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(notes);

        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("mw-" + Instant.now().getEpochSecond())
                .build();

        try (HarnessAgent agent = HarnessAgent.builder()
                .name("mw-demo")
                .agentId("mw-demo")
                .sysPrompt("You are a note helper. Reply in Chinese, briefly.")
                .model(VenusModels.create())
                .toolkit(toolkit)
                .middleware(new LoggingMiddleware()) // ← 自定义中间件
                .journalEnabled(false)
                .build()) {

            System.out.println("盯 [mw] 前缀：看各层钩子何时触发；回复末尾应带上 middleware 追加的口令。");
            System.out.println();

            agent.streamEvents(
                            new UserMessage(
                                    "用工具查 Asia/Shanghai 当前时间，再记一条笔记「middleware 课」。"
                                            + "最后用一两句话回复。"),
                            ctx)
                    .doOnNext(e -> {
                        switch (e.getType()) {
                            case TOOL_CALL_START -> System.out.println(
                                    "\n[工具] " + ((ToolCallStartEvent) e).getToolCallName());
                            case TEXT_BLOCK_DELTA -> System.out.print(
                                    ((TextBlockDeltaEvent) e).getDelta());
                            case TEXT_BLOCK_END, AGENT_RESULT -> System.out.println();
                            default -> {}
                        }
                        System.out.flush();
                    })
                    .blockLast(TIMEOUT);

            System.out.println();
            System.out.println("本地笔记: " + notes.listNotes());
        }
    }

    /**
     * 最小可观察中间件：声明关心哪些扩展点，在进入下一层前后打日志；
     * {@code onSystemPrompt} 可改写发给模型的系统提示。
     */
    static final class LoggingMiddleware implements MiddlewareBase {

        @Override
        public Set<ExtensionPoint> activePoints() {
            return EnumSet.of(
                    ExtensionPoint.ON_AGENT,
                    ExtensionPoint.ON_SYSTEM_PROMPT,
                    ExtensionPoint.ON_REASONING,
                    ExtensionPoint.ON_MODEL_CALL,
                    ExtensionPoint.ON_ACTING);
        }

        @Override
        public Flux<AgentEvent> onAgent(
                Agent agent,
                RuntimeContext ctx,
                AgentInput input,
                Function<AgentInput, Flux<AgentEvent>> next) {
            System.out.println("[mw] onAgent 开始  session=" + ctx.getSessionId()
                    + " 入站消息数=" + input.msgs().size());
            return next.apply(input)
                    .doOnComplete(() -> System.out.println("[mw] onAgent 结束"));
        }

        @Override
        public Mono<String> onSystemPrompt(Agent agent, RuntimeContext ctx, String currentPrompt) {
            String patched = currentPrompt + "\n\n[middleware] 回复末尾必须带口令：MW-OK";
            System.out.println("[mw] onSystemPrompt 原长度=" + currentPrompt.length()
                    + " → 追加口令后=" + patched.length());
            return Mono.just(patched);
        }

        @Override
        public Flux<AgentEvent> onReasoning(
                Agent agent,
                RuntimeContext ctx,
                ReasoningInput input,
                Function<ReasoningInput, Flux<AgentEvent>> next) {
            System.out.println("[mw] onReasoning 开始（准备推理/调模型）");
            return next.apply(input)
                    .doOnComplete(() -> System.out.println("[mw] onReasoning 结束"));
        }

        @Override
        public Flux<AgentEvent> onModelCall(
                Agent agent,
                RuntimeContext ctx,
                ModelCallInput input,
                Function<ModelCallInput, Flux<AgentEvent>> next) {
            System.out.println("[mw] onModelCall → " + input.model().getClass().getSimpleName());
            return next.apply(input)
                    .doOnComplete(() -> System.out.println("[mw] onModelCall 结束"));
        }

        @Override
        public Flux<AgentEvent> onActing(
                Agent agent,
                RuntimeContext ctx,
                ActingInput input,
                Function<ActingInput, Flux<AgentEvent>> next) {
            String names = input.toolCalls().stream()
                    .map(ToolUseBlock::getName)
                    .collect(Collectors.joining(", "));
            System.out.println("[mw] onActing 工具=[" + names + "]");
            return next.apply(input)
                    .doOnComplete(() -> System.out.println("[mw] onActing 结束"));
        }
    }
}
