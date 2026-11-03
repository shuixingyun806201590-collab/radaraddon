package com.yourname.radaraddon.vs2;

import java.util.concurrent.ConcurrentHashMap;

/** VS2ReflectionHelper.getDouble's accessor table of one receiver class (spark 11-03). Top-level: read on the tick path. */
final class NumAccessByClass extends ClassValue<ConcurrentHashMap<String, Object>> {
    @Override
    protected ConcurrentHashMap<String, Object> computeValue(Class<?> type) {
        return new ConcurrentHashMap<>();
    }
}
