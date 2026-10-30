package com.yourname.radaraddon.console;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.yourname.radaraddon.RadarAddonLog;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

/**
 * 服务端模板表（PL-008 D6）：数据包 {@code data/<ns>/console_templates/*.json}，随 {@code /reload} 重读
 * （{@link ConsoleTemplateEvents} 挂到 {@code AddReloadListenerEvent}）。坏模板记一行日志后跳过，不影响别的模板。
 * 键 = 文件名（不含命名空间，第一期只有 {@code radaraddon:search_operator}）。停服清空。
 */
public final class ConsoleTemplates extends SimpleJsonResourceReloadListener {

    public static final String DIR = "console_templates";
    /** 说明书界面列出的模板（客户端没有数据包，按 ID 列；服务端找不到 → {@code NO_TEMPLATE}）。 */
    public static final List<String> BUILTIN = List.of("search_operator", "fire_control");

    private static final Gson GSON = new Gson();
    private static volatile Map<String, ConsoleTemplate> loaded = Map.of();

    public ConsoleTemplates() {
        super(GSON, DIR);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager rm, ProfilerFiller profiler) {
        Map<String, JsonElement> byId = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> e : files.entrySet()) byId.put(e.getKey().getPath(), e.getValue());
        loaded = load(byId);
    }

    /** 逐个解析校验；坏的记日志跳过。纯函数（回归测试直接调）。 */
    public static Map<String, ConsoleTemplate> load(Map<String, JsonElement> files) {
        Map<String, ConsoleTemplate> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : files.entrySet()) {
            try {
                if (e.getValue() == null || !e.getValue().isJsonObject()) throw new IllegalArgumentException("not a JSON object");
                out.put(e.getKey(), ConsoleTemplate.parse(e.getKey(), e.getValue().getAsJsonObject()));
            } catch (RuntimeException ex) {
                RadarAddonLog.warn("[console] template %s rejected: %s", e.getKey(), ex.getMessage());
            }
        }
        return Map.copyOf(out);
    }

    @Nullable
    public static ConsoleTemplate get(@Nullable String id) {
        return id == null ? null : loaded.get(id);
    }

    public static int count() {
        return loaded.size();
    }

    /** 测试 / 停服。 */
    static void set(Map<String, ConsoleTemplate> map) {
        loaded = map == null ? Map.of() : Map.copyOf(map);
    }

    static void reset() {
        loaded = Map.of();
    }
}
