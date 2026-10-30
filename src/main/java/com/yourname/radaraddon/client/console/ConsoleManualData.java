package com.yourname.radaraddon.client.console;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 游戏内说明书数据（{@code assets/radaraddon/console_manual/data.json}，由 {@code build_manual.py --game} 从模板生成）：
 * 两个模板的渲染图 + 编号位置 + 部件表结构，动画帧数与阶段。文字全部走语言键，这里只有结构。读一次缓存；读不到返回 null（界面只剩摆放页）。
 */
public final class ConsoleManualData {

    public static final ResourceLocation FILE = new ResourceLocation("radaraddon", "console_manual/data.json");

    public final List<ConsoleManualTemplate> templates;
    public final int fps, frames, animW, animH;
    public final List<ConsoleManualScenario> scenarios;

    private static ConsoleManualData cached;
    private static boolean tried;

    private ConsoleManualData(List<ConsoleManualTemplate> templates, int fps, int frames, int animW, int animH, List<ConsoleManualScenario> scenarios) {
        this.templates = templates;
        this.fps = fps;
        this.frames = frames;
        this.animW = animW;
        this.animH = animH;
        this.scenarios = scenarios;
    }

    @Nullable
    public static ConsoleManualData get() {
        if (tried) return cached;
        tried = true;
        try (Reader r = Minecraft.getInstance().getResourceManager().openAsReader(FILE)) {
            cached = parse(JsonParser.parseReader(r).getAsJsonObject());
        } catch (Exception e) {
            com.yourname.radaraddon.RadarAddonLog.warn("console manual data unreadable: {}", e.toString());
            cached = null;
        }
        return cached;
    }

    static ConsoleManualData parse(JsonObject o) {
        List<ConsoleManualTemplate> tpls = new ArrayList<>();
        for (JsonElement te : o.getAsJsonArray("templates")) {
            JsonObject t = te.getAsJsonObject();
            List<ConsoleManualShot> shots = new ArrayList<>();
            for (JsonElement se : t.getAsJsonArray("shots")) {
                JsonObject s = se.getAsJsonObject();
                Map<String, float[]> marks = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> m : s.getAsJsonObject("marks").entrySet()) {
                    JsonArray a = m.getValue().getAsJsonArray();
                    marks.put(m.getKey(), new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat()});
                }
                shots.add(new ConsoleManualShot(s.get("key").getAsString(), new ResourceLocation("radaraddon", s.get("tex").getAsString()),
                        s.get("w").getAsInt(), s.get("h").getAsInt(), marks));
            }
            List<ConsoleManualRow> rows = new ArrayList<>();
            for (JsonElement re : t.getAsJsonArray("rows")) {
                JsonObject r = re.getAsJsonObject();
                List<ConsoleManualWire> wires = new ArrayList<>();
                for (JsonElement we : r.getAsJsonArray("wires")) {
                    JsonArray w = we.getAsJsonArray();
                    wires.add(new ConsoleManualWire(w.get(0).getAsString(), w.get(1).getAsInt() != 0, w.get(2).getAsString()));
                }
                rows.add(new ConsoleManualRow(r.get("n").getAsInt(), r.get("id").getAsString(), r.get("label").getAsString(),
                        r.get("type").getAsString(), r.get("col").getAsInt(), r.get("kind").getAsString(), wires));
            }
            tpls.add(new ConsoleManualTemplate(t.get("id").getAsString(), shots, rows));
        }
        JsonObject a = o.getAsJsonObject("anim");
        List<ConsoleManualScenario> sc = new ArrayList<>();
        for (JsonElement se : a.getAsJsonArray("scenarios")) {
            JsonObject s = se.getAsJsonObject();
            JsonArray p = s.getAsJsonArray("phases");
            float[] ph = new float[p.size()];
            for (int i = 0; i < ph.length; i++) ph[i] = p.get(i).getAsFloat();
            sc.add(new ConsoleManualScenario(s.get("id").getAsString(), ph));
        }
        return new ConsoleManualData(tpls, a.get("fps").getAsInt(), a.get("frames").getAsInt(), a.get("w").getAsInt(), a.get("h").getAsInt(), sc);
    }

    /** 动画第 i 帧贴图。 */
    public static ResourceLocation frame(String scenario, int i) {
        return new ResourceLocation("radaraddon", String.format(java.util.Locale.ROOT, "textures/gui/console_manual/anim/%s_%02d.png", scenario, i));
    }
}
