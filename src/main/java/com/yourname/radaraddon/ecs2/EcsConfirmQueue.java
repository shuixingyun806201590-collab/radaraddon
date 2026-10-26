package com.yourname.radaraddon.ecs2;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Semi-automatic queue: the planner offers recommendations, the operator confirms / vetoes / reassigns,
 * an optional timeout lets an unanswered card fire by itself. Runtime only (never saved).
 */
public final class EcsConfirmQueue {
    public static final int MAX = 16;
    /** A vetoed threat stays vetoed this long (or until it leaves the picture). */
    public static final long VETO_TICKS = 20L * 15;

    private final Map<UUID, EcsPending> pending = new LinkedHashMap<>();
    private final Map<UUID, Long> vetoUntil = new LinkedHashMap<>();
    private final Map<UUID, EcsShooterKind> preferred = new LinkedHashMap<>();
    private final Map<UUID, Long> manual = new LinkedHashMap<>();

    public void clear() {
        pending.clear();
        vetoUntil.clear();
        preferred.clear();
        manual.clear();
    }

    /** Keep the original creation tick so the timeout counts from the first offer. */
    public EcsPending offer(EcsPlanItem item, long now) {
        EcsPending old = pending.get(item.threat());
        EcsPending next = new EcsPending(item.threat(), item.kind(), item.shooterIndex(), item.cls(),
                old == null ? now : old.createdTick(), old != null && old.confirmed());
        if (old == null && pending.size() >= MAX) return null;
        pending.put(item.threat(), next);
        return next;
    }

    public boolean confirm(UUID id) {
        EcsPending p = pending.get(id);
        if (p == null) return false;
        pending.put(id, p.confirm());
        return true;
    }

    public int confirmAll() {
        int n = 0;
        for (Map.Entry<UUID, EcsPending> e : pending.entrySet()) {
            if (!e.getValue().confirmed()) n++;
            e.setValue(e.getValue().confirm());
        }
        return n;
    }

    public boolean veto(UUID id, long now) {
        boolean had = pending.remove(id) != null;
        vetoUntil.put(id, now + VETO_TICKS);
        return had;
    }

    public boolean vetoed(UUID id, long now) {
        Long until = vetoUntil.get(id);
        if (until == null) return false;
        if (now > until || now < until - VETO_TICKS) {
            vetoUntil.remove(id);
            return false;
        }
        return true;
    }

    /** Operator moves a threat to another weapon family (or back to the planner's choice with null). */
    public void reassign(UUID id, EcsShooterKind kind) {
        if (id == null) return;
        if (kind == null) preferred.remove(id);
        else preferred.put(id, kind);
        EcsPending p = pending.get(id);
        if (p != null && kind != null && p.kind() != kind) pending.remove(id);
    }

    public EcsShooterKind preferred(UUID id) {
        return preferred.get(id);
    }

    /** One manual engage order: honoured once by the next plan, in any mode but observe-only / hold. */
    public void manual(UUID id, long now) {
        if (id != null) manual.put(id, now);
    }

    public boolean takeManual(UUID id, long now) {
        Long at = manual.get(id);
        if (at == null) return false;
        if (now - at > 40 || now < at) {
            manual.remove(id);
            return false;
        }
        return true;
    }

    public void consumeManual(UUID id) {
        manual.remove(id);
    }

    /** Confirmed, or unanswered longer than the doctrine timeout (0 = never by itself). */
    public boolean ready(UUID id, long now, int autoConfirmSec) {
        EcsPending p = pending.get(id);
        if (p == null) return false;
        return p.confirmed() || (autoConfirmSec > 0 && now - p.createdTick() >= autoConfirmSec * 20L);
    }

    public boolean timedOut(UUID id, long now, int autoConfirmSec) {
        EcsPending p = pending.get(id);
        return p != null && !p.confirmed() && autoConfirmSec > 0 && now - p.createdTick() >= autoConfirmSec * 20L;
    }

    public void fired(UUID id) {
        pending.remove(id);
    }

    /** Drop cards whose threat is no longer recommended, and stale bookkeeping for gone threats. */
    public void retain(Set<UUID> recommended, Set<UUID> present) {
        pending.keySet().removeIf(id -> !recommended.contains(id));
        vetoUntil.keySet().removeIf(id -> !present.contains(id));
        preferred.keySet().removeIf(id -> !present.contains(id));
        manual.keySet().removeIf(id -> !present.contains(id));
    }

    public List<EcsPending> cards() {
        return new ArrayList<>(pending.values());
    }

    public Collection<UUID> pendingIds() {
        return List.copyOf(pending.keySet());
    }

    public int size() {
        return pending.size();
    }
}
