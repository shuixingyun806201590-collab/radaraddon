package com.yourname.radaraddon.contraption.weapon;

import com.simibubi.create.content.contraptions.BlockMovementChecks;
import com.yourname.radaraddon.bread.block.BreadHmgContraptionDevice;
import com.yourname.radaraddon.bread.hardkill.BreadApsContraptionDevice;
import com.yourname.radaraddon.rcws.RcwsContraptionDevice;
import com.yourname.radaraddon.linecharge.LineChargeContraptionDevice;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/** Loaded once after block and BE registries exist; ordinary blocks get no new actor. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class WeaponSetup {
    private WeaponSetup() {}
    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        WeaponNetwork.register();
        event.enqueueWork(()->{
            ContraptionWeapons.register(new BreadHmgContraptionDevice());
            ContraptionWeapons.register(new BreadApsContraptionDevice());
            ContraptionWeapons.register(new RcwsContraptionDevice());
            ContraptionWeapons.register(new LineChargeContraptionDevice());
            BlockMovementChecks.registerMovementNecessaryCheck((state,world,pos)->
                ContraptionWeapons.supported(state)?BlockMovementChecks.CheckResult.SUCCESS:BlockMovementChecks.CheckResult.PASS);
        });
    }
}

