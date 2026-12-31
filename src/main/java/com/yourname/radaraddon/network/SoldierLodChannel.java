package com.yourname.radaraddon.network;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class SoldierLodChannel {
    private static final String VERSION="3";
    private SoldierLodChannel(){}
    private static boolean accepts(String version){
        return VERSION.equals(version) || NetworkRegistry.ABSENT.equals(version) || NetworkRegistry.ACCEPTVANILLA.equals(version);
    }
    public static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
        new ResourceLocation("radaraddon","soldier_lod"),()->VERSION,SoldierLodChannel::accepts,SoldierLodChannel::accepts);
    @SubscribeEvent public static void setup(FMLCommonSetupEvent event){
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,SoldierSnapshot.class,SoldierSnapshot::encode,SoldierSnapshot::decode,(p,c)->{
                var ctx=c.get();
                ctx.enqueueWork(()->SafeClientDispatch.run("com.yourname.radaraddon.dhground.client.SoldierProxyRenderer",
                        "receive",SoldierSnapshot.class,p));
                ctx.setPacketHandled(true);
            },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }
}
