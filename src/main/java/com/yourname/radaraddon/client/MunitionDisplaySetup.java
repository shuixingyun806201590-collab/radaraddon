package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munition.runtime.net.MunitionClientBridge;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MunitionDisplaySetup {
    private MunitionDisplaySetup() {}
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MunitionClientBridge.install(MunitionDisplay::accept,
                MunitionDisplay::tracked, MunitionDisplay::apply));
        event.enqueueWork(() -> MunitionClientBridge.installBackface(com.yourname.radaraddon.client.fx.BackfaceFx::accept));
        event.enqueueWork(() -> MunitionClientBridge.installTrail(MissileFarTrail::accept));
    }
}
