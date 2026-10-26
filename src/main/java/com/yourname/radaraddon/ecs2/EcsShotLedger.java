package com.yourname.radaraddon.ecs2;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntPredicate;

/**
 * Per-console shot ledger and statistics (runtime only). Outcome rules follow EcsEngageBook:
 * a receipt is a hit, a vanished threat is LOST (unconfirmed), never a kill.
 */
public final class EcsShotLedger {
    public static final int MAX_THREATS = 64;
    public static final int MAX_SHOTS_PER_THREAT = 6;
    /** A resolved row is kept this long for the threat ladder / statistics display. */
    public static final long KEEP_TICKS = 200;
    /** Extra time an interceptor in an unloaded section is still counted as flying. */
    public static final long UNLOADED_GRACE = 20L * 60;

    private final Map<UUID, List<EcsShot>> rows = new LinkedHashMap<>();
    private final long[] fired = new long[EcsShooterKind.values().length];
    private long hits, gunKills, misses, lost, superseded;

    public void clear() {
        rows.clear();
    }

    public void resetStats() {
        java.util.Arrays.fill(fired, 0);
        hits = gunKills = misses = lost = superseded = 0;
    }

    public void launched(UUID threat, EcsShooterKind kind, int interceptorId, long now, long expectTick) {
        if (threat == null || kind == null) return;
        List<EcsShot> list = rows.computeIfAbsent(threat, k -> new ArrayList<>());
        if (list.size() >= MAX_SHOTS_PER_THREAT) list.remove(0);
        list.add(new EcsShot(kind, interceptorId, now, expectTick, EcsShotState.LIVE, now));
        if (kind != EcsShooterKind.CIWS && kind != EcsShooterKind.RCWS) fired[kind.ordinal()]++;
        trim();
    }

    /** Gun engagement: one row per threat while the guns are on it, never counted as a launched round. */
    public void gunEngaged(UUID threat, EcsShooterKind kind, long now) {
        if (threat == null) return;
        List<EcsShot> list = rows.computeIfAbsent(threat, k -> new ArrayList<>());
        for (EcsShot s : list) if (s.kind() == kind && s.state() == EcsShotState.LIVE) return;
        list.add(new EcsShot(kind, 0, now, now + 20L * 30, EcsShotState.LIVE, now));
        if (kind == EcsShooterKind.CIWS || kind == EcsShooterKind.RCWS) fired[kind.ordinal()]++;
        trim();
    }

    private void trim() {
        while (rows.size() > MAX_THREATS) {
            Iterator<UUID> it = rows.keySet().iterator();
            it.next();
            it.remove();
        }
    }

    public int live(UUID threat) {
        return count(threat, EcsShotState.LIVE, true);
    }

    /** Missile rounds fired at this threat (gun rows excluded). */
    public int fired(UUID threat) {
        return count(threat, null, true);
    }

    private int count(UUID threat, EcsShotState state, boolean missilesOnly) {
        List<EcsShot> list = rows.get(threat);
        if (list == null) return 0;
        int n = 0;
        for (EcsShot s : list) {
            if (missilesOnly && !s.kind().missile()) continue;
            if (state == null || s.state() == state) n++;
        }
        return n;
    }

    /** Kinds with a live row on this threat, as {@link EcsShooterKind#bit()} mask. */
    public int liveMask(UUID threat) {
        List<EcsShot> list = rows.get(threat);
        int m = 0;
        if (list != null) for (EcsShot s : list) if (s.state() == EcsShotState.LIVE) m |= s.kind().bit();
        return m;
    }

    public List<EcsShot> shots(UUID threat) {
        List<EcsShot> list = rows.get(threat);
        return list == null ? List.of() : List.copyOf(list);
    }

    public java.util.Set<UUID> threats() {
        return java.util.Set.copyOf(rows.keySet());
    }

    /**
     * Resolve live rows of one threat.
     * @param threatAlive  the threat still resolves (logical identity, not only world entities)
     * @param interceptor  whether an interceptor entity id is still flying
     * @param receipt      hit receipt for this threat, or null
     * @param stillGunned  guns are still assigned (gun rows end when they stop)
     * @return rows that changed to a state worth a log line (gun misses are silent), in order
     */
    public List<EcsShot> resolve(UUID threat, boolean threatAlive, IntPredicate interceptor,
                                    EcsHitReceipt receipt, boolean stillGunned, long now) {
        List<EcsShot> list = rows.get(threat);
        if (list == null) return List.of();
        List<EcsShot> out = new ArrayList<>(2);
        for (int i = 0; i < list.size(); i++) {
            EcsShot s = list.get(i);
            if (s.state() != EcsShotState.LIVE) continue;
            EcsShotState next = null;
            if (receipt != null && receipt.tick() >= s.launchTick()) {
                boolean mine = receipt.kind() == s.kind()
                        && (s.interceptorId() == 0 || receipt.interceptorId() == 0 || receipt.interceptorId() == s.interceptorId());
                next = mine ? EcsShotState.HIT : EcsShotState.SUPERSEDED;
            } else if (!threatAlive) {
                next = EcsShotState.LOST;
            } else if (!s.kind().missile()) {
                if (!stillGunned || now > s.expectTick()) next = EcsShotState.MISS;
            } else if (s.interceptorId() != 0 && !interceptor.test(s.interceptorId())) {
                // A VLS interceptor that died without a receipt self-destructed or was decoyed.
                next = EcsShotState.MISS;
            } else if (now > s.expectTick() + (s.interceptorId() != 0 ? UNLOADED_GRACE : 0)) {
                // A round we could not follow (fleet hatch, unloaded section) is only overdue: unconfirmed, not a miss.
                next = EcsShotState.LOST;
            }
            if (next == null) continue;
            EcsShot done = s.with(next, now);
            list.set(i, done);
            switch (next) {
                case HIT -> { if (s.kind().missile()) hits++; else gunKills++; out.add(done); }
                case MISS -> { if (s.kind().missile()) { misses++; out.add(done); } }
                case LOST -> { if (s.kind().missile()) { lost++; out.add(done); } }
                case SUPERSEDED -> { if (s.kind().missile()) { superseded++; out.add(done); } }
                default -> {}
            }
        }
        return out;
    }

    /** Drop rows whose last shot resolved long ago (the threat is no longer displayed). */
    public void expire(long now) {
        rows.values().removeIf(list -> list.stream().allMatch(s -> s.state() != EcsShotState.LIVE
                && now - s.stateTick() > KEEP_TICKS));
    }

    public long fired(EcsShooterKind k) {
        return fired[k.ordinal()];
    }

    public long hits() { return hits; }
    public long gunKills() { return gunKills; }
    public long misses() { return misses; }
    public long lost() { return lost; }
    public long superseded() { return superseded; }

    /** Percent of resolved missile shots with a receipt (gun kills counted apart); -1 before any resolved shot. */
    public int hitRatePct() {
        long resolved = hits + misses + lost;
        return resolved == 0 ? -1 : (int) Math.round(100.0 * hits / resolved);
    }
}
