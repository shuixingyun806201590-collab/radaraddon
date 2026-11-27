package com.yourname.radaraddon.client;
import com.yourname.radaraddon.munition.runtime.net.MunitionClientBridge;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class MunitionEventClientSetup {
    @SubscribeEvent public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(()->MunitionClientBridge.installEvent(MunitionEventFx::accept));
    }
}
