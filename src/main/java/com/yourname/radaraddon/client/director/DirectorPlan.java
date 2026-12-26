package com.yourname.radaraddon.client.director;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.yourname.radaraddon.client.director.DirectorJson.*;

record DirectorPlan(String takeId, int fps, boolean audio, List<DirectorShot> shots) {
    static DirectorPlan load(Path file) throws IOException {
        JsonObject plan;
        try (JsonReader r = open(file, 512 * 1024)) {
            plan = object(JsonParser.parseReader(r), "plan");
            check(r.peek() == JsonToken.END_DOCUMENT, "plan EOF");
        }
        integer(plan, "schemaVersion", 2, 2);
        String id = id(plan, "takeId");
        JsonObject out = object(plan.get("output"), "output");
        check(!bool(out, "subtitles"), "output.subtitles");
        rejectCaptions(plan, out, 0);
        int fps = integer(out, "fps", 1, 120);
        integer(out, "width", 1, 8192);
        integer(out, "height", 1, 8192);
        boolean audio = bool(out, "audio");
        Map<String, DirectorLens> lenses = new HashMap<>();
        for (JsonElement item : array(plan, "cameras", 1, 64)) {
            JsonObject cam = object(item, "camera");
            String camId = id(cam, "camId");
            check(lenses.put(camId, DirectorLens.parse(cam)) == null, "重复机位 " + camId);
        }
        List<DirectorShot> shots = new ArrayList<>();
        int previous = 0;
        double total = 0;
        for (JsonElement item : array(plan, "timeline", 1, 64)) {
            JsonObject cut = object(item, "timeline");
            String cam = id(cut, "camId");
            check(lenses.containsKey(cam), "未知机位 " + cam);
            int start = integer(cut, "startTick", previous, Integer.MAX_VALUE - 1);
            int end = integer(cut, "endTick", start + 1, Integer.MAX_VALUE);
            double speed = number(cut, "speed", .25, 4, 1);
            double seconds = (end - start) / (20 * speed);
            double fades = number(cut, "fadeInSec", 0, 32, 0) + number(cut, "fadeOutSec", 0, 32, 0);
            check(fades <= seconds + 1e-8, cam + " fade");
            if (cut.has("pacingTag"))
                check(Set.of("quiet_build", "whip_cut", "impact_hold").contains(text(cut, "pacingTag")), "pacingTag");
            shots.add(new DirectorShot(cam, start, end, lenses.get(cam)));
            previous = end;
            total += seconds;
        }
        number(plan, "targetDurationSec", 18, 32, total);
        check(total >= 18 - 1e-8 && total <= 32 + 1e-8, "成片须为 18–32 秒");
        return new DirectorPlan(id, fps, audio, List.copyOf(shots));
    }

    private static void rejectCaptions(JsonElement value, JsonObject out, int depth) {
        check(depth < 16, "JSON 深度");
        if (value.isJsonArray()) {
            for (JsonElement e : value.getAsJsonArray()) rejectCaptions(e, out, depth + 1);
        } else if (value.isJsonObject()) {
            for (var entry : value.getAsJsonObject().entrySet()) {
                String key = entry.getKey().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
                if (value == out && entry.getKey().equals("subtitles")) continue;
                check(!key.contains("subtitle") && !key.contains("caption") && !key.contains("字幕")
                        && !key.contains("drawtext") && !key.contains("watermark") && !key.contains("水印"), key);
                rejectCaptions(entry.getValue(), out, depth + 1);
            }
        }
    }
}
