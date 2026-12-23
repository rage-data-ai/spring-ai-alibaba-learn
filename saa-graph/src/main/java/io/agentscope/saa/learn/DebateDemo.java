package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;

/**
 * M6 — Debate：正方 / 反方轮流发言，共享同一份辩论记录（SAA 里没有 MsgHub，用 transcript 代替），
 * 最后由裁判汇总。
 *
 * <p>对照 M3：Supervisor 是主管派工；Debate 是多方对同一议题互相回应。
 * 官方 AgentScope 示例用 MsgHub 广播消息；本课用纯 SAA {@link ReactAgent} 等价落地。
 *
 * <pre>
 * 议题 → 第1轮 正方 → 反方 → 第2轮 正方 → 反方 → 裁判
 *              ↑ 每轮都读完整 transcript
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.DebateDemo
 * </pre>
 */
public final class DebateDemo {
    private static final int ROUNDS = 2;

    public static void main(String[] args) throws GraphRunnerException {
        System.out.println("=== M6 DebateDemo ===");
        System.out.println("流程: 正方 → 反方 → … → 裁判（共享辩论记录）");
        System.out.println();

        String topic = "新产品上线前，应该先做小流量灰度，还是直接全量发布？";
        System.out.println("议题: " + topic);
        System.out.println();

        ChatModel chatModel = LearnChatModels.create();

        ReactAgent pro = ReactAgent.builder()
                .name("pro")
                .model(chatModel)
                .systemPrompt("""
                        你是正方辩手，主张「先小流量灰度」。
                        用两三句中文陈述或反驳，不要客套，不要重复对方原话。
                        """)
                .build();

        ReactAgent con = ReactAgent.builder()
                .name("con")
                .model(chatModel)
                .systemPrompt("""
                        你是反方辩手，主张「可以直接全量发布」。
                        用两三句中文陈述或反驳，不要客套，不要重复对方原话。
                        """)
                .build();

        ReactAgent judge = ReactAgent.builder()
                .name("judge")
                .model(chatModel)
                .systemPrompt("""
                        你是裁判。只根据辩论记录做裁决。
                        用两三句中文：哪一方更有说服力、理由是什么。不要展开新论点。
                        """)
                .build();

        StringBuilder transcript = new StringBuilder();

        for (int round = 1; round <= ROUNDS; round++) {
            System.out.println("--- 第 " + round + " 轮 ---");

            String proSay = speak(pro, topic, transcript, round == 1
                    ? "请做开篇陈述。"
                    : "请回应对方上一轮，并补充你的论点。");
            System.out.println("正方: " + oneLine(proSay));
            transcript.append("正方: ").append(proSay).append('\n');

            String conSay = speak(con, topic, transcript, "请回应对方，并陈述你的论点。");
            System.out.println("反方: " + oneLine(conSay));
            transcript.append("反方: ").append(conSay).append('\n');
            System.out.println();
        }

        String verdict = speak(judge, topic, transcript, "请根据以上辩论记录给出裁决。");
        System.out.println("裁判: " + oneLine(verdict));
        System.out.println();
        System.out.println("M6 OK — 共享 transcript 相当于 MsgHub；阶段 6 完成。");
        System.out.println("下一课：X1 NestedGraph（阶段 7，按需）。");
        System.exit(0);
    }

    private static String speak(ReactAgent agent, String topic, StringBuilder transcript, String turn)
            throws GraphRunnerException {
        String history = transcript.isEmpty() ? "（尚无发言）" : transcript.toString().trim();
        AssistantMessage reply = agent.call("""
                议题：%s
                辩论记录：
                %s
                %s
                """.formatted(topic, history, turn));
        return reply.getText() == null ? "" : reply.getText().trim();
    }

    private static String oneLine(String t) {
        return t == null ? "" : t.replace('\n', ' ').trim();
    }

    private DebateDemo() {}
}
