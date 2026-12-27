package com.yourname.radaraddon.client.director;

import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

import static com.yourname.radaraddon.client.director.DirectorJson.*;

/** Stream on the import worker, then sample only on the client thread. No live entity lookups. */
final class DirectorTake {
    private final NavigableMap<Integer, DirectorFrame> frames = new TreeMap<>();
    private final List<DirectorSound> sounds = new ArrayList<>();
    final DirectorTimeline timeline = new DirectorTimeline();
    private String dimension;
    private int actorCount;
    private DirectorHulls hulls;

    private double current = Double.NaN;
    private DirectorFrame left, right;
    private double alpha;

    private DirectorTake() {}

    String dimension() { return dimension; }
    List<DirectorSound> sounds() { return sounds; }

    // Offset and principal axes are in world units, but the stored hull box is in the shipyard.
    Vec3 outside(DirectorActor actor, Vec3 arm) {
        if (hulls == null || !"ship".equals(actor.kind()) || !actor.id().startsWith("ship_")) return arm;
        long id = Long.parseLong(actor.id().substring(5));
        var hull = hulls.bodies.get(id);
        if (hull == null) return arm;
        var o = hulls.origins.get(id);
        var p = actor.pivot();
        var s = actor.scale();
        double extent = Math.min(edge(arm.x, o.x() - p.x, hull.sizeX(), s.x),
                Math.min(edge(arm.y, o.y() - p.y, hull.sizeY(), s.y),
                        edge(arm.z, o.z() - p.z, hull.sizeZ(), s.z)));
        return extent > 1 && Double.isFinite(extent) ? arm.scale(extent) : arm;
    }

    private static double edge(double component, double min, double size, double scale) {
        if (Math.abs(component) < 1e-6) return Double.POSITIVE_INFINITY;
        return ((component > 0 ? min + size : -min) * scale + 1.5) / Math.abs(component);
    }

    static DirectorTake load(Path file, DirectorPlan plan) throws IOException {
        return load(file, plan, null);
    }

    static DirectorTake load(Path file, DirectorPlan plan, DirectorHulls hulls) throws IOException {
        DirectorTake take = new DirectorTake();
        take.hulls = hulls;
        int duration = -1, last = -1, version = -1;
        String id = null;
        try (JsonReader r = open(file, 512L << 20)) {
            r.beginObject();
            while (r.hasNext()) {
                String key = r.nextName();
                switch (key) {
                    case "schemaVersion" -> version = integer(r, "schemaVersion");
                    case "takeId" -> id = string(r, "takeId");
                    case "dimension" -> take.dimension = string(r, "dimension");
                    case "durationTicks" -> duration = integer(r, "durationTicks");
                    case "frames" -> {
                        check(last == -1, "重复 frames");
                        last = take.readFrames(r, plan.shots());
                    }
                    case "events" -> take.readEvents(r, plan.audio());
                    case "nativeBodies" -> take.timeline.read(r);
                    case "activeMounts", "occupiedMounts" -> {
                        if (hulls == null) r.skipValue();
                        else hulls.readMounts(r, key.equals("activeMounts"));
                    }
                    case "hulls" -> {
                        if (hulls == null) r.skipValue();
                        else hulls.read(r);
                    }
                    default -> r.skipValue();
                }
            }
            r.endObject();
            check(r.peek() == JsonToken.END_DOCUMENT, "take EOF");
        }
        check(version == 2 && plan.takeId().equals(id) && take.dimension != null, "take 版本、编号或维度");
        check(last >= 0 && last < duration && !take.frames.isEmpty(), "frames / durationTicks");
        take.timeline.seal(duration);
        for (DirectorShot shot : plan.shots()) {
            check(shot.endTick() <= duration, shot.camId() + " 超出录制范围");
            DirectorLens lens = shot.lens();
            if (lens.lookAt() == null) {
                take.requireTrack(lens.followEntity(), shot);
                take.requireTrack(lens.lookAtEntity(), shot);
            }
        }
        return take;
    }

    /** 32s at 4x + ten ticks at each edge of 64 shots <= 3840 retained frames. */
    private int readFrames(JsonReader r, List<DirectorShot> shots) throws IOException {
        int last = -1, index = 0;
        r.beginArray();
        while (r.hasNext()) {
            int t = -1;
            long day = 0;
            float rain = 0, thunder = 0;
            Map<String, DirectorActor> actors = null;
            boolean needed = true;
            r.beginObject();
            while (r.hasNext()) {
                switch (r.nextName()) {
                    case "t" -> {
                        check(t < 0, "重复 t");
                        t = integer(r, "t");
                        check(t > last, "帧顺序");
                        while (index < shots.size() && t >= (long) shots.get(index).endTick() + 10) index++;
                        needed = index < shots.size() && t >= shots.get(index).startTick() - 10;
                    }
                    case "dayTime" -> day = r.nextLong();
                    case "rain" -> rain = weather(r);
                    case "thunder" -> thunder = weather(r);
                    case "actors" -> {
                        if (!needed) r.skipValue();
                        else {
                            check(actors == null, "重复 actors");
                            actors = readActors(r);
                        }
                    }
                    default -> r.skipValue();
                }
            }
            r.endObject();
            check(t >= 0, "frames.t");
            last = t;
            if (needed) {
                check(actors != null && frames.size() < 4096, "帧缺失或过多");
                actorCount += actors.size();
                check(actorCount <= 262144, "轨迹点过多");
                frames.put(t, new DirectorFrame(t, day, rain, thunder, actors));
            }
        }
        r.endArray();
        return last;
    }

    private static float weather(JsonReader r) throws IOException {
        double v = r.nextDouble();
        check(v >= 0 && v <= 1, "天气强度");
        return (float) v;
    }

    private static Map<String, DirectorActor> readActors(JsonReader r) throws IOException {
        Map<String, DirectorActor> actors = new LinkedHashMap<>();
        r.beginArray();
        while (r.hasNext()) {
            check(actors.size() < 128, "单帧角色过多");
            DirectorActor actor = DirectorActor.read(row(r, false));
            check(actors.put(actor.id(), actor) == null, "重复角色 " + actor.id());
        }
        r.endArray();
        return actors;
    }

    private void readEvents(JsonReader r, boolean audio) throws IOException {
        r.beginArray();
        while (r.hasNext()) {
            JsonObject event = row(r, true);
            String type = text(event, "type");
            if (DirectorLife.known(type)) timeline.add(DirectorLife.read(event));
            if (!audio || !"SOUND".equals(type)) continue;
            check(sounds.size() < 4096, "声音事件过多");
            sounds.add(new DirectorSound(integer(event, "t", 0, Integer.MAX_VALUE), text(event, "path"),
                    (float) number(event, "volume", 0, 1e4, 1), (float) number(event, "pitch", 0, 64, 1)));
        }
        r.endArray();
    }

    private void requireTrack(String id, DirectorShot shot) {
        if (id != null) check(first(id, shot) != null, shot.camId() + " 找不到轨迹 " + id);
    }

    DirectorActor first(String id, DirectorShot shot) {
        for (DirectorFrame frame : frames.subMap(shot.startTick(), true, shot.endTick(), false).values()) {
            DirectorActor actor = frame.actors().get(id);
            if (actor != null) return actor;
        }
        return null;
    }

    /** One cache per take. The same sample drives the camera, sky and actor drawing for this frame. */
    private void at(double tick) {
        if (tick == current) return;
        current = tick;
        var floor = frames.floorEntry((int) Math.floor(tick));
        var ceil = frames.ceilingEntry((int) Math.ceil(tick));
        left = floor == null ? frames.firstEntry().getValue() : floor.getValue();
        right = ceil == null ? left : ceil.getValue();
        if (right.tick() - left.tick() > 20) right = left;
        alpha = right == left ? 0 : (tick - left.tick()) / (right.tick() - left.tick());
    }

    DirectorActor actor(String id, double tick) {
        at(tick);
        if (tick < left.tick() || tick - left.tick() > 20) return null;
        DirectorActor actor = left.actors().get(id);
        return actor == null || timeline.retired(id,tick) ? null : actor.interpolate(right.actors().get(id), alpha);
    }

    List<DirectorActor> actors(double tick) {
        at(tick);
        if (tick < left.tick() || tick - left.tick() > 20) return List.of();
        List<DirectorActor> result = new ArrayList<>(left.actors().size());
        for (DirectorActor actor : left.actors().values())
            if (!timeline.retired(actor.id(),tick)) result.add(actor.interpolate(right.actors().get(actor.id()), alpha));
        return result;
    }

    long dayTime(double tick) {
        at(tick);
        return left.dayTime() + Math.round(Math.IEEEremainder(right.dayTime() - left.dayTime(), 24000) * alpha);
    }

    float rain(double tick) {
        at(tick);
        return (float) (left.rain() + (right.rain() - left.rain()) * alpha);
    }

    float thunder(double tick) {
        at(tick);
        return (float) (left.thunder() + (right.thunder() - left.thunder()) * alpha);
    }
}
