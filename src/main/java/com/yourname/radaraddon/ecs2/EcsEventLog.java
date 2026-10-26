package com.yourname.radaraddon.ecs2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Bounded engagement log and PPI flashes for one console (runtime only). */
public final class EcsEventLog {
    public static final int MAX = 32;
    public static final int MAX_FLASH = 8;
    public static final long FLASH_TICKS = 40;

    private final ArrayDeque<EcsLogEntry> lines = new ArrayDeque<>();
    private final ArrayDeque<EcsFlash> flashes = new ArrayDeque<>();
    private long seq;

    public static String shortId(UUID id) {
        return id == null ? "----" : id.toString().substring(0, 4).toUpperCase(java.util.Locale.ROOT);
    }

    public void add(long tick, EcsLogCode code, EcsShooterKind kind, EcsThreatClass cls, UUID target, int arg) {
        lines.addLast(new EcsLogEntry(tick, code, kind == null ? -1 : kind.code, cls == null ? -1 : cls.code, shortId(target), arg));
        while (lines.size() > MAX) lines.removeFirst();
        seq++;
    }

    public void flash(EcsLogCode code, double dx, double dy, double dz, long tick) {
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) return;
        flashes.addLast(new EcsFlash(code, (float) dx, (float) dy, (float) dz, tick));
        while (flashes.size() > MAX_FLASH) flashes.removeFirst();
    }

    public List<EcsLogEntry> recent(int n) {
        List<EcsLogEntry> all = new ArrayList<>(lines);
        return all.subList(Math.max(0, all.size() - n), all.size());
    }

    public List<EcsFlash> flashes(long now) {
        flashes.removeIf(f -> now - f.tick() > FLASH_TICKS || now < f.tick());
        return List.copyOf(flashes);
    }

    /** Monotonic count of lines ever added (HUD/sound edge detection). */
    public long seq() {
        return seq;
    }

    public void clear() {
        lines.clear();
        flashes.clear();
    }
}
