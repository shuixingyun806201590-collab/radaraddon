package com.yourname.radaraddon.campaign;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
public final class CampaignNetwork {
    private static final String VERSION="7"; // 7: snapshot "sites" (strongholds) and DEPOT nodes
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon","campaign"),()->VERSION,VERSION::equals,VERSION::equals);
    private CampaignNetwork(){}
    public static void init(){CHANNEL.registerMessage(0,CampaignSnapshotPacket.class,CampaignSnapshotPacket::encode,CampaignSnapshotPacket::decode,CampaignSnapshotPacket::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1,CampaignThreatPacket.class,CampaignThreatPacket::encode,CampaignThreatPacket::decode,CampaignThreatPacket::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));}
    public static void send(ServerPlayer p,CampaignSnapshotPacket packet){CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);}
    public static void sendThreats(ServerPlayer p,CampaignThreatPacket packet){CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);}
}
