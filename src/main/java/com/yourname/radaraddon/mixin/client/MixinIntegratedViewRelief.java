package com.yourname.radaraddon.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.perf.IntegratedViewRelief;
import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(IntegratedServer.class)
public abstract class MixinIntegratedViewRelief {
    @Unique private IntegratedViewRelief radaraddon$view;
    @Unique private int radaraddon$lastLimit;

    // In Forge 47.2 the first Math.max clamps render distance. The second
    // clamps simulation distance and must never be altered. Leave the original
    // comparison, PlayerList updates, client notification and Options intact.
    @ModifyExpressionValue(method = {"tickServer(Ljava/util/function/BooleanSupplier;)V",
            "m_5705_(Ljava/util/function/BooleanSupplier;)V"}, remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I", ordinal = 0, remap = false))
    private int radaraddon$relieveView(int requested) {
        IntegratedServer server = (IntegratedServer) (Object) this;
        if (radaraddon$view == null) radaraddon$view = new IntegratedViewRelief();
        var options = Minecraft.getInstance().options;
        if (requested != Math.max(2, options.renderDistance().get())) return requested;
        var players = server.getPlayerList();
        int sim = Math.max(players.getSimulationDistance(), options.simulationDistance().get());
        boolean local = !server.isPublished() && players.getPlayerCount() == 1;
        Runtime vm = Runtime.getRuntime();
        long max = vm.maxMemory(), used = vm.totalMemory() - vm.freeMemory();
        int effective = radaraddon$view.step(requested, sim, local, System.nanoTime(), used, max,
                DhGroundMemoryGuard.emergency());
        int limit = effective < requested ? effective : 0;
        if (radaraddon$lastLimit != limit) {
            radaraddon$lastLimit = limit;
            RadarAddonMod.LOGGER.info("[ViewRelief] requested={} effective={} simulation={} heapMiB={}/{}",
                    requested, effective, sim, used >> 20, max >> 20);
        }
        return effective;
    }
}
