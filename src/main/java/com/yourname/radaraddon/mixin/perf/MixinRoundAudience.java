package com.yourname.radaraddon.mixin.perf;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Retain ChunkMap's audience (including CBC tracking effects). Precede RPL's HEAD sync. */
@Mixin(value = ServerEntity.class, priority = 1800)
public abstract class MixinRoundAudience {
    @Unique private static MethodHandle radar$roundFactory;
    @Unique private static boolean radar$noRoundStream;
    @Unique private BiConsumer<ServerPlayer, Boolean> radar$round;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void radar$bindRound(ServerLevel level, Entity entity, int interval, boolean delta,
                                  Consumer<Packet<?>> broadcast, CallbackInfo ci) {
        if (radar$noRoundStream || !entity.getClass().getName().startsWith(
                "rbasamoyai.createbigcannons.munitions.autocannon.")) return;
        try {
            if (radar$roundFactory == null) {
                Object mod = ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
                Class<?> type = Class.forName("com.yourname.radaraddon.rounds.RoundStream", true, mod.getClass().getClassLoader());
                radar$roundFactory = MethodHandles.publicLookup().findStatic(type, "bind",
                        MethodType.methodType(BiConsumer.class, ServerLevel.class, Entity.class));
            }
            radar$round = (BiConsumer<ServerPlayer, Boolean>) radar$roundFactory.invokeExact(level, entity);
        } catch (Throwable ex) {
            if (ex instanceof VirtualMachineError err) throw err;
            if (ex instanceof ThreadDeath death) throw death;
            radar$noRoundStream = true;
            org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[Rounds91] using original CBC tracking", ex);
        }
    }

    @Inject(method = {"addPairing", "m_8541_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void radar$addRound(ServerPlayer player, CallbackInfo ci) {
        if (radar$round != null) {
            radar$round.accept(player, Boolean.TRUE);
            ci.cancel();
        }
    }

    @Inject(method = {"removePairing", "m_8534_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void radar$removeRound(ServerPlayer player, CallbackInfo ci) {
        if (radar$round != null) {
            radar$round.accept(player, Boolean.FALSE);
            ci.cancel();
        }
    }

    @Inject(method = {"sendChanges", "m_8533_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void radar$batchRound(CallbackInfo ci) {
        if (radar$round != null) ci.cancel();
    }
}
