package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Primary;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * X5 — Studio / Admin：本课先跑嵌入式 Studio。
 * 加上 {@code spring-ai-alibaba-studio} 后，容器里的 {@link ReactAgent} 会被 Chat UI 扫到，
 * 浏览器打开 {@code /chatui/index.html} 就能对话。
 *
 * <p>Admin 是另一套平台：Prompt / 数据集 / 评估 / Trace，需要 MySQL、Elasticsearch、
 * Nacos、Redis、RocketMQ。本课只把两边的分工讲清，不拉那一整栈。
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.StudioDemo
 * 打开 http://127.0.0.1:18081/chatui/index.html
 * </pre>
 */
@SpringBootApplication
@ComponentScan(
        basePackageClasses = StudioDemo.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = A2aDemo.class))
public class StudioDemo {
    static final String AGENT = "studio_tutor";
    static final int PORT = 18081;

    public static void main(String[] args) throws Exception {
        System.out.println("=== X5 StudioDemo ===");
        System.out.println("流程: ReactAgent Bean → Studio 扫描 → Chat UI");
        System.out.println();

        SpringApplication app = new SpringApplication(StudioDemo.class);
        app.setAdditionalProfiles("studio");
        app.setLogStartupInfo(false);
        ConfigurableApplicationContext ctx = app.run(args);

        String base = "http://127.0.0.1:" + PORT;
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

        HttpResponse<String> ui = http.send(
                HttpRequest.newBuilder(URI.create(base + "/chatui/index.html"))
                        .timeout(Duration.ofSeconds(10))
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (ui.statusCode() != 200 || ui.body() == null || !ui.body().contains("chatui")) {
            ctx.close();
            throw new IllegalStateException("Chat UI 未就绪: HTTP " + ui.statusCode());
        }
        System.out.println("[studio] GET /chatui/index.html → " + ui.statusCode());

        HttpResponse<String> apps = http.send(
                HttpRequest.newBuilder(URI.create(base + "/list-apps"))
                        .timeout(Duration.ofSeconds(10))
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        System.out.println("[studio] GET /list-apps → " + apps.body());
        if (apps.statusCode() != 200 || apps.body() == null || !apps.body().contains(AGENT)) {
            ctx.close();
            throw new IllegalStateException("Studio 没有扫到 " + AGENT);
        }

        String payload = """
                {"appName":"%s","userId":"learn","threadId":"x5-1","streaming":false,
                 "newMessage":{"messageType":"user","content":"用一句话说明 Studio 在本课里做什么？"}}
                """.formatted(AGENT);
        HttpResponse<String> run = http.send(
                HttpRequest.newBuilder(URI.create(base + "/run_sse"))
                        .timeout(Duration.ofSeconds(60))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                        .build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (run.statusCode() != 200 || run.body() == null || run.body().isBlank()) {
            ctx.close();
            throw new IllegalStateException("Studio /run_sse 失败: HTTP " + run.statusCode());
        }
        String sse = run.body().replace('\n', ' ').trim();
        if (sse.length() > 240) {
            sse = sse.substring(0, 240) + "…";
        }
        System.out.println("[studio] POST /run_sse → " + sse);
        System.out.println();
        System.out.println("[studio] 打开 " + base + "/chatui/index.html 即可和 " + AGENT + " 对话。");
        System.out.println("Admin 是独立平台，管 Prompt、评估和 Trace，本课不启动。");
        System.out.println("X5 OK — 嵌入式 Studio 已挂上 ReactAgent。学完后 Ctrl+C 结束。");
        System.out.println("下一课：B0 AgentScopeAgent 桥接。");
//
//        Thread.currentThread().join();
    }

    @Bean
    @Primary
    ChatModel chatModel() {
        return LearnChatModels.create();
    }

    @Bean
    MemorySaver memorySaver() {
        return new MemorySaver();
    }

    @Bean
    ReactAgent studioTutor(ChatModel chatModel, MemorySaver memorySaver) {
        return ReactAgent.builder()
                .name(AGENT)
                .description("课程助教，用一两句中文讲解 Studio")
                .model(chatModel)
                .saver(memorySaver)
                .instruction("""
                        你是本仓库的课程助教。用一两句中文回答。
                        本课主题是 Studio：给 ReactAgent 加一层 Chat UI，方便在浏览器里调试对话。
                        """)
                .build();
    }

    StudioDemo() {}
}
