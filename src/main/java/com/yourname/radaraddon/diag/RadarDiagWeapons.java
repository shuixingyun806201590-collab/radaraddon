package com.yourname.radaraddon.diag;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** 发射、命中、击毁。服务端线程只加整数或 offer，不写盘。 */
public final class RadarDiagWeapons {

    private static final ArrayBlockingQueue<RadarDiagEvent> QUEUE = new ArrayBlockingQueue<>(4096);
    private static final ConcurrentHashMap<String, long[]> TOTALS = new ConcurrentHashMap<>();
    private static final AtomicLong KINETIC = new AtomicLong();
    private static final Map<Long, ShipBag> SHIPS = new HashMap<>();

    private RadarDiagWeapons() {}

    public static void launch(Entity missile) {
        if (!RadarDiagGate.on() || missile == null) return;
        String weapon = weaponOf(missile);
        add(weapon, 0, 1L);
        long ship = 0L;
        try {
            ship = missile.getPersistentData().getLong("target_ship");
        } catch (Throwable ignored) {}
        offer(RadarDiagEvent.LAUNCH, weapon, ship, shooter(missile), 0);
    }

    public static void detonate(Entity missile, String reason, long shipId, double surface) {
        if (!RadarDiagGate.on() || missile == null) return;
        String weapon = weaponOf(missile);
        boolean nan = reason != null && reason.contains("nan");
        boolean hit = !nan && (surface <= 16.0
                || (reason != null && (reason.contains("airburst") || reason.contains("hit") || reason.contains("prox"))));
        if (hit) add(weapon, 1, 1L);
        int tenths = surface > 100000 ? 1000000 : (int) Math.round(surface * 10.0);
        offer(hit ? RadarDiagEvent.HIT : RadarDiagEvent.MISS, weapon, shipId, shooter(missile), tenths);
    }

    public static void blast(Entity source) {
        if (!RadarDiagGate.on() || source == null) return;
        String weapon = weaponOf(source);
        long ship = 0L;
        boolean guided = false;
        try {
            CompoundTag tag = source.getPersistentData();
            ship = tag.getLong("target_ship");
            guided = tag.contains("target_ship") || tag.contains("x_target") || tag.getBoolean("radaraddon_aam");
        } catch (Throwable ignored) {}
        if (!guided) add(weapon, 1, 1L);
        offer(RadarDiagEvent.BLAST, weapon, ship, shooter(source), guided ? 0 : 1);
    }

    public static void kinetic() {
        if (!RadarDiagGate.on()) return;
        KINETIC.incrementAndGet();
    }

    public static void onAiSink(ServerLevel sl, Object blackboard, Object destroyType, BlockPos pos, long shipId) {
        if (!RadarDiagGate.on() || sl == null || blackboard == null) return;
        try {
            boolean friendly = (Boolean) blackboard.getClass().getField("isFriendly").get(blackboard);
            if (friendly) return;
            String type = String.valueOf(blackboard.getClass().getField("type").get(blackboard));
            if (type == null || !type.contains("ship")) return;
            String dtype = destroyType == null ? "" : String.valueOf(destroyType);
            if (!dtype.contains("NO_MASS")) return;
        } catch (Throwable t) {
            return;
        }
        offer(RadarDiagEvent.SINK, "sink", shipId, "", 0);
    }

    public static void drain() {
        long kinetic = KINETIC.getAndSet(0L);
        if (kinetic > 0L) {
            add("kinetic-block", 0, kinetic);
            add("kinetic-block", 1, kinetic);
            append("{\"kind\":\"kinetic\",\"n\":" + kinetic + ",\"t\":" + System.currentTimeMillis() + "}");
        }
        RadarDiagEvent ev;
        int guard = 0;
        while (guard++ < 8192 && (ev = QUEUE.poll()) != null) {
            apply(ev);
        }
        long now = System.currentTimeMillis();
        SHIPS.entrySet().removeIf(e -> now - e.getValue().lastMs > 600_000L);
    }

    public static void writeSummary() {
        try {
            Path dir = RadarDiagFiles.debugDir();
            Files.createDirectories(dir);
            List<Map.Entry<String, long[]>> rows = new ArrayList<>(TOTALS.entrySet());
            rows.sort(Comparator.comparingLong((Map.Entry<String, long[]> e) -> -snap(e.getValue(), 0)));
            StringBuilder sb = new StringBuilder(1024);
            sb.append("{\"weapons\":[");
            for (int i = 0; i < rows.size(); i++) {
                long[] c = rows.get(i).getValue();
                long f = snap(c, 0);
                long h = snap(c, 1);
                long k = snap(c, 2);
                if (i > 0) sb.append(',');
                sb.append("{\"id\":\"").append(RadarDiagFiles.esc(rows.get(i).getKey())).append('"');
                sb.append(",\"fired\":").append(f);
                sb.append(",\"hits\":").append(h);
                sb.append(",\"kills\":").append(k);
                sb.append(",\"hitRate\":");
                if (f <= 0) sb.append('0');
                else sb.append(String.format(Locale.ROOT, "%.3f", h / (double) f));
                sb.append('}');
            }
            sb.append("]}");
            Files.writeString(dir.resolve("weapons-summary.json"), sb.toString(), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {}
    }

    private static void apply(RadarDiagEvent ev) {
        if (ev.kind == RadarDiagEvent.SINK) {
            writeKill(ev);
            return;
        }
        String kind = switch (ev.kind) {
            case RadarDiagEvent.LAUNCH -> "launch";
            case RadarDiagEvent.HIT -> "hit";
            case RadarDiagEvent.MISS -> "miss";
            case RadarDiagEvent.BLAST -> "blast";
            default -> "other";
        };
        String line = "{\"kind\":\"" + kind + "\",\"weapon\":\"" + RadarDiagFiles.esc(ev.weapon)
                + "\",\"ship\":" + ev.ship + ",\"t\":" + ev.when
                + ",\"dist\":" + (ev.distTenths / 10.0)
                + ",\"shooter\":\"" + RadarDiagFiles.esc(ev.shooter) + "\"}";
        append(line);
        if (ev.ship == 0L) return;
        ShipBag bag = SHIPS.computeIfAbsent(ev.ship, id -> new ShipBag());
        bag.lastMs = ev.when;
        if (bag.lines.size() < 512) bag.lines.add(line);
        int[] wh = bag.byWeapon.computeIfAbsent(ev.weapon, w -> new int[2]);
        if (ev.kind == RadarDiagEvent.LAUNCH) wh[0]++;
        if (ev.kind == RadarDiagEvent.HIT || (ev.kind == RadarDiagEvent.BLAST && ev.distTenths == 1)) {
            wh[1]++;
            bag.lastWeapon = ev.weapon;
        }
    }

    private static void writeKill(RadarDiagEvent ev) {
        ShipBag bag = SHIPS.remove(ev.ship);
        StringBuilder card = new StringBuilder(512);
        card.append("{\"kind\":\"kill\",\"ship\":").append(ev.ship).append(",\"t\":").append(ev.when);
        card.append(",\"last\":\"").append(RadarDiagFiles.esc(bag == null ? "" : bag.lastWeapon)).append("\",\"weapons\":[");
        if (bag != null) {
            int i = 0;
            for (Map.Entry<String, int[]> e : bag.byWeapon.entrySet()) {
                if (e.getValue()[1] > 0) add(e.getKey(), 2, 1L);
                if (i++ > 0) card.append(',');
                card.append("{\"id\":\"").append(RadarDiagFiles.esc(e.getKey()))
                        .append("\",\"fired\":").append(e.getValue()[0])
                        .append(",\"hits\":").append(e.getValue()[1]).append('}');
            }
        }
        card.append("],\"rounds\":[");
        if (bag != null) {
            for (int i = 0; i < bag.lines.size(); i++) {
                if (i > 0) card.append(',');
                card.append(bag.lines.get(i));
            }
        }
        card.append("]}");
        append(card.toString());
    }

    private static void append(String line) {
        try {
            Path dir = RadarDiagFiles.debugDir();
            Files.createDirectories(dir);
            Path file = dir.resolve("engagements.jsonl");
            RadarDiagHealth.rotate(file, 4L * 1024L * 1024L);
            Files.writeString(file, line + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Throwable ignored) {}
    }

    private static void offer(int kind, String weapon, long ship, String shooter, int distTenths) {
        QUEUE.offer(new RadarDiagEvent(kind, weapon, ship, System.currentTimeMillis(), distTenths, shooter));
    }

    private static void add(String weapon, int slot, long n) {
        long[] c = TOTALS.computeIfAbsent(weapon, k -> new long[3]);
        synchronized (c) {
            c[slot] += n;
        }
    }

    private static long snap(long[] c, int slot) {
        synchronized (c) {
            return c[slot];
        }
    }

    private static String weaponOf(Entity e) {
        try {
            return e.getType().toShortString();
        } catch (Throwable t) {
            return e.getClass().getSimpleName();
        }
    }

    private static String shooter(Entity e) {
        try {
            if (!(e instanceof net.minecraft.world.entity.OwnableEntity own)) return "";
            Entity owner = own.getOwner();
            if (owner == null) return "";
            return owner.getUUID().toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static final class ShipBag {
        long lastMs;
        String lastWeapon = "";
        final ArrayList<String> lines = new ArrayList<>();
        final HashMap<String, int[]> byWeapon = new HashMap<>();
    }
}
