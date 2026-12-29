package com.yourname.radaraddon.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 战术电台自己的通道（PL-014 R2 / D5）。增量态势图不再挤 {@code radaraddon:main}（主通道 251 包，不再追加）。
 * 旧的全量同步与操作包仍在主通道，字段与编号不变。
 */
public final class RadioNetChannel {

    /**
     * 26: keep the client survey quote and server debit on the same eightfold tariff.
     * 25: optional OP_SUPPORT_STRIKE loadout filter, unchanged packet layout.
     * 24: priced survey requests and batched RegionSnapshot terrain with continuous progress.
     * 23: owner-only support counts and active artillery quote (IDs 4 and 5).
     * 22: support vehicle repair request, service and front formation reports.
     * 16: friendly squad profiles, three shared moods and movement status.
     * 15: quick moves, navigation polylines and individual buildings.
     * 14: radio squad layout, route edits, roster changes and path probes.
     * 13: scoped RTS routes, transport orders and actual stop markers.
     * 12: CH-53 orders specify landing sites. Only infantry take seats.
     * 11: CH-53 summon is a pickup with optional squad keys and an onward destination.
     * 7: bounded multi-group map commands and friendly unit positions.
     * 6: regional orders and private status snapshots.
     * 5: op 6 airdrop (mission = paratroopers 1..12, x/y/z = the drop point). Layout otherwise unchanged.
     * 4: op 4 (support strike) reads mission as the attack-from clock hour 1..12, 0 = any (RW-3 map clock dial); layout unchanged.
     * 3: RadioNetOpPacket gains x/y/z and ops 3-5 (PL-014 R6: summon / call / dismiss the friendly support aircraft).
     * 2: RadioNetOpPacket (C2S, D7: call with chosen marks / addressee marks done / caller cancels).
     * 1: RadioNetDeltaPacket (S2C, per-net incremental marks/stations for subscribed players).
     */
    private static final String PROTOCOL = "26";
    public static String protocol() { return PROTOCOL; }
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "radionet"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals);
    private static int id = 0;
    private static boolean ready;

    private RadioNetChannel() {}

    public static void register() {
        if (ready) return;
        ready = true;
        CHANNEL.registerMessage(id++, RadioNetDeltaPacket.class,
                RadioNetDeltaPacket::encode, RadioNetDeltaPacket::decode, RadioNetDeltaPacket::handle);
        CHANNEL.registerMessage(id++, RadioNetOpPacket.class,
                RadioNetOpPacket::encode, RadioNetOpPacket::decode, RadioNetOpPacket::handle);
        CHANNEL.registerMessage(id++, RegionRequest.class, RegionRequest::encode, RegionRequest::decode,
                RegionRequest::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, RegionSnapshot.class, RegionSnapshot::encode, RegionSnapshot::decode,
                RegionSnapshot::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, RadioStockRequest.class, RadioStockRequest::encode, RadioStockRequest::decode,
                RadioStockRequest::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, RadioStockSnapshot.class, RadioStockSnapshot::encode, RadioStockSnapshot::decode,
                RadioStockSnapshot::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
    }

    /** 客户端发服务端。 */
    public static void sendToServer(Object packet) {
        if (packet != null) CHANNEL.sendToServer(packet);
    }

    public static void sendTo(ServerPlayer player, Object packet) {
        if (player == null || packet == null) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
