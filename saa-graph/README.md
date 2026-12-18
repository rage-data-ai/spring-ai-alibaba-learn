# saa-graph

Spring AI Alibaba Graph 学习模块（与 `harness-learn` 并列）。

IDEA：打开仓库根 `spring-ai-alibaba-learn/pom.xml` → Maven Reload。

```bash
# 仓库根目录
mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.SaaModuleBootstrap
mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.PureGraphDemo

# A1：.env 填 OPENAI_API_KEY / OPENAI_BASE_URL / OPENAI_MODEL（OpenAI 兼容）
mvn -q -pl saa-graph exec:java -Dexec.mainClass=io.agentscope.saa.learn.GraphLlmDemo
```

路线见 `LEARNING-SPRING-AI-ALIBABA.md`。
