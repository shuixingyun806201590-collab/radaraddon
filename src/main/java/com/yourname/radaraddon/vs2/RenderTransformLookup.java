package com.yourname.radaraddon.vs2;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Receiver-specific, unbound handles. Negative lookups do not repeatedly throw for server ships. */
public final class RenderTransformLookup extends ClassValue<MethodHandle> {
    private final String name;

    RenderTransformLookup(String name) {
        this.name = name;
    }

    @Override
    protected MethodHandle computeValue(Class<?> type) {
        try {
            var m = type.getMethod(name);
            m.trySetAccessible();
            return MethodHandles.lookup().unreflect(m).asType(MethodType.methodType(Object.class, Object.class));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    Object read(Object receiver) {
        if (receiver == null) return null;
        MethodHandle getter = get(receiver.getClass());
        if (getter == null) return null;
        try {
            return (Object) getter.invokeExact(receiver);
        } catch (Throwable error) {
            if (error instanceof Error fatal) throw fatal;
            return null;
        }
    }
}
