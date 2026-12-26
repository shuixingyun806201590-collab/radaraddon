package com.yourname.radaraddon.client.director;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class CameraSelfTest {
    private static int passed;

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
        passed++;
    }

    private static void invalid(Path file, JsonObject edit, String field) throws IOException {
        Files.writeString(file, edit.toString());
        try {
            DirectorPlan.load(file);
            throw new AssertionError("accepted " + field);
        } catch (IllegalArgumentException expected) {
            passed++;
        }
    }

    private static void roundTrip(Path work, DirectorPlan plan, JsonObject original) throws Exception {
        CaptureWriter writer = new CaptureWriter(work, plan.takeId(), "minecraft:overworld");
        writer.start();
        try {
            CaptureTransform ship = new CaptureTransform(0, 0, 0, 1, 28000003, 56, 28000001, 1, 1, 1);
            for (int t : new int[]{0, 2, 506, 508, 510, 639}) {
                CaptureActor lead = new CaptureActor("ship_102", "ship", "valkyrienskies:ship", 20, 64, t,
                        t == 0 ? 179 : -179, 0, 0, 0, 0, 20, ship);
                CaptureActor missile = new CaptureActor("proj_9", "projectile", "radaraddon:missile",
                        20, 64, (t - 500) * 10, 0, 0, 0, 0, 0, 200, null);
                writer.frame(new CaptureFrame(t, lead.id(), (23999 + t) % 24000, t == 0 ? 0 : 1, 0,
                        t == 506 || t == 508 ? List.of(lead, missile) : List.of(lead)));
            }
            writer.event(new CaptureEvent(1, "SOUND", r -> r.name("path").value("minecraft:sounds/ambient/wind.ogg")
                    .name("volume").value(.25).name("pitch").value(1.5)));
        } finally {
            writer.finish(out -> out.name("hulls").beginArray().beginArray().value(102).value(28000003)
                    .value(56).value(28000001).value(1).value(1).value(1).value(true)
                    .beginArray().endArray().endArray().endArray());
        }
        long start = System.nanoTime();
        while (!writer.done && System.nanoTime() - start < 5_000_000_000L) Thread.sleep(5);
        check(writer.done && writer.failure == null, "recording failed");
        Path source = work.resolve(plan.takeId() + ".json");
        DirectorHulls hulls = new DirectorHulls();
        DirectorTake take = DirectorTake.load(source, plan, hulls);
        check(hulls.bodies.containsKey(102L), "hull callback");
        check(take.sounds().size() == 1 && take.sounds().get(0).pitch() == 1.5f, "sound event");
        DirectorActor ship = take.actor("ship_102", 1);
        check(take.outside(ship, new Vec3(.25, 0, 0)).x == 2.5, "avoid inside hull with large shipyard coordinates");
        check(take.outside(ship, new Vec3(-10, 0, 0)).x == -10, "keep safe offsets");
        check(ship.pos().z == 1 && ship.pivot().x == 28000003 && ship.yaw() == 180, "ship interpolation");
        check(take.dayTime(1) % 24000 == 0 && take.rain(1) == .5f, "environment interpolation");
        check(take.actor("proj_9", 505) == null && take.actors(507).size() == 2, "projectile appearance");
        DirectorShot bridge = plan.shots().stream().filter(s -> s.lens().archetype().equals("projectile_bridge"))
                .findFirst().orElseThrow();
        DirectorCamera camera = new DirectorCamera();
        DirectorPose launch = camera.solve(bridge, take, 504, null, 30);
        check(Math.abs(launch.pos().z - 55.5) < .001, "pre-launch framing");
        check(camera.solve(bridge, take, 505, null, 30).pos().equals(launch.pos()), "no pre-launch exit");
        DirectorPose chase = camera.solve(bridge, take, 507, null, 30);
        check(Math.abs(chase.pos().z - 65.5) < .001, "no high-speed lag");
        DirectorPose last = camera.solve(bridge, take, 508, null, 30);
        DirectorPose release = camera.solve(bridge, take, 511, null, 30);
        check(release.pos().z < last.pos().z && release.pos().y > last.pos().y, "retire at last known point");
        JsonObject bad = original.deepCopy();
        bad.getAsJsonArray("timeline").get(plan.shots().size()-1).getAsJsonObject().addProperty("endTick", 641);
        Path testFile = Files.writeString(work.resolve("beyond.json"), bad.toString());
        DirectorPlan longPlan = DirectorPlan.load(testFile);
        try {
            DirectorTake.load(source, longPlan);
            throw new AssertionError("accepted end beyond recording");
        } catch (IllegalArgumentException expected) {
            passed++;
        }
    }

    public static void main(String[] args) throws Exception {
        Path samples = Path.of(args[0]), temp = Path.of(args[1], "bad.json");
        Path planFile = samples.resolve("director_plan.json");
        DirectorPlan plan = DirectorPlan.load(planFile);
        DirectorTake take = DirectorTake.load(samples.resolve("take_v2_sample.json"), plan, new DirectorHulls());
        check(take.dimension().equals("minecraft:overworld"), "dimension");
        check(plan.audio() && plan.fps() == 30, "output");
        int frames = 0;
        Set<String> kinds = new HashSet<>();
        for (DirectorShot shot : plan.shots()) {
            DirectorCamera camera = new DirectorCamera();
            DirectorPose old = null;
            kinds.add(shot.lens().archetype());
            int n = (int) Math.ceil((shot.endTick() - shot.startTick()) * plan.fps() / 20.);
            for (int i = 0; i < n; i++) {
                double time = shot.startTick() + i * 20. / plan.fps();
                DirectorPose pose = camera.solve(shot, take, time, null, plan.fps());
                check(Float.isFinite(pose.yaw() + pose.pitch()) && Double.isFinite(pose.pos().lengthSqr()), "finite");
                check(Math.abs(pose.roll()) <= 8 && pose.fov() == shot.lens().fov(), "lens parameters");
                check(pose == camera.solve(shot, take, time, null, plan.fps()), "render retry was not idempotent");
                check(old == null || Math.abs(old.yaw() - pose.yaw()) <= 180.001, "yaw wrap");
                if (shot.lens().anchor() != null) check(pose.pos().equals(shot.lens().anchor()), "anchor slid");
                if (shot.lens().dollyStart() != null && i == 0)
                    check(pose.pos().equals(shot.lens().dollyStart()), "dolly start");
                if (shot.lens().archetype().equals("lead_chase_dutch")) check(pose.roll() == 6, "lead roll");
                old = pose;
                frames++;
            }
        }
        check(kinds.size() == 6, "six archetypes");
        DirectorCamera camera = new DirectorCamera();
        int[] count = {0};
        Vec3 eye = new Vec3(0, 0, 10);
        Vec3 blocked = camera.clip(Vec3.ZERO, eye, .05, null, (mc, a, b) -> {
            count[0]++;
            return a.y > .1 ? 3 : Double.POSITIVE_INFINITY;
        });
        check(count[0] == 5 && Math.abs(blocked.z - 2.7) < .001, "grazing obstruction");
        DirectorRay clear = (mc, a, b) -> Double.POSITIVE_INFINITY;
        check(camera.clip(Vec3.ZERO, eye, .05, null, clear).equals(blocked), "clip hold");
        Vec3 released = blocked;
        for (int i = 0; i < 40; i++) released = camera.clip(Vec3.ZERO, eye, .05, null, clear);
        check(released.z > blocked.z && released.z < 10, "clip ease out");
        check(DirectorActor.angle(179, -179, .5) == 180, "shortest arc");
        DirectorActor player = new DirectorActor("player_probe", "player", "minecraft:player",
                new Vec3(5888.5, 176, 5750.5), 0, 0, 0, Vec3.ZERO,
                new org.joml.Quaterniond(), Vec3.ZERO, new Vec3(1, 1, 1));
        Vec3 at = player.focus();
        Vec3 lowChase = at.add(8, 2, 14);
        Vec3 safe = new DirectorCamera().clip(at, lowChase, .05, null,
                (mc, a, b) -> a.y < 176.125 ? .01 : Double.POSITIVE_INFINITY);
        check(safe.equals(lowChase) && safe.y > 178, "feet and snow must not pull lens inside the player");
        JsonObject original = JsonParser.parseString(Files.readString(planFile)).getAsJsonObject();
        roundTrip(Path.of(args[1]), plan, original);
        JsonObject bad = original.deepCopy();
        bad.getAsJsonArray("cameras").get(0).getAsJsonObject().addProperty("rollDeg", -9);
        invalid(temp, bad, "roll");
        bad = original.deepCopy();
        bad.getAsJsonArray("timeline").get(1).getAsJsonObject().addProperty("startTick", 1);
        invalid(temp, bad, "overlap");
        bad = original.deepCopy();
        bad.getAsJsonArray("timeline").get(0).getAsJsonObject().addProperty("camId", "missing");
        invalid(temp, bad, "unknown camera");
        bad = original.deepCopy();
        bad.addProperty("takeId", "../take");
        invalid(temp, bad, "take traversal");
        bad = original.deepCopy();
        bad.getAsJsonArray("cameras").get(1).getAsJsonObject().addProperty("caption", false);
        invalid(temp, bad, "nested caption");
        bad = original.deepCopy();
        bad.addProperty("draw_text", false);
        invalid(temp, bad, "watermark alias");
        bad = original.deepCopy();
        bad.getAsJsonObject("output").addProperty("subtitles", "false");
        invalid(temp, bad, "subtitles as string");
        bad = original.deepCopy();
        for (var row : bad.getAsJsonArray("timeline")) row.getAsJsonObject().addProperty("speed", 4);
        invalid(temp, bad, "duration");
        System.out.println("CAMERA PASS checks=" + passed + " archetypes=" + kinds.size() + " frames=" + frames);
    }
}
