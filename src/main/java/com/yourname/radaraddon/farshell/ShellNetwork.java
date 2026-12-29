package com.yourname.radaraddon.farshell;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class ShellNetwork {
    private static final String VERSION="3";
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
        new ResourceLocation("radaraddon","far_shell"),()->VERSION,VERSION::equals,VERSION::equals);
    private ShellNetwork(){}
    @SubscribeEvent public static void setup(FMLCommonSetupEvent event){
        CHANNEL.registerMessage(0,ShellPacket.class,ShellPacket::encode,ShellPacket::decode,(packet,supplier)->{
            var ctx=supplier.get();
            ctx.enqueueWork(()->com.yourname.radaraddon.farshell.client.ShellClient.accept(packet));
            ctx.setPacketHandled(true);
        },java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1,GroundImage.class,GroundImage::encode,GroundImage::decode,(packet,supplier)->{
            var ctx=supplier.get();
            ctx.enqueueWork(()->com.yourname.radaraddon.farshell.client.ShellClient.ground(packet));
            ctx.setPacketHandled(true);
        },java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        ShellServer.init();
    }
    static void send(ServerPlayer player,GroundImage packet){
        CHANNEL.send(PacketDistributor.PLAYER.with(()->player),packet);
    }
    static void send(ServerPlayer player,ShellPacket packet){
        CHANNEL.send(PacketDistributor.PLAYER.with(()->player),packet);
    }
}
