package com.yourname.radaraddon.mixin.perf;

import com.google.common.collect.ImmutableList;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.material.MaterialRuleList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Index the immutable rule list built by NoiseChunk without an iterator,
 * varargs or a cancellable callback per sample. Leave other fillers alone.
 */
@Mixin(value = NoiseChunk.class, priority = 850, remap = false)
abstract class MixinNoiseMaterialRules {
    @Unique private static final boolean RADARADDON_INDEX_MATERIALS = radaraddon$plainMaterialList();

    @Unique private static boolean radaraddon$plainMaterialList() {
        if (Boolean.getBoolean("radaraddon.disableIndexedMaterialRules")) return false;
        try {
            // Vanilla record: one list field, one accessor, three Object methods,
            // and calculate. A foreign hook or overwrite must keep its own path.
            Class<?> type = MaterialRuleList.class;
            Method[] methods = type.getDeclaredMethods();
            if (!type.isRecord() || type.getDeclaredFields().length != 1 || methods.length != 5) return false;
            for (Method m : methods) {
                if (m.getReturnType() != BlockState.class || m.getParameterCount() != 1
                        || m.getParameterTypes()[0] != DensityFunction.FunctionContext.class) continue;
                for (var a : m.getDeclaredAnnotations())
                    if (!a.annotationType().getName().equals("javax.annotation.Nullable")) return false;
                return true;
            }
        } catch (RuntimeException | LinkageError | java.lang.annotation.AnnotationFormatError unavailable) {
            return false;
        }
        return false;
    }

    @Unique private static BlockState radaraddon$evaluateMaterial(NoiseChunk.BlockStateFiller filler,
                                                                DensityFunction.FunctionContext context) {
        if (RADARADDON_INDEX_MATERIALS && filler instanceof MaterialRuleList material) {
            List<NoiseChunk.BlockStateFiller> list = material.materialRuleList();
            if (list instanceof ImmutableList<?>) {
                for (int i = 0, n = list.size(); i < n; i++) {
                    BlockState state = list.get(i).calculate(context);
                    if (state != null) return state;
                }
                return null;
            }
        }
        return filler.calculate(context);
    }

    @Redirect(method = "getInterpolatedState()Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseChunk$BlockStateFiller;calculate(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)Lnet/minecraft/world/level/block/state/BlockState;"),
            require = 0, remap = false)
    private BlockState radaraddon$namedMaterial(NoiseChunk.BlockStateFiller filler, DensityFunction.FunctionContext context) {
        return radaraddon$evaluateMaterial(filler, context);
    }

    @Redirect(method = "m_209247_()Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseChunk$BlockStateFiller;m_207387_(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)Lnet/minecraft/world/level/block/state/BlockState;"),
            require = 0, remap = false)
    private BlockState radaraddon$srgMaterial(NoiseChunk.BlockStateFiller filler, DensityFunction.FunctionContext context) {
        return radaraddon$evaluateMaterial(filler, context);
    }
}
