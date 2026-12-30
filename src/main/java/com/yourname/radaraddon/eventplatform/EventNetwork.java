package com.yourname.radaraddon.eventplatform;

import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class EventNetwork {
    private static final String VERSION="1";
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon","event_platform"),()->VERSION,VERSION::equals,VERSION::equals);
    private EventNetwork() {}

    public static void register() {
        CHANNEL.registerMessage(0,EventRequest.class,EventRequest::encode,EventRequest::decode,EventRequest::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1,EventUpdate.class,EventUpdate::encode,EventUpdate::decode,EventUpdate::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void send(String op) { send(op,new CompoundTag()); }
    public static void send(String op,CompoundTag args) { CHANNEL.sendToServer(new EventRequest(op,args)); }

    static void send(ServerPlayer p,String type,CompoundTag data) {
        if (p instanceof FakePlayer || p.connection==null || p.hasDisconnected()) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new EventUpdate(type,data));
    }
}
