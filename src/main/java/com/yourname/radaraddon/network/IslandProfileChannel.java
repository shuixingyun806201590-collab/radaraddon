package com.yourname.radaraddon.network;

import com.yourname.radaraddon.RadarAddonMod;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

/** Diagnostics are optional. Only an admin command can request the server snapshot. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class IslandProfileChannel {
    private IslandProfileChannel() {}
    public static final String VERSION="3";
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
        new ResourceLocation("radaraddon","island_profile"),()->VERSION,IslandProfileChannel::accept,IslandProfileChannel::accept);
    private static boolean accept(String v) {
        return VERSION.equals(v)||NetworkRegistry.ABSENT.equals(v)||NetworkRegistry.ACCEPTVANILLA.equals(v);
    }
    @SubscribeEvent public static void setup(FMLCommonSetupEvent e) {
        e.enqueueWork(()->{ CHANNEL.registerMessage(0,IslandProfilePacket.class,IslandProfilePacket::encode,
                IslandProfilePacket::decode,IslandProfileChannel::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(1,IslandHeatPacket.class,IslandHeatPacket::encode,
                IslandHeatPacket::decode,IslandProfileChannel::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }
    static boolean send(ServerPlayer player,Object packet) {
        if (!CHANNEL.isRemotePresent(player.connection.connection)) return false;
        CHANNEL.send(PacketDistributor.PLAYER.with(()->player),packet);
        return true;
    }
    private static void handle(Object p,Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(()->{
            try {
                String target=p instanceof IslandHeatPacket?"IslandHeatOverlay":"IslandProfileScreen";
                Class.forName("com.yourname.radaraddon.client.screen."+target)
                        .getMethod("accept",p.getClass()).invoke(null,p);
            } catch (ReflectiveOperationException ex) {
                RadarAddonMod.LOGGER.error("Unable to open VS profile",ex);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
