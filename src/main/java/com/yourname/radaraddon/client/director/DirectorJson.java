package com.yourname.radaraddon.client.director;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Strict types at the import boundary. No coercion of strings to numbers or booleans. */
final class DirectorJson {
    private DirectorJson() {}

    static JsonReader open(Path file, long limit) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > limit)
            throw new IOException("文件不存在、链接或过大 " + file.getFileName());
        return new JsonReader(Files.newBufferedReader(file));
    }

    static void check(boolean pass, String field) {
        if (!pass) throw new IllegalArgumentException("导演数据无效 " + field);
    }

    static int integer(JsonReader r, String field) throws IOException {
        check(r.peek() == JsonToken.NUMBER, field);
        int n = r.nextInt();
        check(n >= 0, field);
        return n;
    }

    static String string(JsonReader r, String field) throws IOException {
        check(r.peek() == JsonToken.STRING, field);
        String s = r.nextString();
        check(!s.isBlank() && s.length() <= 256, field);
        return s;
    }

    /** Never materialize arbitrary nested values from a large take. Read only the flat v2 row fields. */
    static JsonObject row(JsonReader r, boolean sound) throws IOException {
        JsonObject result = new JsonObject();
        r.beginObject();
        while (r.hasNext()) {
            String key = r.nextName();
            check(!result.has(key), key);
            switch (key) {
                case "type" -> result.addProperty(key, string(r, key));
                case "id", "kind" -> {
                    if (sound) r.skipValue();
                    else result.addProperty(key, string(r, key));
                }
                case "detail", "entity", "path" -> {
                    if (sound) result.addProperty(key, string(r, key));
                    else r.skipValue();
                }
                case "shipId" -> {
                    if (sound && r.peek() == JsonToken.NUMBER) result.addProperty(key, r.nextLong());
                    else r.skipValue();
                }
                case "pos", "pivot", "scale", "vel", "quat" -> {
                    if (sound && !key.equals("pos")) {
                        r.skipValue();
                        continue;
                    }
                    JsonArray a = new JsonArray();
                    r.beginArray();
                    while (r.hasNext()) {
                        check(a.size() < 4 && r.peek() == JsonToken.NUMBER, key);
                        a.add(r.nextDouble());
                    }
                    r.endArray();
                    result.add(key, a);
                }
                case "yaw", "pitch", "roll", "t", "volume" -> {
                    check(r.peek() == JsonToken.NUMBER, key);
                    result.addProperty(key, r.nextDouble());
                }
                default -> r.skipValue();
            }
        }
        r.endObject();
        return result;
    }

    static JsonObject object(JsonElement e, String field) {
        check(e != null && e.isJsonObject(), field);
        return e.getAsJsonObject();
    }

    static JsonArray array(JsonObject o, String field, int min, int max) {
        JsonElement e = o.get(field);
        check(e != null && e.isJsonArray(), field);
        JsonArray a = e.getAsJsonArray();
        check(a.size() >= min && a.size() <= max, field);
        return a;
    }

    static String text(JsonObject o, String field) {
        JsonElement e = o.get(field);
        check(e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString(), field);
        String s = e.getAsString();
        check(!s.isBlank() && s.length() <= (field.equals("path") ? 256 : 128), field);
        return s;
    }

    static String id(JsonObject o, String field) {
        String s = text(o, field);
        check(s.matches("[\\p{L}\\p{N}_-]{1,96}"), field);
        return s;
    }

    static boolean bool(JsonObject o, String field) {
        JsonElement e = o.get(field);
        check(e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean(), field);
        return e.getAsBoolean();
    }

    static double number(JsonElement e, String field, double min, double max) {
        check(e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber(), field);
        double n = e.getAsDouble();
        check(Double.isFinite(n) && n >= min && n <= max, field);
        return n;
    }

    static double number(JsonObject o, String field, double min, double max, double fallback) {
        return o.has(field) ? number(o.get(field), field, min, max) : fallback;
    }

    static int integer(JsonObject o, String field, int min, int max) {
        double n = number(o.get(field), field, min, max);
        check(n == (int) n, field);
        return (int) n;
    }

    static Vec3 vector(JsonObject o, String field, double max) {
        JsonArray a = array(o, field, 3, 3);
        return new Vec3(number(a.get(0), field, -max, max), number(a.get(1), field, -max, max),
                number(a.get(2), field, -max, max));
    }

    static Quaterniond rotation(JsonObject o, float yaw, float pitch, float roll) {
        if (!o.has("quat")) return new Quaterniond().rotationYXZ(
                Math.toRadians(-yaw), Math.toRadians(pitch), Math.toRadians(roll));
        JsonArray a = array(o, "quat", 4, 4);
        Quaterniond q = new Quaterniond(number(a.get(0), "quat", -1.01, 1.01), number(a.get(1), "quat", -1.01, 1.01),
                number(a.get(2), "quat", -1.01, 1.01), number(a.get(3), "quat", -1.01, 1.01));
        check(q.lengthSquared() > .99 && q.lengthSquared() < 1.01, "quat");
        return q.normalize();
    }
}
