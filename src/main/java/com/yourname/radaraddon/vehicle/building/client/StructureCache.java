package com.yourname.radaraddon.vehicle.building.client;

import java.util.LinkedHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The extra eight entries cover spawn/remove packet overlap above the 24 active structures. */
final class StructureCache<K,V> {
    static final int LIMIT = 32;
    private final LinkedHashMap<K,V> entries = new LinkedHashMap<>(LIMIT, .75f, true);
    private final Supplier<V> create;
    private final Consumer<V> dispose;

    StructureCache(Supplier<V> create, Consumer<V> dispose) {
        this.create = create;
        this.dispose = dispose;
    }

    V get(K key) {
        V value = entries.get(key);
        if (value == null) {
            if (entries.size() >= LIMIT) remove(entries.keySet().iterator().next());
            entries.put(key, value = create.get());
        }
        return value;
    }

    void remove(K key) {
        V value = entries.remove(key);
        if (value != null) dispose.accept(value);
    }

    void clear() {
        entries.values().forEach(dispose);
        entries.clear();
    }
}
