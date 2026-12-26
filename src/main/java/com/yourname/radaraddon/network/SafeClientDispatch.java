package com.yourname.radaraddon.network;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Dedicated-server safe: client hooks are named only by strings. */
public final class SafeClientDispatch {

    private static final Logger LOGGER = LogManager.getLogger();
    public static final String HOOKS = "com.yourname.radaraddon.client.ClientPacketHooks";

    private SafeClientDispatch() {}

    public static void run(String method, Class<?> argType, Object arg) {
        run(HOOKS, method, argType, arg);
    }

    public static void run(String hooksClass, String method, Class<?> argType, Object arg) {
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        try {
            ClientDispatchTarget.resolve(hooksClass, method, argType).invokeExact(arg);
        } catch (Throwable t) {
            LOGGER.error("[RadarAddon] Client hook {}.{} failed", hooksClass, method, t);
        }
    }
}

/** Initialized after the dist check. Hits probe the stored keys without allocating a lookup key. */
record ClientDispatchTarget(String owner, String name, Class<?> type, MethodHandle handle) {
    private static final int CAPACITY = 256;
    private static final AtomicReferenceArray<ClientDispatchTarget> CACHE = new AtomicReferenceArray<>(CAPACITY);
    private static final MethodType CALL = MethodType.methodType(void.class, Object.class);

    static MethodHandle resolve(String owner, String name, Class<?> type) throws ReflectiveOperationException {
        int hash = (owner.hashCode() * 31 + name.hashCode()) * 31 + type.hashCode();
        int slot = (hash ^ (hash >>> 16)) & (CAPACITY - 1);
        int probes = 0;
        for (; probes < CAPACITY; probes++) {
            ClientDispatchTarget entry = CACHE.get(slot);
            if (entry == null) break;
            if (entry.type == type && entry.name.equals(name) && entry.owner.equals(owner)) return entry.handle;
            slot = (slot + 1) & (CAPACITY - 1);
        }

        // Resolve outside locks: loading a hook can itself run client initialization.
        var method = Class.forName(owner).getMethod(name, type);
        MethodHandle target = MethodHandles.lookup().unreflect(method).asFixedArity().asType(CALL);
        var entry = new ClientDispatchTarget(owner, name, type, target);
        if (probes == CAPACITY) CACHE.set(slot, entry); // Full table: replace the home slot.
        else CACHE.compareAndSet(slot, null, entry);
        return target;
    }
}
