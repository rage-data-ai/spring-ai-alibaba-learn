package io.agentscope.quickstart;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.UserMessage;
import io.agentscope.harness.agent.HarnessAgent;
import java.nio.file.Path;

/**
 * Official quickstart: https://java.agentscope.io/dev/en/docs/quickstart
 *
 * <p>同一会话多轮在本地 demo 里共用一个实例，避免 journal writer 租约冲突。
 * Web 场景仍然是「每请求 build 一个、用完 close」，但同一 session 不能并发。
 */
public class FirstAgent {
    public static void main(String[] args) {
        HarnessAgent.Builder agentBuilder = HarnessAgent.builder()
                .name("note-taker")
                .agentId("note-taker")
                .sysPrompt("You are a note-taking assistant. Reply in Chinese, briefly.")
                .model(VenusModels.create())
                .workspace(Path.of(".agentscope/workspace"));

        RuntimeContext ctx = RuntimeContext.builder()
                .userId("alice")
                .sessionId("venus-zhipu")
                .build();

        try (HarnessAgent agent = agentBuilder.build()) {
            agent.call(new UserMessage("My name is Alice. I am preparing a tech talk today."), ctx)
                    .block();

            Msg reply = agent.call(
                            new UserMessage("What is my name? What am I doing today?"), ctx)
                    .block();
            System.out.println(reply.getTextContent());

            System.out.println("--- stream ---");
            agent.streamEvents(new UserMessage("List three steps to prepare for the talk."), ctx)
                    .doOnNext(event -> {
                        if (event.getType() == AgentEventType.TEXT_BLOCK_DELTA) {
                            System.out.print(((TextBlockDeltaEvent) event).getDelta());
                        } else if (event.getType() == AgentEventType.TOOL_CALL_START) {
                            System.out.println(
                                    "\n[tool] " + ((ToolCallStartEvent) event).getToolCallName());
                        }
                    })
                    .blockLast();
            System.out.println();
        }
    }
}
