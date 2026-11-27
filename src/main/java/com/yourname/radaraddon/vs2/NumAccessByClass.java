package com.yourname.radaraddon.vs2;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.concurrent.ConcurrentHashMap;

/** VS2ReflectionHelper.getDouble's accessor table of one receiver class (spark 11-03). Top-level: read on the tick path. */
final class NumAccessByClass extends ClassValue<ConcurrentHashMap<String, Object>> {
    /** Retain the reflective fallback for reference, static and non-numeric fields. */
    public static Object fieldAccessor(Field field) {
        Class<?> type = field.getType();
        if (!type.isPrimitive() || type == char.class || type == boolean.class || Modifier.isStatic(field.getModifiers())) return field;
        try {
            return MethodHandles.lookup().unreflectGetter(field).asType(MethodType.methodType(double.class, Object.class));
        } catch (IllegalAccessException inaccessible) {
            return field;
        }
    }

    public static double read(MethodHandle getter, Object receiver) throws Exception {
        try {
            return (double) getter.invokeExact(receiver);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new ReflectiveOperationException(failure);
        }
    }

    @Override
    protected ConcurrentHashMap<String, Object> computeValue(Class<?> type) {
        return new ConcurrentHashMap<>();
    }
}
