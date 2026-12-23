package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.a2a.A2aRemoteAgent;
import com.alibaba.cloud.ai.graph.agent.a2a.AgentCardProvider;
import com.alibaba.cloud.ai.graph.agent.a2a.AgentCardWrapper;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;

/**
 * X4 — A2A + Nacos：本地 {@link ReactAgent} 由 Boot starter 导出成 A2A 服务，
 * 卡片注册到 Nacos；客户端用 {@link AgentCardProvider} 发现后再走
 * {@link A2aRemoteAgent} 远程调用，并可以把远程 Agent 挂进本地图。
 *
 * <pre>
 * GET /.well-known/agent.json
 * POST /a2a   JSON-RPC message/send
 *
 * 注册: course_tutor → Nacos
 * 发现: AgentCardProvider.getAgentCard("course_tutor")
 * 调用: A2aRemoteAgent.invoke
 * 进图: START → course_tutor → END
 * </pre>
 *
 * <pre>
 * mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.A2aDemo
 * </pre>
 */
@SpringBootApplication
@ComponentScan(
        basePackageClasses = A2aDemo.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = StudioDemo.class))
public class A2aDemo {
    static final String AGENT = "course_tutor";
    static final int HTTP_PORT = 18080;
    static final String CARD_URL = "http://127.0.0.1:" + HTTP_PORT + "/.well-known/agent.json";
    static final String NACOS_IMAGE = "nacos/nacos-server:v3.3.0";
    static final String NACOS_CONTAINER = "saa-learn-nacos";
    static final Path NACOS_HOME = Path.of("/tmp/saa-nacos/nacos");

    public static void main(String[] args) throws Exception {
        System.out.println("=== X4 A2aDemo ===");
        System.out.println("流程: Boot 导出 ReactAgent → Nacos 注册/发现 → A2aRemoteAgent");
        System.out.println();

        System.setProperty("nacos.logging.default.config.enabled", "false");
        ensureLocalNacos();

        SpringApplication app = new SpringApplication(A2aDemo.class);
        app.setLogStartupInfo(false);
        ConfigurableApplicationContext ctx = app.run(args);
        try {
            runLesson(ctx);
        } finally {
            ctx.close();
        }
        System.exit(0);
    }

    @Bean
    ChatModel chatModel() {
        return LearnChatModels.create();
    }

    @Bean
    ReactAgent courseTutor(ChatModel chatModel) {
        return ReactAgent.builder()
                .name(AGENT)
                .description("课程助教，用一两句中文讲解本仓库课程")
                .model(chatModel)
                .instruction("""
                        你是本仓库的课程助教。用一两句中文回答。
                        本课主题是 A2A：智能体先出示 AgentCard，再通过 JSON-RPC 互相调用；
                        Nacos 负责按名字找到对方的地址。
                        """)
                .outputKey("answer")
                .build();
    }

    private static void runLesson(ConfigurableApplicationContext ctx) throws Exception {
        ReactAgent local = ctx.getBean(ReactAgent.class);
        AgentCardProvider cards = ctx.getBean(AgentCardProvider.class);

        System.out.println("[local] ReactAgent Bean → " + local.name());
        var localReply = local.call("用一句话说明本课在学什么？");
        System.out.println("[local] " + localReply.getText());
        System.out.println();

        String wellKnown = httpGet(CARD_URL);
        System.out.println("[a2a] GET /.well-known/agent.json");
        System.out.println("[a2a] card = " + compact(wellKnown));
        System.out.println();

        AgentCardWrapper discovered = waitForCard(cards, AGENT);
        System.out.println("[nacos] 发现 " + discovered.name() + " → " + discovered.url());
        System.out.println("[nacos] provider = " + cards.getClass().getSimpleName());
        System.out.println();

        A2aRemoteAgent remote = A2aRemoteAgent.builder()
                .name(AGENT)
                .description("课程助教远程代理")
                .agentCardProvider(cards)
                .instruction("{input}")
                .build();

        System.out.println("[remote] A2aRemoteAgent.invoke → POST /a2a");
        // 框架非流式调用会把 URL 和 JSON-RPC 正文打到 stdout，学习输出里先收起来。
        PrintStream originalOut = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        OverAllState remoteState;
        try {
            remoteState = remote.invoke("远程调用时，Nacos 在 A2A 里负责什么？")
                    .orElseThrow(() -> new IllegalStateException("远程调用没有返回状态"));
        } finally {
            System.setOut(originalOut);
        }
        Object remoteValue = remoteState.value(remote.getOutputKey()).orElse("");
        String remoteText;
        if (remoteValue instanceof AssistantMessage message) {
            remoteText = message.getText();
        } else {
            // A2A Server 用 String.valueOf 把 outputKey 写进 artifact；answer 存的是 AssistantMessage。
            String raw = remoteValue == null ? "" : remoteValue.toString().trim();
            int from = raw.indexOf("textContent=");
            if (raw.startsWith("AssistantMessage") && from >= 0) {
                int start = from + "textContent=".length();
                int end = raw.indexOf(", metadata=", start);
                remoteText = raw.substring(start, end < 0 ? raw.length() : end).trim();
            } else {
                remoteText = raw;
            }
        }
        System.out.println("[remote] " + remoteText);
        System.out.println();

        CompiledGraph graph = buildGraph(remote);
        originalOut = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        OverAllState graphState;
        try {
            graphState = graph.invoke(Map.of("input", "把远程 Agent 挂进本地图时，图节点看见的是什么？"))
                    .orElseThrow(() -> new IllegalStateException("图执行没有返回状态"));
        } finally {
            System.setOut(originalOut);
        }
        Object graphValue = graphState.value("output").orElse("");
        String graphText;
        if (graphValue instanceof AssistantMessage message) {
            graphText = message.getText();
        } else {
            String raw = graphValue == null ? "" : graphValue.toString().trim();
            int from = raw.indexOf("textContent=");
            if (raw.startsWith("AssistantMessage") && from >= 0) {
                int start = from + "textContent=".length();
                int end = raw.indexOf(", metadata=", start);
                graphText = raw.substring(start, end < 0 ? raw.length() : end).trim();
            } else {
                graphText = raw;
            }
        }
        System.out.println("[graph] START → " + AGENT + " → END");
        System.out.println("[graph] " + graphText);
        System.out.println();
        System.out.println("X4 OK — 远程 Agent 经 Nacos 发现后，既能直接 invoke，也能当图节点。");
        System.out.println("下一课：X5 Studio / Admin。");
    }

    private static CompiledGraph buildGraph(A2aRemoteAgent remote) throws GraphStateException {
        return new StateGraph("a2a", () -> {
            Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> keys = new HashMap<>();
            keys.put("input", new ReplaceStrategy());
            keys.put("output", new ReplaceStrategy());
            return keys;
        })
                .addNode(AGENT, remote.asNode())
                .addEdge(START, AGENT)
                .addEdge(AGENT, END)
                .compile();
    }

    private static AgentCardWrapper waitForCard(AgentCardProvider cards, String name) throws InterruptedException {
        Exception last = null;
        for (int i = 0; i < 30; i++) {
            try {
                AgentCardWrapper card = cards.getAgentCard(name);
                if (card != null && card.url() != null && !card.url().isBlank()) {
                    return card;
                }
            } catch (Exception e) {
                last = e;
            }
            TimeUnit.SECONDS.sleep(1);
        }
        throw new IllegalStateException("Nacos 里还没有发现 " + name
                + (last == null ? "" : "：" + last.getMessage()), last);
    }

    private static String httpGet(String url) throws Exception {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            throw new IllegalStateException("GET " + url + " → HTTP " + response.statusCode());
        }
        return response.body();
    }

    private static String compact(String json) {
        return json == null ? "" : json.replaceAll("\\s+", " ").trim();
    }

    private static void ensureLocalNacos() throws Exception {
        if (portOpen("127.0.0.1", 8848)) {
            System.out.println("[nacos] 127.0.0.1:8848 已就绪");
            return;
        }
        if (Files.isRegularFile(NACOS_HOME.resolve("bin/startup.sh"))) {
            System.out.println("[nacos] 未检测到 8848，启动本地 " + NACOS_HOME);
            Process process = new ProcessBuilder("sh", "bin/startup.sh", "-m", "standalone")
                    .directory(NACOS_HOME.toFile())
                    .redirectErrorStream(true)
                    .start();
            process.getInputStream().readAllBytes();
            waitUntilNacosReady("[nacos] 8848 就绪",
                    "本地 Nacos 启动超时。查看: " + NACOS_HOME.resolve("logs/startup.log"));
            return;
        }
        System.out.println("[nacos] 未检测到 8848，尝试用 Docker 启动 " + NACOS_CONTAINER);
        if (!commandOk("docker", "info")) {
            throw new IllegalStateException("请先启动 Docker，或把 Nacos 3.x 开在 127.0.0.1:8848");
        }
        if (commandOk("docker", "inspect", NACOS_CONTAINER)) {
            run("docker", "start", NACOS_CONTAINER);
        } else {
            if (!commandOk("docker", "image", "inspect", NACOS_IMAGE)) {
                System.out.println("[nacos] 拉取镜像 " + NACOS_IMAGE);
                run("docker", "pull", NACOS_IMAGE);
            }
            run("docker", "run", "-d",
                    "--name", NACOS_CONTAINER,
                    "-e", "MODE=standalone",
                    "-e", "NACOS_AUTH_ENABLE=false",
                    "-e", "NACOS_AUTH_TOKEN=SecretKey012345678901234567890123456789012345678901234567890123456789",
                    "-e", "NACOS_AUTH_IDENTITY_KEY=serverIdentity",
                    "-e", "NACOS_AUTH_IDENTITY_VALUE=security",
                    "-p", "8848:8848",
                    "-p", "9848:9848",
                    NACOS_IMAGE);
        }
        waitUntilNacosReady("[nacos] Docker 已启动，8848 就绪",
                "Nacos 启动超时。可查看: docker logs " + NACOS_CONTAINER);
    }

    private static void waitUntilNacosReady(String readyMessage, String timeoutMessage) throws InterruptedException {
        for (int i = 0; i < 60; i++) {
            if (portOpen("127.0.0.1", 8848) && nacosReady()) {
                System.out.println(readyMessage);
                return;
            }
            TimeUnit.SECONDS.sleep(2);
        }
        throw new IllegalStateException(timeoutMessage);
    }

    private static boolean nacosReady() {
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:8848/nacos/v1/console/health/readiness"))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return response.statusCode() < 500;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean portOpen(String host, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 400);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean commandOk(String... command) {
        try {
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();
            process.getInputStream().readAllBytes();
            return process.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static void run(String... command) throws Exception {
        Process process = new ProcessBuilder(command)
                .inheritIO()
                .start();
        int code = process.waitFor();
        if (code != 0) {
            throw new IllegalStateException(String.join(" ", command) + " 退出码 " + code);
        }
    }

    A2aDemo() {}
}
