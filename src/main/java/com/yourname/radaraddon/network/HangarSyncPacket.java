package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 机库状态同步包（服务端→客户端）。
 * 不引用客户端 Screen，避免专用服 DistCleaner 踢人。
 */
public class HangarSyncPacket {

    private final BlockPos hangarPos;
    private final boolean spaceValid;
    private final int planeCount;
    private final int fuelCount;
    private final int ammoCount;
    private final boolean readyForLaunch;

    public HangarSyncPacket(BlockPos pos, boolean spaceValid,
                            int planes, int fuel, int ammo, boolean ready) {
        this.hangarPos = pos;
        this.spaceValid = spaceValid;
        this.planeCount = planes;
        this.fuelCount = fuel;
        this.ammoCount = ammo;
        this.readyForLaunch = ready;
    }

    public static void encode(HangarSyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.hangarPos);
        buf.writeBoolean(pkt.spaceValid);
        buf.writeVarInt(pkt.planeCount);
        buf.writeVarInt(pkt.fuelCount);
        buf.writeVarInt(pkt.ammoCount);
        buf.writeBoolean(pkt.readyForLaunch);
    }

    public static HangarSyncPacket decode(FriendlyByteBuf buf) {
        return new HangarSyncPacket(
                buf.readBlockPos(),
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean()
        );
    }

    public static void handle(HangarSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        // 资源/状态已由 HangarMenu ContainerData 热刷；保留包兼容旧服，不碰客户端类
        ctx.get().setPacketHandled(true);
    }
}
