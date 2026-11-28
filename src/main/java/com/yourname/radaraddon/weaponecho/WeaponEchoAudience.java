package com.yourname.radaraddon.weaponecho;

import java.util.*;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;

final class WeaponEchoAudience {
    final Set<UUID> nativeTracking = new HashSet<>();
    final Object2LongOpenHashMap<UUID> lastSent = new Object2LongOpenHashMap<>();
    final ArrayList<UUID> known = new ArrayList<>();
    final ArrayList<WeaponEchoPose> updates = new ArrayList<>();
    final ArrayList<NativeFlightSample> nativeRows = new ArrayList<>();
    final ArrayList<UUID> removals = new ArrayList<>();
    final WeaponEchoCandidate[] nearest = new WeaponEchoCandidate[WeaponEchoPolicy.MAX_BATCH];
    final double[] distances = new double[nearest.length];
    final int[] intervals = new int[nearest.length];
    int size;

    // Stable bounded insertion, avoiding a list of all candidates and TimSort scratch.
    boolean offer(WeaponEchoCandidate entry, double distance, int interval) {
        boolean full = size == nearest.length;
        if (full && distance >= distances[size - 1]) return false;
        int i = full ? size - 1 : size++;
        while (i > 0 && distance < distances[i - 1]) {
            nearest[i] = nearest[i - 1];
            distances[i] = distances[i - 1];
            intervals[i] = intervals[i - 1];
            i--;
        }
        nearest[i] = entry;
        distances[i] = distance;
        intervals[i] = interval;
        return !full;
    }

    boolean selected(UUID id) {
        for (int i = 0; i < size; i++) if (nearest[i].id.equals(id)) return true;
        return false;
    }

    void clearSelection() {
        Arrays.fill(nearest, 0, size, null);
        size = 0;
    }

    void reset() {
        clearSelection();
        updates.clear();
        removals.clear();
    }
}
