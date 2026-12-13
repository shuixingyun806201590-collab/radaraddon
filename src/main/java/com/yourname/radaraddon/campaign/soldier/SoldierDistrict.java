package com.yourname.radaraddon.campaign.soldier;

import java.util.ArrayList;
import java.util.List;

/** Short-lived, squad-local building observations. No entity references or capture authority. */
public final class SoldierDistrict {
    public final List<int[]> windows = new ArrayList<>();
    public int cursor, x, y, z;
    private long scanTick = -1, refreshAt;
    private int anchorX, anchorZ, sentry = -1;
    private long holdUntil, sentryTick;
    private boolean occupied;
    private long anchor;
    private final java.util.Map<Long,Long> threatened = new java.util.HashMap<>();
    private final java.util.Map<Long,Long> visited = new java.util.HashMap<>();

    public static long key(int x,int z) {
        return ((long)x << 32) ^ (z & 0xffffffffL);
    }

    /** Only first-hand sightings create a short-lived contest, never a global enemy lookup. */
    public void contest(long building, long now) {
        threatened.put(building, now + 80);
        visited.remove(building);
    }

    public boolean contested(long building, long now) {
        return now < threatened.getOrDefault(building, Long.MIN_VALUE);
    }

    public double priority(long building, int member, int px, int pz, double gx, double gz, long now) {
        if (contested(building, now)) return 16;
        if (now < visited.getOrDefault(building, Long.MIN_VALUE)) return -100;
        if (occupied && now - sentryTick <= 40) {
            if (building == anchor) return now < holdUntil ? 4 : -100;
            if (now < holdUntil || hold(member, now)) return -100;
        }
        return progress(member,px,pz,gx,gz,now);
    }

    public boolean scan(int px, int py, int pz, long now) {
        if (scanTick == now) return false;
        scanTick = now;
        if (now >= refreshAt || cursor >= 625 && Math.hypot(px - x, pz - z) > 16) {
            windows.clear();
            visited.values().removeIf(t -> t <= now);
            threatened.values().removeIf(t -> t <= now);
            cursor = 0;
            x = px;
            y = py;
            z = pz;
            refreshAt = now + 240;
        }
        return cursor < 625;
    }

    public void arrived(int member, int px, int pz, long now) {
        arrived(member,px,pz,key(px,pz),now);
    }

    public void arrived(int member, int px, int pz, long building, long now) {
        if (!occupied || now - sentryTick > 40 || building != anchor && now >= holdUntil
                && (contested(building,now) || now >= visited.getOrDefault(building,Long.MIN_VALUE))) {
            if (occupied && building != anchor) visited.put(anchor, now + 300);
            anchor = building;
            occupied = true;
            anchorX = px;
            anchorZ = pz;
            sentry = member;
            holdUntil = now + 150;
        }
        if (building != anchor) return;
        if (contested(building,now)) holdUntil = Math.max(holdUntil, now + 40);
        if (member == sentry) sentryTick = now;
    }

    public boolean hold(int member, long now) {
        return occupied && now - sentryTick <= 40 && (now < holdUntil || member == sentry && now < holdUntil + 120);
    }

    public double progress(int member, int px, int pz, double gx, double gz, long now) {
        if (!occupied || now - sentryTick > 40 || hold(member, now)) return 0;
        double gain = Math.hypot(gx - anchorX, gz - anchorZ) - Math.hypot(gx - px, gz - pz);
        return gain < 4 ? -30 : Math.min(gain, 12);
    }
}
