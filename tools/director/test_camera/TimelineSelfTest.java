package com.yourname.radaraddon.client.director;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.yourname.radaraddon.client.observer.replay.ReplayBlock;
import com.yourname.radaraddon.director.NativeBreak;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Exercise the real take writer and importer without a client world, GL context or running server. */
public final class TimelineSelfTest {
    private static final int DURATION = 10;
    private static final long BASE = 9_007_199_254_740_997L;
    private static final String JOINT = id(1), TIP = id(2), MOUNT = id(3), LIMB = id(4), WRECK = id(5);
    private static final byte[] PAYLOAD = {0, -1, 5, 63, 27};
    private static final List<ReplayBlock> CELLS = List.of(new ReplayBlock(-1, 0, 2, "minecraft:iron_block"));
    private static int checks;

    private static String id(int i) {
        return new UUID(77, i).toString();
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    private static DirectorPlan plan(boolean audio) {
        DirectorLens lens = new DirectorLens("lineup_flyby", new Vec3(1, 4, 7), new Vec3(4, 4, 7),
                null, null, null, null, Vec3.ZERO, 78, 0, .05, true);
        return new DirectorPlan("take_lifecycle", 30, audio, List.of(new DirectorShot("pass", 0, DURATION, lens)));
    }

    private static DirectorBody body(String id, String kind, long ship, int... ticks) {
        DirectorBody b = ship == 0
                ? new DirectorBody(id, kind, 0, 0, List.of(), PAYLOAD, kind.equals("wreck") ? 45 : 0)
                : new DirectorBody(id, kind, ship, ship == 21 ? BASE : BASE + 1, CELLS, new byte[0], 0);
        for (int t : ticks) {
            double x = ship == 0 ? 20 : -28_600_000;
            b.sample(t, new Vec3(x + 4 * t, 70, 17), new Quaterniond().rotationY(t * Math.PI / 2));
        }
        return b;
    }

    private static CaptureActor ship(long id, int t) {
        return new CaptureActor("ship_" + id, "ship", "valkyrienskies:ship", 20, 70, t * 2,
                0, 0, 0, 0, 0, 40, new CaptureTransform(0, 0, 0, 1, -28_600_000, 70, 17, 1, 1, 1));
    }

    private static void event(CaptureWriter writer, int tick, String type, long ship, String detail, String entity) {
        NativeBreak e = new NativeBreak(type, ship, 8_000_000L + tick, 17.25, 71, -8, detail, entity);
        check(writer.event(DirectorLife.event(tick, e)), "dropped " + type);
    }

    private static Path write(Path work) throws IOException {
        var writer = new CaptureWriter(work, plan(true).takeId(), "minecraft:overworld");
        var bodies = List.of(body(JOINT, "joint", 21, 0, 1, 2, 3, 4),
                body(TIP, "joint", 21, 0, 1, 2, 3, 4, 5),
                body(MOUNT, "mount", 12, 0, 1, 4, 5, 6, 7),
                body(LIMB, "limb", 0, 4, 5, 6), body(WRECK, "wreck", 0, 6, 7, 8, 9));
        writer.start();
        try {
            // Ship 12 stays in every raw frame, including after the kill. A late event is queued first.
            for (int t = 0; t < DURATION; t++)
                writer.frame(new CaptureFrame(t, "ship_21", 12220, 0, 0, List.of(ship(12, t), ship(21, t))));
            event(writer, 8, "COOKOFF", 12, "late", "");
            event(writer, 1, "COOKOFF", 0, "observed_spawn", WRECK);
            event(writer, 3, "PART_BREAK", 21, "base=" + BASE + ";part=0;hp=0", JOINT);
            event(writer, 3, "NATIVE_FX_CUE", 21, "limb_break;state=4", JOINT);
            event(writer, 4, "PART_DETACH", 21, "part=1;source=" + TIP, LIMB);
            event(writer, 5, "TURRET_EJECT", 12, "turret", WRECK);
            event(writer, 6, "COOKOFF", 12, "shellrack", "");
            event(writer, 6, "NATIVE_FX_CUE", 12, "shellrack_blast", "");
            check(writer.event(CaptureEvent.projectile(5, "PROJECTILE_HIT", "ship_21", "proj_7", 1, 2, 3)),
                    "dropped projectile");
            check(writer.event(new CaptureEvent(6, "SOUND", w -> w.name("path").value("radaraddon:sounds/test.ogg")
                    .name("volume").value(.5).name("pitch").value(.75))), "dropped sound");
        } finally {
            writer.finish(w -> {
                w.name("nativeDrops").value(0).name("nativeBodies").beginArray();
                for (var b : bodies) b.write(w);
                w.endArray();
            });
        }
        check(writer.awaitLogout() && writer.failure == null, "writer failed " + writer.failure);
        Path file = work.resolve(writer.id + ".json");
        String raw = Files.readString(file);
        check(raw.indexOf("\"nativeBodies\"") > raw.indexOf("\"summary\""), "body arrays must be read from tail");
        check(raw.contains("\"serverTick\":8000003"), "server clock missing from audit data");
        return file;
    }

    private static void lifecycle(DirectorTake take) {
        DirectorTimeline tl = take.timeline;
        check(tl.bodies.size() == 5 && tl.events.size() == 8, "native body / event round trip");
        check(tl.events.get(0).tick() == 1 && tl.events.get(1).type().equals("PART_BREAK")
                && tl.events.get(2).type().equals("NATIVE_FX_CUE"), "stable order by take clock");
        check(tl.events.get(2).point().equals(new Vec3(17.25, 71, -8))
                && tl.events.get(2).detail().equals("limb_break;state=4"), "cue payload");
        check(tl.affected(12) && !tl.affected(21) && !tl.affected(0), "hull suppression scope");
        check(tl.broken(BASE) && !tl.broken(BASE + 1), "64-bit controller key");
        DirectorBody joint = tl.bodies.get(JOINT), tip = tl.bodies.get(TIP), mount = tl.bodies.get(MOUNT);
        DirectorBody limb = tl.bodies.get(LIMB), wreck = tl.bodies.get(WRECK);
        check(joint.mesh.airframeId() == 21 && joint.mesh.blocks().equals(CELLS)
                && joint.owner == BASE && joint.mesh.id() < 0 && joint.mesh.id() != tip.mesh.id(), "assembly mesh identity");
        check(Arrays.equals(wreck.spawn, PAYLOAD) && wreck.smoke == 45 && wreck.mesh == null, "debris spawn bytes");
        var half = joint.at(.5);
        check(half.pos().x == -28_599_998 && Math.abs(half.q().angle() - Math.PI / 4) < 1e-6,
                "subtick position and normalized slerp in shipyard");
        check(joint.at(0).q().angle() == 0 && Math.abs(joint.at(1).q().angle() - Math.PI / 2) < 1e-6,
                "interpolation changed source rotations");
        check(joint.at(2.999) != null && joint.at(3) == null && joint.at(4) == null, "break hides late poses");
        check(tip.at(3.999) != null && tip.at(4) == null && limb.at(3.999) == null && limb.at(4) != null,
                "source joint hands off to detached entity once");
        check(limb.at(4).pos().x == 36 && limb.at(6.999) != null && limb.at(7) == null, "world-space limb lifetime");
        var delayed = body(TIP,"joint",21,0,1,2);
        delayed.removed=6;
        check(delayed.at(5.9)!=null && delayed.at(6)==null, "keep final attached pose until network handoff");
        var early = body(LIMB,"limb",0,2,3,4,5,6);
        early.born=5;
        check(early.at(4.9)==null && early.at(5)!=null, "no early duplicate debris");
        delayed.removed=30;
        check(delayed.at(4)==null,"do not extend an unrelated or unloaded part");
        check(mount.at(1.75).pos().equals(mount.at(1).pos()) && mount.at(2) == null
                && mount.at(3.99) == null && mount.at(4) != null, "never interpolate through a capture gap");
        check(wreck.at(5.99) == null && wreck.at(6) != null && wreck.at(9.99) != null && wreck.at(10) == null,
                "wreck remains independent of the retired ship");
        check(!tl.retired("ship_0", 9) && !tl.retired("ship_21", 9), "unknown and unrelated hulls");
        // Export starts late, seeks backward to the first camera, retries a frame and jumps past the blast.
        for (double t : new double[]{9, 0, 3, 5.75, 6, 6, 2.5, 8, 4.5, 5.999}) {
            boolean alive = t < 6;
            check(tl.retired("ship_12", t) != alive && (take.actor("ship_12", t) != null) == alive
                    && take.actors(t).size() == (alive ? 2 : 1), "cookoff visibility at " + t);
            check(take.actor("ship_21", t) != null && (tip.at(t) != null) == (t < 4), "rewind owner at " + t);
            int next = tl.next(t);
            check((next == 0 || tl.events.get(next - 1).tick() <= t)
                    && (next == tl.events.size() || tl.events.get(next).tick() > t), "cue cursor at " + t);
        }
        check(tl.next(-1) == 0 && tl.next(3) == 3 && tl.next(5) == 5 && tl.next(6) == 7
                && tl.next(100) == 8, "all cues on same tick consumed exactly once");
    }

    private static void rejected(Path file, JsonObject row, String label) throws IOException {
        Files.writeString(file, row.toString());
        try {
            DirectorTake.load(file, plan(false));
            throw new AssertionError("accepted " + label);
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private static void budget(JsonArray body, int poses, int cells, int bytes, String label) throws IOException {
        try (var reader = new JsonReader(new StringReader(body.toString()))) {
            DirectorBody.read(reader, poses, cells, bytes);
            throw new AssertionError("accepted over-budget " + label);
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private static void limits(Path file, JsonObject raw) throws IOException {
        var rows = raw.getAsJsonArray("nativeBodies");
        var joint = rows.get(0).getAsJsonArray();
        var limb = rows.get(3).getAsJsonArray();
        budget(joint, 4, 1, 0, "poses");
        budget(joint, 5, 0, 0, "cells");
        budget(limb, 3, 0, PAYLOAD.length - 1, "spawn bytes");
        var bad = raw.deepCopy();
        bad.getAsJsonArray("nativeBodies").add(joint);
        rejected(file, bad, "duplicate UUID");
        bad = raw.deepCopy();
        var many = new JsonArray();
        for (int i = 0; i <= DirectorTimeline.MAX_BODIES; i++) {
            var copy = joint.deepCopy();
            copy.set(0, new com.google.gson.JsonPrimitive(id(i)));
            many.add(copy);
        }
        bad.add("nativeBodies", many);
        rejected(file, bad, "body count");
        bad = raw.deepCopy();
        bad.getAsJsonArray("events").get(0).getAsJsonObject().addProperty("t", DURATION);
        rejected(file, bad, "event at exclusive end");
        bad = raw.deepCopy();
        var poses = bad.getAsJsonArray("nativeBodies").get(0).getAsJsonArray().get(7).getAsJsonArray();
        var last = poses.get(poses.size() - 1).getAsJsonArray();
        last.set(0, new com.google.gson.JsonPrimitive(DURATION));
        rejected(file, bad, "pose after clip");
        last.set(0, new com.google.gson.JsonPrimitive(3));
        rejected(file, bad, "repeated pose tick");
        last.set(0, new com.google.gson.JsonPrimitive(4));
        last.set(7, new com.google.gson.JsonPrimitive(3));
        rejected(file, bad, "non-unit quaternion");
        bad = raw.deepCopy();
        bad.getAsJsonArray("nativeBodies").get(0).getAsJsonArray().set(1, new com.google.gson.JsonPrimitive("wreck"));
        rejected(file, bad, "wreck masquerading as an assembly");
        bad = raw.deepCopy();
        bad.getAsJsonArray("nativeBodies").get(3).getAsJsonArray().set(5, new com.google.gson.JsonPrimitive(""));
        rejected(file, bad, "empty debris payload");
        var tl = new DirectorTimeline();
        var cue = new DirectorLife(0, "NATIVE_FX_CUE", 12, "", "hull_smoke", Vec3.ZERO);
        for (int i = 0; i < DirectorLife.LIMIT; i++) tl.add(cue);
        try {
            tl.add(cue);
            throw new AssertionError("accepted too many events");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    public static void main(String[] args) throws Exception {
        Path work = Path.of(args[1]);
        Path file = write(work);
        var take = DirectorTake.load(file, plan(true));
        check(take.sounds().size() == 1 && take.sounds().get(0).pitch() == .75f, "sound enabled");
        lifecycle(take);
        var muted = DirectorTake.load(file, plan(false));
        check(muted.sounds().isEmpty(), "sound disabled");
        lifecycle(muted);
        var raw = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        var legacy = raw.deepCopy();
        legacy.remove("nativeBodies");
        legacy.remove("nativeDrops");
        var events = new JsonArray();
        for (var e : legacy.getAsJsonArray("events"))
            if (!DirectorLife.known(e.getAsJsonObject().get("type").getAsString())) events.add(e);
        legacy.add("events", events);
        Path variant = work.resolve("variant.json");
        Files.writeString(variant, legacy.toString());
        var old = DirectorTake.load(variant, plan(true));
        check(old.timeline.bodies.isEmpty() && old.timeline.events.isEmpty() && old.actor("ship_12", 9) != null
                && old.sounds().size() == 1, "old schema 2 takes remain playable");
        limits(variant, raw);
        System.out.println("TIMELINE PASS checks=" + checks + " ticks=" + DURATION + " legacy=true audio=on/off");
    }
}
