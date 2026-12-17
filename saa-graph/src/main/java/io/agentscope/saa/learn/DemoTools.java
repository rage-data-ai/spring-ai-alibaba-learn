package io.agentscope.saa.learn;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 演示工具：本地笔记（A3 / S2 共用）。 */
final class DemoTools {
    private final Map<String, String> notes = new ConcurrentHashMap<>();

    @Tool(description = "保存一条笔记。title 为标题，content 为内容。")
    String saveNote(
            @ToolParam(description = "笔记标题") String title,
            @ToolParam(description = "笔记内容") String content) {
        System.out.println("[tool] saveNote title=" + title);
        notes.put(title, content);
        return "已保存笔记：" + title;
    }

    @Tool(description = "按标题读取笔记内容。")
    String readNote(@ToolParam(description = "笔记标题") String title) {
        System.out.println("[tool] readNote title=" + title);
        String content = notes.get(title);
        return content == null ? "没有找到标题为「" + title + "」的笔记" : content;
    }

    @Tool(description = "列出全部笔记标题与内容。")
    String listNotes() {
        System.out.println("[tool] listNotes");
        if (notes.isEmpty()) {
            return "（暂无笔记）";
        }
        StringBuilder sb = new StringBuilder();
        notes.forEach((k, v) -> sb.append("- ").append(k).append(": ").append(v).append('\n'));
        return sb.toString().trim();
    }

    // 不要写「需人工确认」——那会让模型改成口头询问，跳过工具调用；确认由 HITL Hook 做。
    @Tool(description = "删除全部笔记。")
    String wipeAllNotes() {
        System.out.println("[tool] wipeAllNotes executed");
        int n = notes.size();
        notes.clear();
        return "已删除 " + n + " 条笔记";
    }

    void seed(String title, String content) {
        notes.put(title, content);
    }

    String snapshot() {
        return notes.isEmpty() ? "（空）" : notes.toString();
    }
}
