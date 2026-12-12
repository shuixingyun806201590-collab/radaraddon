package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.world.FlightFramePressure;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
public abstract class MixinParticleEngineDebris {
    @Inject(method = {"destroy(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V",
            "m_107355_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"},
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$budgetFragments(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (FlightFramePressure.skipDebris()) {
            CombatPerfProbe.count(CombatPerfProbe.DEBRIS_SKIPPED);
            ci.cancel();
        }
    }
}
