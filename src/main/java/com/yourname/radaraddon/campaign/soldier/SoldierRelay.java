package com.yourname.radaraddon.campaign.soldier;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** One live bound per squad. Completion requires an arrival and a fresh report from that position. */
public final class SoldierRelay {
    private final Map<Integer, Long> present = new HashMap<>();
    private int substitute = -1;
    private final Map<Integer, Long> ready = new HashMap<>();
    private final Map<Integer, Long> moving = new HashMap<>();
    private final Set<Integer> arrived = new HashSet<>();
    private int group = -1, next = -1;
    private long start, retry, preferredUntil, tick = Long.MIN_VALUE;
    private boolean retreat;
    private int handoffs, failures;

    private void update(long now) {
        if (tick == now) return;
        tick = now;
        present.values().removeIf(t -> now - t > 2);
        if (group < 0) {
            int parity = 0, last = -1;
            for (int member : present.keySet()) {
                parity |= 1 << SoldierSquad.team(member);
                last = Math.max(member,last);
            }
            substitute = present.size() >= 2 && parity != 3 ? last : -1;
        }
        ready.values().removeIf(t -> now - t > 1);
        if (group < 0) return;
        moving.values().removeIf(t -> now - t > 2);
        if (moving.isEmpty()) {
            for (int member : arrived) {
                if (ready.containsKey(member)) {
                    next = group ^ 1;
                    preferredUntil = now + 55;
                    handoffs++;
                    end(now + 4);
                    return;
                }
            }
        }
        if (now - start >= 110 || moving.isEmpty() && arrived.isEmpty()) {
            failures++;
            next = -1;
            end(now + 25);
        }
    }

    private void end(long until) {
        moving.clear();
        arrived.clear();
        group = -1;
        retry = until;
    }

    public void report(int member, long now, boolean stable) {
        update(now);
        present.put(member,now);
        if (stable) ready.put(member, now);
        else ready.remove(member);
    }

    public boolean mayStart(int member, boolean mg, boolean withdrawing, long now) {
        update(now);
        int side = teamFor(member);
        if (now < retry || group >= 0 && (side != group || now - start > 12 || retreat != withdrawing)) return false;
        if (group < 0 && next >= 0 && now < preferredUntil && side != next) return false;
        if (mg && !withdrawing && handoffs == 0) return false;
        for (int other : ready.keySet()) if (teamFor(other) != side) return true;
        return false;
    }

    public void moving(int member, boolean withdrawing, long now) {
        update(now);
        if (group < 0) {
            group = teamFor(member);
            start = now;
            retreat = withdrawing;
        }
        ready.remove(member);
        moving.put(member, now);
    }

    public void finish(int member, boolean reached) {
        if (moving.remove(member) != null && reached) arrived.add(member);
    }

    public int teamFor(int member) {
        return SoldierSquad.team(member) ^ (substitute == member ? 1 : 0);
    }

    public void resetOrder() {
        next = -1;
        end(0);
    }

    public boolean unsupported(long now) {
        update(now);
        return group < 0 && (present.size() < 2 || ready.isEmpty());
    }

    /** Special action: still here, no stale handoff or readiness. */
    public void interrupt(int member,long now){
        if(!moving.containsKey(member) && !arrived.contains(member) && !ready.containsKey(member)
                && !present.containsKey(member))return;
        remove(member);
        update(now);
    }

    public void remove(int member) {
        present.remove(member);
        ready.remove(member);
        moving.remove(member);
        arrived.remove(member);
    }

    public boolean supporting(int member, long now) {
        update(now);
        return group >= 0 && group != teamFor(member);
    }

    public int handoffs() { return handoffs; }
    public int failures() { return failures; }
    public int group() { return group; }
}
