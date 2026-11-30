package com.yourname.radaraddon.gps;

import java.lang.reflect.RecordComponent;
import java.util.IdentityHashMap;
import net.minecraft.core.Holder;
import net.minecraft.util.CubicSpline;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/** Check the original objects before calling mapAll. A mod function can omit itself from that traversal. */
final class GpsSeedNoiseInputs {
    private final IdentityHashMap<Object, Boolean> done = new IdentityHashMap<>();

    static boolean known(NoiseRouter router) {
        try {
            return new GpsSeedNoiseInputs().visit(router, 0);
        } catch (ReflectiveOperationException | SecurityException unavailable) {
            return false;
        }
    }

    private boolean visit(Object node, int depth) throws ReflectiveOperationException {
        if (node == null || depth > 256) return false;
        Boolean previous = done.putIfAbsent(node, Boolean.FALSE);
        if (previous != null) return previous;
        if (done.size() > 16_384 || !inspect(node, depth)) return false;
        done.put(node, Boolean.TRUE);
        return true;
    }

    private boolean inspect(Object node, int depth) throws ReflectiveOperationException {
        Class<?> type = node.getClass();
        if (type == BlendedNoise.class) return true;
        if (type == DensityFunction.NoiseHolder.class) {
            var noise = (DensityFunction.NoiseHolder)node;
            var holder = noise.noiseData();
            return standardHolder(holder) && holder.isBound()
                    && holder.value() != null && holder.value().getClass() == NormalNoise.NoiseParameters.class
                    && (noise.noise() == null || noise.noise().getClass() == NormalNoise.class);
        }
        if (node instanceof Holder<?> holder) {
            return standardHolder(holder) && holder.isBound() && visit(holder.value(), depth+1);
        }
        if (type == CubicSpline.Constant.class) return true;
        if (node instanceof CubicSpline.Multipoint<?,?> spline) {
            if (!visit(spline.coordinate(), depth+1)) return false;
            for (var child : spline.values()) if (!visit(child, depth+1)) return false;
            return true;
        }
        if (type != NoiseRouter.class && type.getNestHost() != DensityFunctions.class) return false;
        if (type.isEnum()) return true;
        if (!type.isRecord()) return false;
        // Record signatures in 1.20.1 describe every input. Ignore numeric components and
        // built-in operation enums, inspect each actual function, holder and spline object.
        for (RecordComponent field : type.getRecordComponents()) {
            if (field.getType().isPrimitive() || (field.getType().isEnum()
                    && field.getType().getNestHost() == DensityFunctions.class)) continue;
            var getter = field.getAccessor();
            if (!getter.canAccess(node) && !getter.trySetAccessible()) return false;
            if (!visit(getter.invoke(node), depth+1)) return false;
        }
        return true;
    }

    private static boolean standardHolder(Holder<?> holder) {
        return holder != null && (holder.getClass() == Holder.Direct.class || holder.getClass() == Holder.Reference.class);
    }
}
