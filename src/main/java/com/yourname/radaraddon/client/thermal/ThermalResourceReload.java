package com.yourname.radaraddon.client.thermal;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class ThermalResourceReload {
    private ThermalResourceReload(){}
    @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event){
        event.registerReloadListener((ResourceManagerReloadListener)resources->RenderSystem.recordRenderCall(
                com.yourname.radaraddon.client.LaserPodFlirEffects::resetChainFailure));
    }
}
