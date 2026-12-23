package io.agentscope.saa.learn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.AbstractEmbeddingModel;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 方舟 {@code doubao-embedding-vision-*} 走 {@code /embeddings/multimodal}，
 * 不能用 OpenAI 兼容的 {@code /embeddings}。
 *
 * <p>文本检索按官方非对称指令：入库用 Corpus，查询用 Query。
 */
final class ArkMultimodalEmbeddingModel extends AbstractEmbeddingModel {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int DIM = 2048;
    private static final String QUERY_INS =
            "Target_modality: text.\nInstruction:为这个句子生成表示以用于检索相关文章\nQuery:";
    private static final String CORPUS_INS =
            "Instruction:Compress the text into one word.\nQuery:";

    private final String endpoint;
    private final String apiKey;
    private final String model;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    ArkMultimodalEmbeddingModel(String baseUrl, String apiKey, String model) {
        String root = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.endpoint = root + "/embeddings/multimodal";
        this.apiKey = apiKey;
        this.model = model;
    }

    @Override
    public float[] embed(Document document) {
        return embedText(document.getText(), CORPUS_INS);
    }

    @Override
    public float[] embed(String text) {
        return embedText(text, QUERY_INS);
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<Embedding> out = new ArrayList<>();
        int i = 0;
        for (String text : request.getInstructions()) {
            out.add(new Embedding(embedText(text, QUERY_INS), i++));
        }
        return new EmbeddingResponse(out);
    }

    @Override
    public int dimensions() {
        return DIM;
    }

    private float[] embedText(String text, String instructions) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("encoding_format", "float");
            body.put("instructions", instructions);
            body.put("input", List.of(Map.of("type", "text", "text", text == null ? "" : text)));
            String json = MAPPER.writeValueAsString(body);

            IOException last = null;
            for (int attempt = 1; attempt <= 8; attempt++) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                        .timeout(Duration.ofSeconds(30))
                        .header("Authorization", "Bearer " + apiKey)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json))
                        .build();
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    return parseEmbedding(response.body());
                }
                last = new IOException("Ark multimodal HTTP " + response.statusCode() + ": " + clip(response.body()));
                if (!retryable(response.statusCode(), response.body()) || attempt == 8) {
                    break;
                }
                Thread.sleep(400L * attempt);
            }
            throw last == null ? new IOException("Ark multimodal embedding failed") : last;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Ark multimodal embedding interrupted", e);
        } catch (IOException e) {
            throw new IllegalStateException("Ark multimodal embedding failed: " + e.getMessage(), e);
        }
    }

    private static float[] parseEmbedding(String body) throws IOException {
        JsonNode embedding = MAPPER.readTree(body).path("data").path("embedding");
        if (!embedding.isArray() || embedding.isEmpty()) {
            throw new IOException("Ark multimodal 响应缺少 data.embedding");
        }
        float[] vector = new float[embedding.size()];
        for (int i = 0; i < embedding.size(); i++) {
            vector[i] = (float) embedding.get(i).asDouble();
        }
        return vector;
    }

    /** 方舟该模型偶发 ModelNotOpen / 网关抖动，短暂重试。 */
    private static boolean retryable(int status, String body) {
        if (status == 429 || status >= 500) {
            return true;
        }
        return status == 404 && body != null && body.contains("ModelNotOpen");
    }

    private static String clip(String body) {
        if (body == null) {
            return "";
        }
        return body.length() <= 240 ? body : body.substring(0, 240);
    }
}
