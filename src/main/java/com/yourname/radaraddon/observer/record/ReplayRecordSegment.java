package com.yourname.radaraddon.observer.record;

import com.yourname.radaraddon.observer.ObserverFeedShip;
import com.yourname.radaraddon.observer.ObserverFeedShot;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One segment of a server recording (OBS-07) for one dimension: the tables of a client replay file (codec v4, ReplayIO) built up frame by
 * frame on the server thread. frame(...) encodes one frame body exactly as ReplayIO reads it (poses, rounds by munition row, vanished
 * rounds) and returns its bytes for the IO thread, or ROLL when this file cannot take it (time, frame count, body / munition / kind table,
 * decoded budget) - the caller closes this segment and gives the frame to a fresh one. Nothing is changed before a frame is accepted, so
 * a refused frame leaves the tables as they were. header() is the immutable table snapshot the IO thread writes in front of the frames.
 * Pure Java; tick-thread only.
 */
public final class ReplayRecordSegment {
    /** frame(...) result when the segment is full; the caller rolls. */
    public static final byte[] ROLL = new byte[0];

    final String dimension;
    private final String mapKey;
    final com.yourname.radaraddon.observer.ReplayCombatTape combat=new com.yourname.radaraddon.observer.ReplayCombatTape();
    final int index;
    final long startTick, startedAtEpochMs;
    private final LinkedHashMap<Long, ReplayRecordBody> bodies = new LinkedHashMap<>();
    private final LinkedHashMap<UUID, Integer> rows = new LinkedHashMap<>();
    private final List<Integer> rowKinds = new ArrayList<>();
    private final List<String> rowKindNames = new ArrayList<>();
    private final LinkedHashMap<String, Integer> kinds = new LinkedHashMap<>();
    private Map<UUID, double[]> last = new HashMap<>();
    private long budget;
    private int frames;
    private long lastMillis = -1;
    private long encodedBytes;
    private int visualBlocks;

    public ReplayRecordSegment(String dimension, int index, long startTick, long startedAtEpochMs) {
        this(dimension, index, startTick, startedAtEpochMs, "");
    }

    public ReplayRecordSegment(String dimension, int index, long startTick, long startedAtEpochMs, String mapKey) {
        this.mapKey = mapKey;
        this.dimension = dimension;
        this.index = index;
        this.startTick = startTick;
        this.startedAtEpochMs = startedAtEpochMs;
        budget = text(dimension) + 48 + 2L * 1024 + text(ReplayRecordLimits.SCOPE_NOTE) + text(mapKey);
    }

    public int frames() {
        return frames;
    }

    public int bodies() {
        return bodies.size();
    }

    public int munitions() {
        return rows.size();
    }

    public long budget() {
        return budget;
    }

    public long encodedBytes() {
        return encodedBytes;
    }

    public long durationMs() {
        return Math.max(combat.end(), lastMillis);
    }

    public boolean knows(long shipId) {
        return bodies.containsKey(shipId);
    }

    /**
     * Encodes one frame or returns ROLL. Crewed hulls always get a body slot while the segment has one (else ROLL); uncrewed hulls only
     * while fewer than UNCREWED_BODY_SLOTS bodies exist (else they are left out of this segment). A first frame is never rolled: what
     * does not fit an empty segment is left out.
     */
    public byte[] frame(long tick, List<ReplayRecordHull> hulls, List<ObserverFeedShot> shots) {
        long millis = (tick - startTick) * 50L;
        boolean first = frames == 0;
        if (millis <= lastMillis || millis < 0) return null;   // same or earlier tick: nothing to add
        if (!first && (millis > ReplayRecordLimits.SEGMENT_MAX_MS || frames >= ReplayRecordLimits.SEGMENT_MAX_FRAMES || combat.full())) return ROLL;
        long cost = ReplayRecordLimits.FRAME_COST;
        // --- plan bodies ---
        List<ReplayRecordHull> posed = new ArrayList<>();
        List<ReplayRecordBody> fresh = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (ReplayRecordHull h : hulls) {
            if (h == null || h.pose() == null || !h.pose().valid() || !seen.add(h.id())) continue;
            if (posed.size() >= ReplayRecordLimits.MAX_BODIES) break;
            if (!bodies.containsKey(h.id())) {
                int total = bodies.size() + fresh.size();
                if (total >= ReplayRecordLimits.MAX_BODIES || (!h.crewed() && total >= ReplayRecordLimits.UNCREWED_BODY_SLOTS)) {
                    if (h.crewed() && !first) return ROLL;
                    continue;
                }
                ReplayRecordBody b = ReplayRecordBody.of(h);
                if (b == null) continue;
                fresh.add(b);
                cost += ReplayRecordLimits.BODY_COST + text(b.name()) + text(ReplayRecordLimits.BODY_NOTE);
            }
            posed.add(h);
        }
        // --- plan rounds ---
        List<ObserverFeedShot> taken = new ArrayList<>();
        LinkedHashMap<UUID, String> newRows = new LinkedHashMap<>();
        List<String> newKinds = new ArrayList<>();
        Set<UUID> present = new HashSet<>();
        for (ObserverFeedShot s : shots) {
            if (taken.size() >= ReplayRecordLimits.MAX_SHOTS) break;
            if (s == null || !s.valid() || !inWorld(s.x(), s.y(), s.z()) || !present.add(s.id())) continue;
            Integer row = rows.get(s.id());
            if (row != null) {
                if (!rowKindNames.get(row).equals(s.kind())) { present.remove(s.id()); continue; }   // one kind per round id
            } else {
                if (!kinds.containsKey(s.kind()) && !newKinds.contains(s.kind())) {
                    if (kinds.size() + newKinds.size() >= ReplayRecordLimits.MAX_KINDS) {
                        if (!first) return ROLL;
                        present.remove(s.id());
                        continue;
                    }
                    newKinds.add(s.kind());
                    cost += text(s.kind());
                }
                if (rows.size() + newRows.size() >= ReplayRecordLimits.MAX_MUNITIONS) {
                    if (!first) return ROLL;
                    present.remove(s.id());
                    continue;
                }
                newRows.put(s.id(), s.kind());
                cost += ReplayRecordLimits.MUNITION_COST;
            }
            taken.add(s);
            cost += ReplayRecordLimits.SHOT_COST + 48 + text(s.kind());   // ReplayIO.validate: 176 + kind text per round
        }
        List<UUID> gone = new ArrayList<>();
        for (UUID id : last.keySet()) {
            if (present.contains(id)) continue;
            if (gone.size() >= ReplayRecordLimits.MAX_SHOTS) break;
            gone.add(id);
            cost += ReplayRecordLimits.VANISH_COST + text(rowKindNames.get(rows.get(id)));
        }
        cost += (long) posed.size() * ReplayRecordLimits.POSE_COST;
        if (!first && budget + cost > ReplayRecordLimits.SEGMENT_DECODED_BUDGET) return ROLL;
        // --- commit ---
        for (ReplayRecordBody b : fresh) bodies.put(b.id(), b);
        for (String k : newKinds) kinds.put(k, kinds.size());
        for (Map.Entry<UUID, String> r : newRows.entrySet()) {
            rows.put(r.getKey(), rowKinds.size());
            rowKinds.add(kinds.get(r.getValue()));
            rowKindNames.add(r.getValue());
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(32 + posed.size() * 104 + taken.size() * 52 + gone.size() * 28);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeLong(millis);
            List<double[]> poses = new ArrayList<>(posed.size());
            List<Long> ids = new ArrayList<>(posed.size());
            for (ReplayRecordHull h : posed) {
                double[] p = pose(bodies.get(h.id()), h.pose());
                if (p == null) continue;
                poses.add(p);
                ids.add(h.id());
            }
            out.writeInt(poses.size());
            for (int i = 0; i < poses.size(); i++) {
                out.writeLong(ids.get(i));
                for (double d : poses.get(i)) out.writeDouble(d);
            }
            Map<UUID, double[]> now = new HashMap<>();
            out.writeInt(taken.size());
            for (ObserverFeedShot s : taken) {
                out.writeInt(rows.get(s.id()));
                out.writeDouble(s.x()); out.writeDouble(s.y()); out.writeDouble(s.z());
                boolean fast = Math.abs(s.vx()) > ReplayRecordLimits.MAX_SPEED || Math.abs(s.vy()) > ReplayRecordLimits.MAX_SPEED
                        || Math.abs(s.vz()) > ReplayRecordLimits.MAX_SPEED;
                out.writeDouble(fast ? 0 : s.vx()); out.writeDouble(fast ? 0 : s.vy()); out.writeDouble(fast ? 0 : s.vz());
                now.put(s.id(), new double[]{s.x(), s.y(), s.z()});
            }
            out.writeInt(gone.size());
            for (UUID id : gone) {
                double[] at = last.get(id);
                out.writeInt(rows.get(id));
                out.writeDouble(at[0]); out.writeDouble(at[1]); out.writeDouble(at[2]);
            }
            last = now;
        } catch (IOException e) {
            throw new UncheckedIOException(e);   // ByteArrayOutputStream never throws
        }
        budget += cost;
        // Enrich the v4 body table, not the per-frame stream. Optional appearance never evicts a pose/frame.
        for (ReplayRecordHull h : posed) appearance(h.id(), h.appearance());
        frames++;
        lastMillis = millis;
        byte[] out = bytes.toByteArray();
        encodedBytes += out.length;
        return out;
    }

    void appearance(long id, ReplayRecordAppearance appearance) {
        ReplayRecordBody before = bodies.get(id);
        if (before == null || appearance == null) return;
        ReplayRecordBody after = before.withAppearance(appearance);
        long delta = after.visualCost() - before.visualCost();
        int nextBlocks = visualBlocks + after.blocks() - before.blocks();
        if (nextBlocks > ReplayRecordLimits.MODEL_MAX_BLOCKS || budget + delta > ReplayRecordLimits.SEGMENT_DECODED_BUDGET) return;
        bodies.put(id, after);
        visualBlocks = nextBlocks;
        budget += delta;
    }

    /** Immutable tables for the file header; the IO thread writes it before the frames. */
    public ReplayRecordHeader header(String stopReason) {
        String reason = stopReason == null ? "" : stopReason;
        if (reason.length() > 300) reason = reason.substring(0, 300);
        List<UUID> ids = new ArrayList<>(rows.keySet());
        return new ReplayRecordHeader(dimension, mapKey, index, startedAtEpochMs, reason, List.copyOf(kinds.keySet()), ids, List.copyOf(rowKinds),
                List.copyOf(bodies.values()), frames, durationMs(),combat.events());
    }

    /** {position, axisX, axisY, axisZ} of the body's frozen anchor, or null when the basis is degenerate or out of the file's range. */
    static double[] pose(ReplayRecordBody body, ObserverFeedShip f) {
        double ax = f.xx(), ay = f.xy(), az = f.xz(), bx = f.yx(), by = f.yy(), bz = f.yz(), cx = f.zx(), cy = f.zy(), cz = f.zz();
        double dx = body.anchorX() - (f.minX() + f.maxX()) * .5, dy = body.anchorY() - (f.minY() + f.maxY()) * .5, dz = body.anchorZ() - (f.minZ() + f.maxZ()) * .5;
        double px = f.cx() + ax * dx + bx * dy + cx * dz, py = f.cy() + ay * dx + by * dy + cy * dz, pz = f.cz() + az * dx + bz * dy + cz * dz;
        double det = ax * (by * cz - bz * cy) - ay * (bx * cz - bz * cx) + az * (bx * cy - by * cx);
        if (!Double.isFinite(det) || det < 1e-9 || !inWorld(px, py, pz)) return null;
        double m = ReplayRecordLimits.MAX_AXIS;
        for (double v : new double[]{ax, ay, az, bx, by, bz, cx, cy, cz}) if (!(Math.abs(v) <= m)) return null;
        return new double[]{px, py, pz, ax, ay, az, bx, by, bz, cx, cy, cz};
    }

    static boolean inWorld(double x, double y, double z) {
        double m = ReplayRecordLimits.MAX_WORLD_COORD;
        return Math.abs(x) <= m && Math.abs(y) <= m && Math.abs(z) <= m;
    }

    /** The reader's charge for one string: 48 + 2 per byte (UTF-8 bytes ≥ chars, so this also covers ReplayIO.validate). */
    static long text(String s) {
        return 48 + 2L * s.getBytes(StandardCharsets.UTF_8).length;
    }
}
