package com.yourname.radaraddon.rounds;

import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class RoundNetwork {
    public static final String VERSION="1";
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon","round_visual"),()->VERSION,VERSION::equals,VERSION::equals);
    private static boolean registered;
    private RoundNetwork() {}
    public static void register() {
        if (registered) return;
        CHANNEL.registerMessage(0,RoundBatch.class,RoundBatch::encode,RoundBatch::decode,
                RoundNetwork::receive,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        registered=true;
    }
    static void send(ServerPlayer player,RoundBatch batch) {
        CHANNEL.send(PacketDistributor.PLAYER.with(()->player),batch);
    }
    private static void receive(RoundBatch batch,Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context=ctx.get();
        var connection=context.getNetworkManager();
        context.enqueueWork(()->com.yourname.radaraddon.client.perf.RoundDisplay.receive(connection,batch));
        context.setPacketHandled(true);
    }
}
