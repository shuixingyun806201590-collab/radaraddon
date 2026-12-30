package com.yourname.radaraddon.network;

import com.yourname.radaraddon.server.ShipLodOccupancyServer;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class VesselChannel {
    public static final String VERSION="2";
    public static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon","vessel_lod"),()->VERSION,VesselChannel::accept,VesselChannel::accept);
    public static boolean connected(ServerPlayer p) {
        if (p==null || p instanceof net.minecraftforge.common.util.FakePlayer || p.connection==null) return false;
        var c=p.connection.connection;
        return c!=null && c.channel()!=null && c.isConnected();
    }
    public static boolean present(net.minecraft.network.Connection connection) {
        return connection.isMemoryConnection() || CHANNEL.isRemotePresent(connection);
    }
    private static boolean accept(String v) {
        return VERSION.equals(v)||NetworkRegistry.ABSENT.equals(v)||NetworkRegistry.ACCEPTVANILLA.equals(v);
    }
    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            var client=Optional.of(NetworkDirection.PLAY_TO_CLIENT);
            CHANNEL.registerMessage(0,VesselSnapshot.class,VesselSnapshot::encode,VesselSnapshot::decode,VesselChannel::handle,client);
            CHANNEL.registerMessage(1,VesselPosePacket.class,VesselPosePacket::encode,VesselPosePacket::decode,VesselChannel::handle,client);
            CHANNEL.registerMessage(3,VesselLease.class,VesselLease::encode,VesselLease::decode,VesselChannel::handle,client);
            CHANNEL.registerMessage(2,VesselSubscription.class,(p,b)->b.writeVarInt(p.radius()),
                    b->new VesselSubscription(b.readVarInt()),VesselChannel::subscribe,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        });
    }
    private static void subscribe(VesselSubscription p,Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player=ctx.get().getSender();
        if(player!=null) ctx.get().enqueueWork(()->ShipLodOccupancyServer.subscribe(player,p.radius()));
        ctx.get().setPacketHandled(true);
    }
    private static void handle(Object p,Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(()->SafeClientDispatch.run("com.yourname.radaraddon.dhground.client.VesselRenderer",
                "receive",p.getClass(),p));
        ctx.get().setPacketHandled(true);
    }
    private VesselChannel() {}
}
