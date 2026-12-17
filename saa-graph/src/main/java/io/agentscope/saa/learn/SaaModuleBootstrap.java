package io.agentscope.saa.learn;

import com.alibaba.cloud.ai.agent.agentscope.AgentScopeAgent;
import com.alibaba.cloud.ai.graph.StateGraph;
import io.agentscope.core.ReActAgent;

/**
 * E0 — 模块脚手架：确认 SAA Graph + AgentScope 桥接依赖在 classpath 上。
 *
 * <pre>
 * cd saa-graph
 * mvn -q exec:java -Dexec.mainClass=io.agentscope.saa.learn.SaaModuleBootstrap
 * </pre>
 *
 * 注意：本模块使用官方 starter 传递的 agentscope-core 1.0.9，
 * 与仓库根目录 Harness Demo（2.1.0-beta2）隔离，避免混 classpath。
 */
public final class SaaModuleBootstrap {
    public static void main(String[] args) {
        System.out.println("=== E0 SaaModuleBootstrap ===");
        System.out.println("Java: " + System.getProperty("java.version"));
        System.out.println("StateGraph: " + StateGraph.class.getName());
        System.out.println("AgentScopeAgent: " + AgentScopeAgent.class.getName());
        System.out.println("ReActAgent: " + ReActAgent.class.getName());
        System.out.println("agentscope-core jar: " + jarOf(ReActAgent.class));
        System.out.println("saa graph-core jar: " + jarOf(StateGraph.class));
        System.out.println("saa agentscope starter jar: " + jarOf(AgentScopeAgent.class));
        System.out.println();
        System.out.println("E0 OK — 依赖就绪。下一课：E1 PureGraphDemo（纯函数最小图，无 LLM）。");
    }

    private static String jarOf(Class<?> type) {
        try {
            var loc = type.getProtectionDomain().getCodeSource().getLocation();
            return loc == null ? "(unknown)" : loc.toString();
        } catch (Exception e) {
            return "(unavailable: " + e.getMessage() + ")";
        }
    }

    private SaaModuleBootstrap() {}
}
