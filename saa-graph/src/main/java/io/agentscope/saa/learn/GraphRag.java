package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.AbstractEmbeddingModel;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncEdgeAction.edge_async;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

/**
 * X2 — RAG 进图：先把知识写入 {@link SimpleVectorStore}，图上
 * {@code retrieve} 做向量检索（不调聊天模型），命中再 {@code generate}。
 *
 * <pre>
 * START → retrieve ──hit──→ generate → END
 *                  └──miss→ miss     → END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphRag
 * </pre>
 */
public final class GraphRag {
    public static void main(String[] args) throws GraphStateException {
        System.out.println("=== X2 GraphRag ===");
        System.out.println("流程: retrieve → generate / miss");
        System.out.println();

        ChatModel chatModel = LearnChatModels.create();
        ChatClient chat = ChatClient.builder(chatModel).build();

        EmbeddingModel embedding = createEmbedding();
        VectorStore store = SimpleVectorStore.builder(embedding).build();
        seed(store);
        System.out.println();

        CompiledGraph graph = buildGraph(store, chat, hitThreshold(embedding));

        runOnce(graph, "StateGraph 编译之后怎么执行？");
        System.out.println();
        runOnce(graph, "今天中午食堂吃什么？");

        System.out.println();
        System.out.println("X2 OK — retrieve 只查向量库；命中才调 LLM 生成。");
        System.out.println("下一课：X3 GraphMcp。");
        System.exit(0);
    }

    private static CompiledGraph buildGraph(VectorStore store, ChatClient chat, double hitThreshold)
            throws GraphStateException {
        return new StateGraph("rag", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("question", new ReplaceStrategy());
            keys.put("context", new ReplaceStrategy());
            keys.put("hits", new ReplaceStrategy());
            keys.put("answer", new ReplaceStrategy());
            return keys;
        })
                .addNode("retrieve", node_async(state -> {
                    String question = state.value("question", String.class).orElse("");
                    List<Document> candidates = store.similaritySearch(SearchRequest.builder()
                            .query(question)
                            .topK(3)
                            .similarityThresholdAll()
                            .build());
                    List<Document> docs = candidates.stream()
                            .filter(d -> d.getScore() != null && d.getScore() >= hitThreshold)
                            .toList();
                    List<String> titles = docs.stream()
                            .map(d -> String.valueOf(d.getMetadata().getOrDefault("title", d.getId())))
                            .toList();
                    String context = docs.stream()
                            .map(Document::getText)
                            .collect(Collectors.joining("\n"));
                    if (docs.isEmpty()) {
                        String best = candidates.isEmpty()
                                ? "无候选"
                                : candidates.get(0).getMetadata().getOrDefault("title", "?")
                                        + "(" + formatScore(candidates.get(0).getScore()) + ")";
                        System.out.println("[node] retrieve → 未命中，最高 " + best);
                    } else {
                        String shown = docs.stream()
                                .map(d -> d.getMetadata().getOrDefault("title", d.getId())
                                        + "(" + formatScore(d.getScore()) + ")")
                                .collect(Collectors.joining(", "));
                        System.out.println("[node] retrieve → " + shown);
                    }
                    return Map.of(
                            "hits", titles,
                            "context", context);
                }))
                .addNode("generate", node_async(state -> {
                    String question = state.value("question", String.class).orElse("");
                    String context = state.value("context", String.class).orElse("");
                    System.out.println("[node] generate ← 带着检索片段调 LLM");
                    String answer = chat.prompt()
                            .system("""
                                    你是助教。必须依据「资料」用一两句中文回答。
                                    资料没有的内容不要编造。
                                    """)
                            .user("资料：\n" + context + "\n\n问题：" + question)
                            .call()
                            .content();
                    return Map.of("answer", answer == null ? "" : answer);
                }))
                .addNode("miss", node_async(state -> {
                    System.out.println("[node] miss → 不调 LLM");
                    return Map.of("answer", "知识库没有相关资料，无法回答。");
                }))
                .addEdge(START, "retrieve")
                .addConditionalEdges(
                        "retrieve",
                        edge_async(state -> {
                            Object hits = state.value("hits").orElse(List.of());
                            boolean empty = !(hits instanceof List<?> list) || list.isEmpty();
                            return empty ? "miss" : "hit";
                        }),
                        Map.of("hit", "generate", "miss", "miss"))
                .addEdge("generate", END)
                .addEdge("miss", END)
                .compile();
    }

    private static void seed(VectorStore store) {
        List<Document> docs = List.of(
                doc("stategraph",
                        "StateGraph 用节点和边描述有状态工作流。compile 得到 CompiledGraph 之后，用 invoke 或 stream 执行。"),
                doc("reactagent",
                        "ReactAgent 是 Spring AI Alibaba 的 ReAct Agent，内部跑在 Graph Runtime 上，支持工具调用和人工确认。"),
                doc("keystrategy",
                        "KeyStrategy 决定多个节点写同一个 state key 时如何合并：ReplaceStrategy 覆盖，AppendStrategy 追加。"),
                doc("nestedgraph",
                        "嵌套图把一段子拓扑先 compile，再用 addNode 挂进父图，父图把它当成一个节点。"),
                doc("rag",
                        "RAG 先检索外部知识，再把命中片段放进提示词，让模型依据资料回答，而不是只靠训练记忆。"));
        store.add(docs);
        System.out.println("[kb] SimpleVectorStore 写入 " + docs.size() + " 篇");
    }

    private static Document doc(String title, String text) {
        return Document.builder().text(text).metadata("title", title).build();
    }

    /**
     * 有 {@code OPENAI_EMBEDDING_MODEL} 时走 OpenAI 兼容 Embedding。
     * Key / URL 默认跟聊天同一套 {@code OPENAI_*}；嵌入服务不在同一网关时再填
     * {@code OPENAI_EMBEDDING_API_KEY} / {@code OPENAI_EMBEDDING_BASE_URL}。
     */
    private static EmbeddingModel createEmbedding() {
        String embeddingModel = LearnChatModels.env("OPENAI_EMBEDDING_MODEL");
        String apiKey = LearnChatModels.env("OPENAI_EMBEDDING_API_KEY");
        if (apiKey == null) {
            apiKey = LearnChatModels.env("OPENAI_API_KEY");
        }
        if (embeddingModel != null && apiKey != null) {
            String baseUrl = LearnChatModels.env("OPENAI_EMBEDDING_BASE_URL");
            if (baseUrl == null) {
                baseUrl = LearnChatModels.env("OPENAI_BASE_URL");
            }
            if (baseUrl == null) {
                baseUrl = "https://ark.cn-beijing.volces.com/api/v3";
            }
            if (useArkMultimodal(embeddingModel, baseUrl)) {
                System.out.println("[embed] 方舟多模态 → " + embeddingModel + " @ " + baseUrl + "/embeddings/multimodal");
                return new ArkMultimodalEmbeddingModel(baseUrl, apiKey, embeddingModel);
            }
            System.out.println("[embed] OpenAI 兼容 → " + embeddingModel + " @ " + baseUrl);
            return OpenAiEmbeddingModel.builder()
                    .options(OpenAiEmbeddingOptions.builder()
                            .baseUrl(baseUrl)
                            .apiKey(apiKey)
                            .model(embeddingModel)
                            .build())
                    .build();
        }
        System.out.println("[embed] 本地哈希向量（未配置 OPENAI_EMBEDDING_MODEL）");
        return new HashingEmbeddingModel();
    }

    /** 哈希向量相关分大约 0.27+；方舟多模态相关分大约 0.62，无关大约 0.19。 */
    private static double hitThreshold(EmbeddingModel embedding) {
        return embedding instanceof HashingEmbeddingModel ? 0.24 : 0.40;
    }

    private static boolean useArkMultimodal(String model, String baseUrl) {
        String flag = LearnChatModels.env("OPENAI_EMBEDDING_MULTIMODAL");
        if (flag != null) {
            return Boolean.parseBoolean(flag);
        }
        return model.contains("embedding-vision")
                || (baseUrl != null && baseUrl.contains("volces.com") && model.contains("embedding-vision"));
    }

    private static String formatScore(Double score) {
        return score == null ? "?" : String.format(Locale.ROOT, "%.2f", score);
    }

    private static void runOnce(CompiledGraph graph, String question) {
        System.out.println("---");
        System.out.println("Q: " + question);
        OverAllState result = graph.invoke(Map.of("question", question))
                .orElseThrow(() -> new IllegalStateException("empty state"));
        System.out.println("hits   = " + result.value("hits").orElse(List.of()));
        System.out.println("answer = " + result.value("answer").orElse(""));
    }

    /**
     * 教学用向量：按词 / 汉字 n-gram 哈希到固定维度再 L2 归一化。
     * 形状与真 Embedding 相同，语义精度低于专用模型。
     */
    static final class HashingEmbeddingModel extends AbstractEmbeddingModel {
        private static final int DIM = 512;

        @Override
        public float[] embed(Document document) {
            return hash(document.getText());
        }

        @Override
        public EmbeddingResponse call(EmbeddingRequest request) {
            List<Embedding> out = new ArrayList<>();
            int i = 0;
            for (String text : request.getInstructions()) {
                out.add(new Embedding(hash(text), i++));
            }
            return new EmbeddingResponse(out);
        }

        @Override
        public int dimensions() {
            return DIM;
        }

        private static float[] hash(String raw) {
            float[] v = new float[DIM];
            if (raw == null || raw.isBlank()) {
                return v;
            }
            String text = raw.toLowerCase(Locale.ROOT);
            for (String tok : text.split("[^a-z0-9]+")) {
                if (tok.length() >= 2) {
                    add(v, tok, 2.4f);
                }
            }
            StringBuilder han = new StringBuilder();
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                    han.append(c);
                } else if (han.length() > 0) {
                    addHan(v, han.toString());
                    han.setLength(0);
                }
            }
            if (han.length() > 0) {
                addHan(v, han.toString());
            }
            double norm = 0;
            for (float x : v) {
                norm += x * x;
            }
            if (norm > 0) {
                float inv = (float) (1.0 / Math.sqrt(norm));
                for (int i = 0; i < v.length; i++) {
                    v[i] *= inv;
                }
            }
            return v;
        }

        private static void addHan(float[] v, String han) {
            for (int i = 0; i < han.length(); i++) {
                add(v, han.substring(i, i + 1), 0.35f);
                if (i + 1 < han.length()) {
                    add(v, han.substring(i, i + 2), 1.5f);
                }
            }
        }

        private static void add(float[] v, String feature, float weight) {
            v[Math.floorMod(feature.hashCode(), DIM)] += weight;
        }
    }

    private GraphRag() {}
}
