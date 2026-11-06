package com.yourname.radaraddon.vs2;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

/**
 * 施力/静态切换热路径用的反射缓存：按具体类缓存 {@code getMethod} 结果，<b>未命中也缓存</b>，
 * 避免每次调用都抛 NoSuchMethodException。只做查找缓存，不改调用语义。
 */
public final class ReflectCache {

    private static final ClassValue<ConcurrentHashMap<String, Optional<Method>>> PUBLIC = new ClassValue<>() {
        @Override
        protected ConcurrentHashMap<String, Optional<Method>> computeValue(Class<?> type) {
            return new ConcurrentHashMap<>();
        }
    };

    private static final ClassValue<ConcurrentHashMap<String, Optional<Class<?>>>> CLASS_BY_LOADER = new ClassValue<>() {
        @Override
        protected ConcurrentHashMap<String, Optional<Class<?>>> computeValue(Class<?> type) {
            return new ConcurrentHashMap<>();
        }
    };

    private ReflectCache() {}

    /** 等价于 {@code owner.getMethod(name, params)}，找不到返回 null（结果按类缓存）。 */
    @Nullable
    public static Method publicMethod(@Nullable Class<?> owner, String name, Class<?>... params) {
        if (owner == null || name == null) return null;
        ConcurrentHashMap<String, Optional<Method>> map = PUBLIC.get(owner);
        String key = key(name, params);
        Optional<Method> cached = map.get(key);
        if (cached == null) {
            Method found;
            try {
                found = owner.getMethod(name, params);
            } catch (NoSuchMethodException | LinkageError | RuntimeException e) {
                // RuntimeException: on a dedicated server, resolving a class's public methods can hit a mod's mixin method whose
                // signature names a client class (RuntimeDistCleaner "invalid dist DEDICATED_SERVER"); user 11-06 server log: it
                // escaped here from VsEntityShip on ServerPlayer and kicked a player every tick ("Internal server error")
                found = null;
            }
            cached = Optional.ofNullable(found);
            Optional<Method> prev = map.putIfAbsent(key, cached);
            if (prev != null) cached = prev;
        }
        return cached.orElse(null);
    }

    /** {@code owner.getMethods()} 中第一个同名且参数个数相同的方法（结果按类缓存）。 */
    @Nullable
    public static Method firstPublicMethod(@Nullable Class<?> owner, String name, int paramCount) {
        if (owner == null || name == null) return null;
        ConcurrentHashMap<String, Optional<Method>> map = PUBLIC.get(owner);
        String key = name + "/#" + paramCount;
        Optional<Method> cached = map.get(key);
        if (cached == null) {
            Method found = null;
            try {
                for (Method m : owner.getMethods()) {
                    if (name.equals(m.getName()) && m.getParameterCount() == paramCount) {
                        found = m;
                        break;
                    }
                }
            } catch (LinkageError | RuntimeException ignored) {   // see publicMethod
                found = null;
            }
            cached = Optional.ofNullable(found);
            Optional<Method> prev = map.putIfAbsent(key, cached);
            if (prev != null) cached = prev;
        }
        return cached.orElse(null);
    }

    /** 等价于 {@code Class.forName(name, true, context.getClassLoader())}，找不到返回 null（按 context 类缓存）。 */
    @Nullable
    public static Class<?> classVia(@Nullable Class<?> context, String name) {
        if (context == null || name == null) return null;
        ConcurrentHashMap<String, Optional<Class<?>>> map = CLASS_BY_LOADER.get(context);
        Optional<Class<?>> cached = map.get(name);
        if (cached == null) {
            Class<?> found;
            try {
                found = Class.forName(name, true, context.getClassLoader());
            } catch (ClassNotFoundException | LinkageError | RuntimeException e) {   // see publicMethod
                found = null;
            }
            cached = Optional.ofNullable(found);
            Optional<Class<?>> prev = map.putIfAbsent(name, cached);
            if (prev != null) cached = prev;
        }
        return cached.orElse(null);
    }

    private static String key(String name, Class<?>[] params) {
        if (params == null || params.length == 0) return name;
        StringBuilder sb = new StringBuilder(name).append('(');
        for (Class<?> p : params) {
            sb.append(p == null ? "null" : p.getName()).append(',');
        }
        return sb.append(')').toString();
    }
}
