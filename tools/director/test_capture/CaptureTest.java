package com.yourname.radaraddon.client.director;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Exercise the production queue, writer and geometric detectors without launching a game. */
public final class CaptureTest {
    private static int checks;

    private static void check(boolean result, String reason) {
        checks++;
        if (!result) throw new AssertionError(reason);
    }

    private static CaptureActor actor(String id, String kind, double x, double z) {
        CaptureTransform pose = kind.equals("ship")
                ? new CaptureTransform(0, -Math.sqrt(.5), 0, Math.sqrt(.5), 28_000_000, 20, 28_000_000, 1, 1, 1) : null;
        return new CaptureActor(id, kind, kind.equals("ship") ? "valkyrienskies:ship" : "minecraft:pig",
                x, 64, z, 90, 0, 0, 0, 0, id.equals("ship_10") ? 10 : 0, pose);
    }

    private static JsonObject json(CaptureEvent e) throws IOException {
        StringWriter row = new StringWriter();
        try (JsonWriter out = new JsonWriter(row)) { e.write(out); }
        return JsonParser.parseString(row.toString()).getAsJsonObject();
    }

    private static void geometry() throws IOException {
        List<CaptureEvent> events = new ArrayList<>();
        DirectorSenses senses = new DirectorSenses(events::add);
        var source = actor("ship_10", "ship", 0, 0);
        for (int range : new int[]{200,224,225}) {
            var other = actor("ship_20", "ship", 0, range);
            var sensor = new DirectorSenses(events::add);
            for (int t=0; t<=8; t+=2)
                sensor.sample(t, source, List.of(source,other), 0,64,0,0,0,1);
            check(events.stream().anyMatch(e -> e.type().equals("TARGET_INTENT")) == (range<=224),
                    "midfield targeting boundary "+range);
            events.clear();
        }
        var target = actor("ship_20", "ship", 0, 40);
        for (int t = 0; t <= 6; t += 2) {
            senses.sample(t, source, List.of(source, target), 0, 64, 0, 0, 0, 1);
        }
        check(events.isEmpty(), "six ticks cannot lock");
        senses.sample(8, source, List.of(source, target), 0, 64, 0, 0, 0, 1);
        check(events.size() == 1 && events.get(0).t() == 8 && events.get(0).type().equals("TARGET_INTENT"), "exact lock");
        check(json(events.get(0)).get("targetId").getAsString().equals("ship_20"), "correct target");
        check(senses.priorityShip(9) == 20 && senses.priorityShip(49) == 0, "bounded priority lease");
        senses.sample(10, source, List.of(source, target), 0, 64, 0, 0, 0, 1);
        check(events.size() == 1, "no duplicate continuous lock");
        events.clear();
        senses = new DirectorSenses(events::add);
        for (int t = 0; t <= 10; t += 2) {
            var swap = actor(t == 4 ? "ship_21" : "ship_20", "ship", 0, 40);
            senses.sample(t, source, List.of(source, swap), 0, 64, 0, 0, 0, 1);
        }
        check(events.isEmpty(), "a changed target restarts the hold");
        for (int t = 12; t <= 20; t += 2) {
            var forward = actor("ship_99", "ship", -44, 0);
            senses.sample(t, source, List.of(source, forward), 0, 64, 0, 0, 1, 0);
        }
        check(events.size() == 1 && events.get(0).t() == 20, "carrier axis independent from gaze");
        events.clear();
        senses = new DirectorSenses(events::add);
        var near = actor("ship_20", "ship", 3, 0);
        for (int t = 0; t <= 2; t += 2) {
            var moving = actor("ship_10", "ship", 0, t == 0 ? -4 : 4);
            senses.sample(t, moving, List.of(moving, near), 0, 64, 0, 0, 1, 0);
        }
        check(events.size() == 1 && events.get(0).t() == 1 && events.get(0).type().equals("CPA_PASS"), "subsample CPA");
        var pass = json(events.get(0));
        check(pass.get("minDist").getAsDouble() == 3 && pass.getAsJsonArray("pos").get(2).getAsDouble() == 0, "CPA position and distance");
        events.clear();
        senses = new DirectorSenses(events::add);
        var a = actor("a", "living", -3, -3);
        var b = actor("b", "living", 0, 0);
        var c = actor("c", "living", 3, 3);
        senses.sample(0, source, List.of(a, b), 0, 64, 0, 0, 1, 0);
        senses.sample(2, source, List.of(a, b, actor("c", "living", -3, 0)), 0, 64, 0, 0, 1, 0);
        check(events.isEmpty(), "two actors or triangle are not a line");
        senses.sample(4, source, List.of(a, b, c, actor("far", "living", 140, 50)), 0, 64, 0, 0, 1, 0);
        check(events.size() == 1 && events.get(0).type().equals("FORMATION_CLUSTER"), "local PCA cluster");
        var line = json(events.get(0));
        check(line.get("count").getAsInt() == 3 && Math.abs(line.getAsJsonArray("axisEnd").get(2).getAsDouble() - 3) < 1e-7,
                "axis projection excludes distant actor");
    }

    private static CaptureFrame frame(int t, List<CaptureActor> actors) {
        return new CaptureFrame(t, "ship_10", t + 12000, .1f, 0, actors);
    }

    private static JsonObject result(Path folder, CaptureWriter writer) throws Exception {
        if (writer.failure != null) throw writer.failure;
        return JsonParser.parseString(Files.readString(folder.resolve(writer.id + ".json"))).getAsJsonObject();
    }

    private static void backpressure(Path folder) throws Exception {
        CaptureWriter writer = new CaptureWriter(folder, "full", "minecraft:overworld");
        var actors = List.of(actor("ship_10", "ship", 0, 0));
        for (int i = 0; i < 130; i++) writer.frame(frame(i, actors));
        for (int i = 0; i < 4096; i++) writer.event(new CaptureEvent(0, "CPA_PASS", o -> {}));
        for (int i = 0; i < 64; i++) check(writer.event(new CaptureEvent(i, "MANUAL_MARK", o -> {})), "reserved mark");
        check(!writer.event(new CaptureEvent(65, "MANUAL_MARK", o -> {})), "hard 4096 cap");
        writer.finish(null);
        writer.run();
        var take = result(folder, writer);
        check(take.getAsJsonArray("frames").size() == 128, "bounded large frame count");
        check(take.getAsJsonArray("events").size() == 4096-128, "capacity shared by all records");
        var summary = take.getAsJsonObject("summary");
        check(summary.get("droppedFrames").getAsInt() == 2 && summary.get("droppedEvents").getAsInt() == 193, "drop accounting");
        CaptureWriter empty = new CaptureWriter(folder, "quiet", "minecraft:overworld");
        empty.frame(frame(0, actors));
        empty.finish(null);
        empty.run();
        check(result(folder, empty).getAsJsonArray("events").isEmpty(), "silent capture");
        CaptureWriter collision = new CaptureWriter(folder, "quiet", "minecraft:overworld");
        collision.finish(null);
        collision.run();
        check(collision.failure != null && result(folder, empty).getAsJsonArray("frames").size() == 1, "existing file survives");
        CaptureWriter broken = new CaptureWriter(folder, "broken", "minecraft:overworld");
        broken.finish(o -> { throw new IOException("injected"); });
        broken.run();
        check(broken.failure != null && !Files.exists(folder.resolve("broken.json")), "failed tail never published");
        try (var files = Files.list(folder)) {
            check(files.allMatch(p -> p.toString().endsWith(".json")), "spools cleaned");
        }
    }

    private static void minute(Path folder) throws Exception {
        CaptureWriter writer = new CaptureWriter(folder, "take_60s", "minecraft:overworld");
        DirectorSenses senses = new DirectorSenses(writer::event);
        writer.start();
        try {
            for (int t = 0; t < 1200; t++) {
                if (t % 8 == 0) Thread.sleep(2);
                List<CaptureActor> actors = new ArrayList<>();
                var source = actor("ship_10", "ship", 0, (t - 320)*.5);
                actors.add(source);
                if (t < 70) for (int i = 0; i < 3; i++) actors.add(actor("crew_" + i, "living", i*5, -136));
                if (t < 600) actors.add(actor("ship_20", "ship", 4, 0));
                if (t >= 490 && t < 530) actors.add(actor("proj_9", "projectile", 3, t - 490));
                if (t == 490 || t == 530) writer.event(CaptureEvent.projectile(t,
                        t == 490 ? "PROJECTILE_SPAWN" : "PROJECTILE_HIT", source.id(), "proj_9", 3, 64, t-490));
                if (t == 375) writer.event(new CaptureEvent(t, "MANUAL_MARK", o -> {
                    o.name("tag").value("测试\n书签");
                    CaptureEvent.vector(o, "pos", 0, 64, 27.5);
                }));
                boolean look = t >= 150 && t < 190;
                senses.sample(t, source, actors, source.x(), source.y(), source.z(), 0, look ? 0 : 1, look ? 1 : 0);
                writer.frame(frame(t, actors));
            }
        } finally {
            writer.finish(out -> out.name("hulls").beginArray().endArray());
        }
        for (int i = 0; i < 500 && !writer.done; i++) Thread.sleep(10);
        check(writer.done, "asynchronous drain");
        var take = result(folder, writer);
        check(take.get("durationTicks").getAsInt() == 1200, "duration");
        check(take.getAsJsonArray("frames").size() == 1200, "1200 frames");
        check(take.getAsJsonArray("events").size() == 6, "event families");
        check(take.getAsJsonArray("hulls").isEmpty(), "tail");
        System.out.println(writer.summary());
    }

    public static void main(String[] args) throws Exception {
        Path folder = Path.of(args[0]);
        geometry();
        backpressure(folder);
        minute(folder);
        System.out.println("Capture checks passed: " + checks);
    }
}
