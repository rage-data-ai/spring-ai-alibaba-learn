package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.dashscope.api.DashScopeApi;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 学习用 ChatModel 工厂。
 * <p>
 * 优先级：OpenAI 兼容 → DashScope → Anthropic 兼容。
 * 密钥：环境变量优先，否则读仓库根目录 {@code .env} / {@code .env.local}。
 * <p>
 * OpenAI 兼容（方舟等同一套）：{@code OPENAI_API_KEY} / {@code OPENAI_BASE_URL} / {@code OPENAI_MODEL}。
 */
final class LearnChatModels {
    private static final Map<String, String> DOT_ENV = loadDotEnv();

    private LearnChatModels() {}

    static ChatModel create() {
        String openaiKey = env("OPENAI_API_KEY");
        if (openaiKey != null) {
            String model = env("OPENAI_MODEL");
            if (model == null) {
                model = "deepseek-v4-flash-ga-260731";
            }
            String baseUrl = env("OPENAI_BASE_URL");
            if (baseUrl == null) {
                baseUrl = "https://ark.cn-beijing.volces.com/api/v3";
            }
            System.out.println("[model] OpenAI 兼容 → " + model + " @ " + baseUrl);
            return OpenAiChatModel.builder()
                    .options(OpenAiChatOptions.builder()
                            .baseUrl(baseUrl)
                            .apiKey(openaiKey)
                            .model(model)
                            .maxTokens(1024)
                            .build())
                    .build();
        }

        String dash = env("AI_DASHSCOPE_API_KEY");
        if (dash != null) {
            System.out.println("[model] DashScope (AI_DASHSCOPE_API_KEY)");
            return DashScopeChatModel.builder()
                    .dashScopeApi(DashScopeApi.builder().apiKey(dash).build())
                    .build();
        }

        String anthropic = env("ANTHROPIC_API_KEY");
        if (anthropic != null) {
            String modelName = env("ANTHROPIC_MODEL");
            if (modelName == null) {
                modelName = "GLM-5.3-Flash";
            }
            String baseUrl = env("ANTHROPIC_BASE_URL");
            if (baseUrl == null) {
                baseUrl = "https://aigateway.venusgroup.com.cn/ai/zhipu/anthropic/v1/";
            }
            System.out.println("[model] Anthropic 兼容 → " + modelName);
            System.out.println("[model] 提示: ReactAgent.instruction 含 {占位符} 时 Anthropic 会 ClassCast；"
                    + "SeqPipeline/P 线请用 OPENAI_*（勿写成 ; OPENAI_）。");
            var client = AnthropicOkHttpClient.builder()
                    .apiKey(anthropic)
                    .baseUrl(baseUrl)
                    .build();
            return AnthropicChatModel.builder()
                    .anthropicClient(client)
                    .options(AnthropicChatOptions.builder()
                            .model(modelName)
                            .maxTokens(1024)
                            .httpHeaders(Map.of("anthropic-version", "2023-06-01"))
                            .build())
                    .build();
        }

        System.err.println("请在仓库根目录 .env 配置其一：");
        System.err.println("  OPENAI_API_KEY=...           # OpenAI 兼容（方舟等同此）");
        System.err.println("  OPENAI_BASE_URL=https://ark.cn-beijing.volces.com/api/v3");
        System.err.println("  OPENAI_MODEL=deepseek-v4-flash-ga-260731");
        System.err.println("  或 AI_DASHSCOPE_API_KEY=... / ANTHROPIC_API_KEY=...");
        System.exit(1);
        return null;
    }

    private static String env(String name) {
        String v = System.getenv(name);
        if (v != null && !v.isBlank()) {
            return v;
        }
        v = DOT_ENV.get(name);
        return (v == null || v.isBlank()) ? null : v;
    }

    private static Map<String, String> loadDotEnv() {
        Map<String, String> map = new HashMap<>();
        for (Path file : candidateEnvFiles()) {
            if (!Files.isRegularFile(file)) {
                continue;
            }
            try {
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                for (String raw : lines) {
                    String line = raw.trim();
                    if (line.isEmpty() || line.startsWith("#")) {
                        continue;
                    }
                    // 误写成 "; OPENAI_API_KEY=..." 时去掉前导 ;，避免 silent 落到 Anthropic。
                    if (line.startsWith(";")) {
                        String rest = line.substring(1).trim();
                        if (rest.startsWith("OPENAI_")) {
                            System.out.println("[model] 警告: 已忽略行首 ';' → " + rest.split("=", 2)[0]);
                            line = rest;
                        } else {
                            continue;
                        }
                    }
                    int eq = line.indexOf('=');
                    if (eq <= 0) {
                        continue;
                    }
                    String key = line.substring(0, eq).trim();
                    String value = line.substring(eq + 1).trim();
                    if ((value.startsWith("\"") && value.endsWith("\""))
                            || (value.startsWith("'") && value.endsWith("'"))) {
                        value = value.substring(1, value.length() - 1);
                    }
                    map.putIfAbsent(key, value);
                }
                System.out.println("[model] loaded secrets from " + file.toAbsolutePath().normalize());
            } catch (IOException e) {
                System.err.println("[model] 读取失败 " + file + ": " + e.getMessage());
            }
        }
        return map;
    }

    private static List<Path> candidateEnvFiles() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        Path root = cwd.getFileName() != null && "saa-graph".equals(cwd.getFileName().toString())
                ? cwd.getParent()
                : cwd;
        return List.of(
                        root.resolve(".env"),
                        root.resolve(".env.local"),
                        cwd.resolve(".env"),
                        cwd.resolve(".env.local"))
                .stream()
                .map(Path::toAbsolutePath)
                .map(Path::normalize)
                .distinct()
                .toList();
    }
}
