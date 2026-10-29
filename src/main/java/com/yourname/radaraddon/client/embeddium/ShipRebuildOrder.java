package com.yourname.radaraddon.client.embeddium;

import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.client.vsr.ShipRenderHealConfig;

import java.util.ArrayList;
import java.util.Deque;
import java.util.Map;
import java.util.function.Predicate;

/**
 * VSR-1 backport of VS 2.4.0's Sodium rebuild-order fix (VS issue #976; commits 2d3296d1/3e7b4bcf/c238b7fb).
 * VS 2.3.0-beta.10..12 append ship sections to the END of Embeddium's rebuild queues, and the shared per-frame
 * budget for REBUILD/INITIAL_BUILD is spent on world sections first, so a new ship's sections can wait
 * indefinitely while the world keeps producing work. Called from the Embeddium mixin after VS has merged its
 * ship lists; moves shipyard sections to the front, keeping relative order. No Sodium types here
 * (outside mixin.* so the class can be loaded normally).
 */
public final class ShipRebuildOrder {
    private static boolean warned;

    private ShipRebuildOrder() {}

    /** Stable partition of every queue: elements matching {@code isShip} first. Returns how many moved forward. */
    public static <T> int shipFirst(Map<?, ? extends Deque<T>> lists, Predicate<T> isShip) {
        if (lists == null) return 0;
        int moved = 0;
        ArrayList<T> ships = new ArrayList<>();
        ArrayList<T> rest = new ArrayList<>();
        for (Deque<T> queue : lists.values()) {
            if (queue == null || queue.isEmpty()) continue;
            ships.clear();
            rest.clear();
            boolean seenWorld = false, outOfOrder = false;
            for (T item : queue) {
                if (isShip.test(item)) {
                    ships.add(item);
                    if (seenWorld) outOfOrder = true;
                } else {
                    rest.add(item);
                    seenWorld = true;
                }
            }
            if (!outOfOrder) continue;
            queue.clear();
            queue.addAll(ships);
            queue.addAll(rest);
            moved += ships.size();
        }
        return moved;
    }

    /** Mixin entry: guarded by the config switch; a failure is logged once with its stack and the queue left as is. */
    public static <T> void apply(Map<?, ? extends Deque<T>> lists, Predicate<T> isShip) {
        try {
            if (!ShipRenderHealConfig.rebuildOrderEnabled()) return;
            shipFirst(lists, isShip);
        } catch (RuntimeException | LinkageError e) {
            if (!warned) {
                warned = true;
                RadarAddonLog.warn("[VSR] ship rebuild-order backport failed (logged once); Embeddium order unchanged", e);
            }
        }
    }
}
