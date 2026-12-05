package com.yourname.radaraddon.mixin;

import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.Arrays;

/** Experimental single-variable trial: only vanilla structure-density ADD batches. */
@Mixin(targets = "net.minecraft.world.level.levelgen.DensityFunctions$Ap2", remap = false)
public abstract class MixinDensityAddScratch {
    @Shadow @Final private DensityFunctions.TwoArgumentSimpleFunction.Type f_208397_;
    @Shadow @Final private DensityFunction f_208399_;
    @Unique private static volatile boolean radaraddon$confirmed;
    @Unique private static final boolean radaraddon$reuse = Boolean.getBoolean("radar.perf.ap2Reuse");
    // [0] owned scratch, [1] non-null only while borrowed. No world/provider is retained.
    @Unique private static final ThreadLocal<double[][]> radaraddon$scratch =
            ThreadLocal.withInitial(() -> new double[2][]);

    // Left side has already completed exactly once. Unknown operations/providers keep vanilla.
    @Inject(method = "m_207362_([DLnet/minecraft/world/level/levelgen/DensityFunction$ContextProvider;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/DensityFunction;m_207362_([DLnet/minecraft/world/level/levelgen/DensityFunction$ContextProvider;)V",
                    ordinal = 0, shift = At.Shift.AFTER, remap = false), cancellable = true, require = 1, remap = false)
    private void radaraddon$reuseAdd(double[] output, DensityFunction.ContextProvider provider, CallbackInfo ci) {
        if (!radaraddon$reuse || f_208397_ != DensityFunctions.TwoArgumentSimpleFunction.Type.ADD
                || output.length == 0 || output.length > 4096 || provider == null
                || provider.getClass() != NoiseChunk.class || f_208399_ == null
                || f_208399_.getClass() != Beardifier.class) return;
        double[][] slot = radaraddon$scratch.get();
        if (slot[1] != null) return; // Nested work must not overwrite the outer batch.
        double[] temp = slot[0];
        boolean recycled = temp != null && temp.length == output.length;
        if (temp == null || temp.length != output.length) slot[0] = temp = new double[output.length];
        else Arrays.fill(temp, 0.0d); // Preserve NEWARRAY +0.0, including unwritten tails.
        slot[1] = temp;
        try {
            f_208399_.fillArray(temp, provider);
            // Do not update any output before RHS has fully succeeded.
            for (int i = 0; i < output.length; i++) output[i] = output[i] + temp[i];
            ci.cancel();
            if (recycled && !radaraddon$confirmed) {
                radaraddon$confirmed = true;
                System.out.println("[RadarAddon] AP2 scratch reuse active; bounded structure-density path");
            }
        } catch (RuntimeException | Error failure) {
            slot[0] = null;
            throw failure;
        } finally {
            slot[1] = null;
        }
    }
}
