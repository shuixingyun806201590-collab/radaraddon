package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 服务端 → 客户端：挂架槽位列表 */
public class LaserPodRackSyncPacket {
    public final BlockPos pos;
    public final int selected;
    public final List<LaserPodRackEntry> slots;

    public LaserPodRackSyncPacket(BlockPos pos, int selected, List<LaserPodRackEntry> slots) {
        this.pos = pos;
        this.selected = selected;
        this.slots = slots;
    }

    public static void encode(LaserPodRackSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.selected);
        buf.writeVarInt(p.slots.size());
        for (LaserPodRackEntry e : p.slots) {
            buf.writeBlockPos(e.rackPos());
            buf.writeBoolean(e.loaded());
            buf.writeVarInt(e.count());
            buf.writeByte(e.kind());
        }
    }

    public static LaserPodRackSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int selected = buf.readVarInt();
        int n = buf.readVarInt();
        List<LaserPodRackEntry> slots = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            slots.add(new LaserPodRackEntry(buf.readBlockPos(), buf.readBoolean(), buf.readVarInt(), buf.readByte()));
        }
        return new LaserPodRackSyncPacket(pos, selected, slots);
    }

    public static void handle(LaserPodRackSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("laserPodRackSync", LaserPodRackSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
