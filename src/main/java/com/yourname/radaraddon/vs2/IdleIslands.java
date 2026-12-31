package com.yourname.radaraddon.vs2;

import java.util.*;
import java.util.function.LongPredicate;
import java.util.function.ToLongBiFunction;

/** Server-thread only. Never accept a partial graph or commit a partial freeze. */
final class IdleIslands {
    private final Map<Long, Set<Long>> sleeping = new HashMap<>();

    static Set<Long> collect(long root, Set<Long> loaded, Map<?, ?> links, ToLongBiFunction<Object, Long> other) {
        if (links == null || !loaded.contains(root)) return Set.of();
        if (!links.containsKey(root)) return Set.of(root);
        Set<Long> ids = new LinkedHashSet<>();
        ArrayDeque<Long> open = new ArrayDeque<>();
        ids.add(root);
        open.add(root);
        while (!open.isEmpty()) {
            Long id = open.remove();
            if (!(links.get(id) instanceof Collection<?> keys)) return Set.of();
            for (Object key : keys) {
                long next = other.applyAsLong(key, id);
                if (next <= 0 || !loaded.contains(next)
                        || !(links.get(next) instanceof Collection<?> reverse) || !reverse.contains(key)) return Set.of();
                if (ids.add(next)) {
                    if (ids.size() > 32) return Set.of();
                    open.add(next);
                }
            }
        }
        return Set.copyOf(ids);
    }

    Set<Long> members(long id) { return sleeping.get(id); }
    void clear() { sleeping.clear(); }

    boolean sleep(Set<Long> ids, LongPredicate ready, LongPredicate freeze, LongPredicate release) {
        if (ids.isEmpty()) return false;
        for (long id : ids) if (sleeping.containsKey(id) || !ready.test(id)) return false;
        List<Long> changed = new ArrayList<>(ids.size());
        boolean complete = false;
        try {
            for (long id : ids) {
                if (!freeze.test(id)) return false;
                changed.add(id);
            }
            for (long id : ids) sleeping.put(id, ids);
            complete = true;
            return true;
        } finally {
            if (!complete) for (long id : changed) release.test(id);
        }
    }

    boolean wake(long id, LongPredicate release) {
        Set<Long> group = sleeping.get(id);
        if (group == null) return release.test(id);
        boolean complete = true;
        for (long member : group) complete &= release.test(member);
        if (complete) for (long member : group) sleeping.remove(member);
        return complete;
    }
}
