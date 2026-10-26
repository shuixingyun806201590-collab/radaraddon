package com.yourname.radaraddon.client.worldmap;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Raw DH calls only; no Minecraft level, block-color or renderer access on the worker. */
final class WorldMapDhReflectionSource implements WorldMapDhSource {
    private final Object repo;
    private final Method column;
    private final Method createCache;
    private final Method clearCache;
    private final Field success;
    private final Field payload;

    WorldMapDhReflectionSource(Object repo, Method column, Method createCache, Method clearCache,
                              Field success, Field payload) {
        this.repo = repo;
        this.column = column;
        this.createCache = createCache;
        this.clearCache = clearCache;
        this.success = success;
        this.payload = payload;
    }

    @Override
    public Object createCache() throws Exception {
        return createCache == null ? null : invoke(createCache, repo);
    }

    @Override
    public Object[] query(Object wrapper, int x, int z, Object cache) throws Exception {
        Object result = column.getParameterCount() >= 4
                ? invoke(column, repo, wrapper, x, z, cache)
                : invoke(column, repo, wrapper, x, z);
        if (result == null || !success.getBoolean(result)) return new Object[0];
        Object points = payload.get(result);
        return points instanceof Object[] array ? array : new Object[0];
    }

    @Override
    public void clearCache(Object cache) throws Exception {
        if (cache != null && clearCache != null) invoke(clearCache, cache);
    }

    private static Object invoke(Method method, Object target, Object... arguments) throws Exception {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException wrapped) {
            Throwable cause = wrapped.getCause();
            // Fatal VM failures must not become an ordinary missing terrain sample.
            if (cause instanceof Error error) throw error;
            if (cause instanceof Exception exception) throw exception;
            throw wrapped;
        }
    }
}
