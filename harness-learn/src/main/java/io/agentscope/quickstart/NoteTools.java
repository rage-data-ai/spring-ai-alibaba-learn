package io.agentscope.quickstart;

import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 自定义工具示例。
 *
 * <p>{@code @ToolParam(name=...)} 必须写明参数名：Java 编译后默认不保留形参名。
 */
public class NoteTools {
    private final List<String> notes = new CopyOnWriteArrayList<>();

    @Tool(
            name = "get_current_time",
            description = "Return the current time in an IANA timezone.",
            readOnly = true,
            concurrencySafe = true)
    public String getCurrentTime(
            @ToolParam(name = "timezone", description = "IANA timezone, e.g. Asia/Shanghai")
                    String timezone) {
        return LocalDateTime.now(ZoneId.of(timezone))
                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    }

    @Tool(name = "add_note", description = "Save a short note for later recall.")
    public String addNote(
            @ToolParam(name = "content", description = "Note text to save") String content) {
        notes.add(content);
        return "saved #" + notes.size() + ": " + content;
    }

    @Tool(
            name = "list_notes",
            description = "List all saved notes in order.",
            readOnly = true,
            concurrencySafe = true)
    public String listNotes() {
        if (notes.isEmpty()) {
            return "(no notes yet)";
        }
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < notes.size(); i++) {
            lines.add((i + 1) + ". " + notes.get(i));
        }
        return String.join("\n", lines);
    }

    /** 危险操作：供 PermissionDemo 演示 ASK 确认。 */
    @Tool(name = "wipe_all_notes", description = "Delete ALL saved notes. This is destructive.")
    public String wipeAllNotes() {
        int n = notes.size();
        notes.clear();
        return "wiped " + n + " notes";
    }
}
