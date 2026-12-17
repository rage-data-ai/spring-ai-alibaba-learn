package io.agentscope.quickstart;

import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.extensions.model.anthropic.AnthropicChatModel;

/** 公司 Venus 智谱 Anthropic 兼容网关。 */
final class VenusModels {
    private VenusModels() {}

    static Model create() {
        String apiKey = System.getenv("ANTHROPIC_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("请先设置环境变量 ANTHROPIC_API_KEY。");
            System.err.println("  export ANTHROPIC_API_KEY=your_api_key");
            System.exit(1);
        }
        String modelName = System.getenv("ANTHROPIC_MODEL");
        if (modelName == null || modelName.isBlank()) {
            modelName = "GLM-5.3-Flash";
        }
        return AnthropicChatModel.builder()
                .apiKey(apiKey)
                .baseUrl("https://aigateway.venusgroup.com.cn/ai/zhipu/anthropic/v1/")
                .modelName(modelName)
                .stream(true)
                .defaultOptions(GenerateOptions.builder()
                        .additionalHeader("anthropic-version", "2023-06-01")
                        .build())
                .build();
    }
}
