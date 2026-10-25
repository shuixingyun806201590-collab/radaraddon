package com.yourname.radaraddon.client.observer;

import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.ToLongFunction;

/** A frame's explicit selection owns cache residency; drawing other hulls cannot pin them. */
final class ReplayMeshesRetention {
    static <T> long retain(Map<Long,T> cache,Set<Long> wanted,ToLongFunction<T> bytes,Consumer<T> release) {
        long removed=0;
        var iterator=cache.entrySet().iterator();
        while(iterator.hasNext()) {
            var entry=iterator.next();
            if(wanted.contains(entry.getKey()))continue;
            removed+=bytes.applyAsLong(entry.getValue());release.accept(entry.getValue());iterator.remove();
        }
        return removed;
    }
}
