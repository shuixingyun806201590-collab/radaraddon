package com.yourname.radaraddon.campaign;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
public final class CampaignNetwork {
    private static final String VERSION="31"; // 31: Rear Daily layout, illustration, station weather and limb losses. 30: BIONIC roster, uniforms and siege pairing. // 29: fallout discs and gray zones. 28: dispatcher requests and issue snapshots. 27: field operations, smoke commands and throwable animations. // 26: airport missions and city alerts. 25: joint city defence. 24: airborne corps on the operation map. 23: synced uniform and infantry flash item. // 22: industrial parks. // 21: private mineral survey overlay.  // 20: prone collision and eye height on both sides. // 19: infantry grenade entity and appended soldier animation/inventory data. // 18: mechanized roster and display item. // 17: consistent town corps on the operation board and server. // 16: distinct motorized role on soldier data byte. // 15: execute shared city plan. // 14: strategic board requests and snapshots. // 13: convoy markers and appended TRUCK kind; 11: snapshot "siege" (PL-016 S3 town sieges); 7: snapshot "sites" (strongholds) and DEPOT nodes; 8: kill notice (message 2); 9: wave-defence sites (CampaignSiegeView); 10: 14 slot types, inbound specials 100+, the nuke mission "nk" (CZ-1)
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon","campaign"),()->VERSION,VERSION::equals,VERSION::equals);
    private CampaignNetwork(){}
    public static void init(){CHANNEL.registerMessage(0,CampaignSnapshotPacket.class,CampaignSnapshotPacket::encode,CampaignSnapshotPacket::decode,CampaignSnapshotPacket::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1,CampaignThreatPacket.class,CampaignThreatPacket::encode,CampaignThreatPacket::decode,CampaignThreatPacket::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2,CampaignKillPacket.class,CampaignKillPacket::encode,CampaignKillPacket::decode,CampaignKillPacket::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3,OperationRequest.class,OperationRequest::encode,OperationRequest::decode,OperationRequest::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(4,OperationSnapshot.class,OperationSnapshot::encode,OperationSnapshot::decode,OperationSnapshot::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(5,FieldDispatchRequest.class,FieldDispatchRequest::encode,FieldDispatchRequest::decode,FieldDispatchRequest::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(6,FieldDispatchSnapshot.class,FieldDispatchSnapshot::encode,FieldDispatchSnapshot::decode,FieldDispatchSnapshot::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(7,NukeFalloutPacket.class,NukeFalloutPacket::encode,NukeFalloutPacket::decode,NukeFalloutPacket::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void fallout(ServerPlayer p,NukeFalloutPacket packet){CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);}
    public static void dispatch(FieldDispatchRequest request){CHANNEL.sendToServer(request);}
    static void dispatch(ServerPlayer p,FieldDispatchSnapshot packet){CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);}
    public static void operations(OperationRequest q){CHANNEL.sendToServer(q);}
    public static void operations(ServerPlayer p,OperationSnapshot packet){CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);}
    public static void send(ServerPlayer p,CampaignSnapshotPacket packet){CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);}
    public static void sendThreats(ServerPlayer p,CampaignThreatPacket packet){CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);}
    public static void sendKill(ServerPlayer p,CampaignKillPacket packet){CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);}
}

