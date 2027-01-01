package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignSiegeInfantryOrder;

import java.util.ArrayDeque;
import java.util.function.BiConsumer;

/** One defensive siege's transient orders. The commander in a conquest maintains its own roster. */
final class SiegeOrders {
    static final int MAX = 16;
    private final SiegeStrength wave = new SiegeStrength();
    private final ArrayDeque<SiegePending> pending = new ArrayDeque<>();
    private String blocked;

    int size() { return pending.size(); }
    String blocked() { return blocked; }

    boolean contains(int kind) {
        for (var p : pending) if (p.order.kind == kind) return true;
        return false;
    }

    void cancel(BiConsumer<CampaignSiegeInfantryOrder,String> drop) {
        while (!pending.isEmpty()) drop.accept(pending.removeFirst().order,"defence inactive");
        wave.suspend();
    }

    /** A failed or uncollected order retains its original deadline, even while all spawn slots are busy. */
    void expire(long now, BiConsumer<CampaignSiegeInfantryOrder,String> drop) {
        for (var it = pending.iterator(); it.hasNext();) {
            var p = it.next();
            String reason = stale(p, now);
            if (reason == null) continue;
            it.remove();
            drop.accept(p.order, reason);
        }
    }

    private String stale(SiegePending p, long now) {
        if (now - p.order.at > SoldierRoster.ORDER_TTL) return "order TTL";
        return p.wave >= 0 && p.wave != wave.generation() ? "superseded wave" : null;
    }

    /** Do not charge a garrison order to the current wave. It still occupies room in the town. */
    int due(long now, int live, int remote, int limit, long interval,
            BiConsumer<CampaignSiegeInfantryOrder,String> drop) {
        wave.due(now, live + remote, limit, interval);
        expire(now, drop);
        if (pending.size() >= MAX) { blocked = "queue full"; return 0; }
        int room = limit - live - remote, credit = wave.remaining();
        for (var p : pending) {
            room -= p.order.count;
            if (p.wave >= 0) credit -= p.order.count;
        }
        blocked = room <= 0 ? "town full or reserved" : credit <= 0 ? "wave spent or reserved" : null;
        return Math.max(0, Math.min(SiegeStrength.SQUAD, Math.min(room, credit)));
    }

    boolean busy(int sector) {
        for (var p : pending) if (p.order.sector == sector) return true;
        return false;
    }

    boolean offer(CampaignSiegeInfantryOrder order, boolean reinforcement) {
        if (pending.size() >= MAX || reinforcement && busy(order.sector)) return false;
        pending.addLast(new SiegePending(order, reinforcement ? wave.generation() : -1));
        return true;
    }

    /** A sleeping retry cannot occupy the head while another sector can deploy. */
    SiegePending ready(long now) {
        for (int n = pending.size(); n > 0; n--) {
            var p = pending.removeFirst();
            if (p.retryAt <= now) return p;
            pending.addLast(p);
        }
        return null;
    }

    boolean retry(SiegePending p, long now) {
        if (++p.failures >= 4 || pending.size() >= MAX) return false;
        p.retryAt = now + (40L << (p.failures - 1)); // 2, 4, 8 seconds
        pending.addLast(p);
        return true;
    }

    int allowed(SiegePending p, long now, int room) {
        if (stale(p,now) != null) return 0;
        return Math.max(0, Math.min(p.order.count, p.wave < 0 ? room : Math.min(room, wave.remaining())));
    }

    void joined(SiegePending p, int count) {
        if (p.wave < 0 || p.wave != wave.generation()) return;
        for (int n = 0; n < count; n++) wave.joined();
    }
}

/** Kept outside the campaign save and the immutable director order. */
final class SiegePending {
    final CampaignSiegeInfantryOrder order;
    final long wave;
    int failures;
    long retryAt;

    SiegePending(CampaignSiegeInfantryOrder order, long wave) {
        this.order = order;
        this.wave = wave;
        retryAt = order.at;
    }
}
