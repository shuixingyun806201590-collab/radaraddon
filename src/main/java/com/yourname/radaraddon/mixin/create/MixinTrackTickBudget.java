package com.yourname.radaraddon.mixin.create;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.trains.track.TrackBlock", remap = false)
abstract class MixinTrackTickBudget {
    @Unique private static MethodHandle radaraddon$admitTrack;
    @Unique private static MethodHandle radaraddon$trackCompleted;
    @Unique private static boolean radaraddon$skipTrackBudget;

    @Inject(method = {"m_213897_", "tick"}, at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void radaraddon$beforeTrackTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci)
            throws Throwable {
        if (radaraddon$skipTrackBudget) return;
        if (radaraddon$admitTrack == null) {
            try {
                Class<?> type = Class.forName("com.yourname.radaraddon.campaign.RailTickBudget");
                radaraddon$trackCompleted = MethodHandles.publicLookup().findStatic(type, "completed",
                        MethodType.methodType(void.class, ServerLevel.class));
                radaraddon$admitTrack = MethodHandles.publicLookup().findStatic(type, "defer",
                        MethodType.methodType(boolean.class, ServerLevel.class, BlockPos.class, BlockState.class));
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                radaraddon$skipTrackBudget = true;
                System.err.println("[RadarAddon] Rail scheduling unavailable: " + unavailable);
                return;
            }
        }
        if ((boolean) radaraddon$admitTrack.invokeExact(level,pos,state)) ci.cancel();
    }

    @Inject(method = {"m_213897_", "tick"}, at = @At("RETURN"), require = 0, remap = false)
    private void radaraddon$afterTrackTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci)
            throws Throwable {
        if (radaraddon$admitTrack != null) radaraddon$trackCompleted.invokeExact(level);
    }
}
