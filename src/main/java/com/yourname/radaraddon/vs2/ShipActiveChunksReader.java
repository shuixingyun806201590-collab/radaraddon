package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonLog;
import net.minecraft.world.level.ChunkPos;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;

/**
 * VSR-1 reflection behind {@link VsPhysics#activeChunks}: {@code ship.getActiveChunksSet().forEach(IntBinaryConsumer)}
 * with a proxy consumer, so VS's internal key packing is never assumed. Returns {@code ChunkPos.asLong} keys; empty
 * when VS does not expose the set (callers fall back or skip). Business code calls {@link VsPhysics}.
 */
public final class ShipActiveChunksReader {
    private static boolean warned;

    private ShipActiveChunksReader() {}

    public static long[] read(@Nullable Object ship) {
        if (ship == null) return new long[0];
        try {
            Method get = ReflectCache.publicMethod(ship.getClass(), "getActiveChunksSet");
            Object set = get == null ? null : get.invoke(ship);
            if (set == null) return new long[0];
            Method each = null;
            Class<?> consumer = null;
            for (Method m : set.getClass().getMethods()) {
                if (!m.getName().equals("forEach") || m.getParameterCount() != 1) continue;
                Class<?> t = m.getParameterTypes()[0];
                if (!t.isInterface()) continue;
                for (Method a : t.getMethods()) {
                    Class<?>[] p = a.getParameterTypes();
                    if (a.getName().equals("accept") && p.length == 2 && p[0] == int.class && p[1] == int.class) {
                        each = m;
                        consumer = t;
                    }
                }
                if (each != null) break;
            }
            if (each == null) {
                if (!warned) {
                    warned = true;
                    RadarAddonLog.warn("[VSR] " + set.getClass().getName() + " has no forEach(IntBinaryConsumer); callers fall back");
                }
                return new long[0];
            }
            long[][] out = {new long[16]};
            int[] n = {0};
            Object proxy = Proxy.newProxyInstance(consumer.getClassLoader(), new Class<?>[]{consumer},
                    (self, method, args) -> {
                        if (method.getName().equals("accept") && args != null && args.length == 2) {
                            if (n[0] == out[0].length) out[0] = Arrays.copyOf(out[0], n[0] * 2);
                            out[0][n[0]++] = ChunkPos.asLong((Integer) args[0], (Integer) args[1]);
                            return null;
                        }
                        return switch (method.getName()) {
                            case "hashCode" -> System.identityHashCode(self);
                            case "equals" -> self == args[0];
                            case "toString" -> "ShipActiveChunksReader";
                            default -> null;
                        };
                    });
            each.invoke(set, proxy);
            return Arrays.copyOf(out[0], n[0]);
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (!warned) {
                warned = true;
                RadarAddonLog.warn("[VSR] reading VS active chunks failed (logged once); callers fall back", e);
            }
            return new long[0];
        }
    }
}
