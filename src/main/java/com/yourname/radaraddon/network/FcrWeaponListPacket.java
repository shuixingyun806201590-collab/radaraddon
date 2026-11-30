package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 服务端 → 客户端：火控同船武器清单 */
public class FcrWeaponListPacket {
    public final BlockPos fcrPos;
    public final List<FcrWeaponListEntry> entries;

    public FcrWeaponListPacket(BlockPos fcrPos, List<FcrWeaponListEntry> entries) {
        this.fcrPos = fcrPos;
        this.entries = entries != null ? entries : List.of();
    }

    public static void encode(FcrWeaponListPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.fcrPos);
        buf.writeVarInt(p.entries.size());
        for (FcrWeaponListEntry e : p.entries) {
            buf.writeBlockPos(e.rackPos());
            buf.writeUtf(e.label(), 64);
            buf.writeBoolean(e.loaded());
            buf.writeByte(e.kind());
            buf.writeByte(e.armingPct());
            buf.writeByte(e.readyCount());
            buf.writeByte(e.tubeMax());
            buf.writeByte(e.fuelPct());
            buf.writeByte(e.fuelTgt());
            buf.writeUtf(e.call() == null ? "" : e.call(), com.yourname.radaraddon.aam.AamRackSettings.CALL_MAX);
            FleetCellWire.write(buf, e.cells());
            buf.writeByte(e.rail());
        }
    }

    public static FcrWeaponListPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int n = buf.readVarInt();
        List<FcrWeaponListEntry> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new FcrWeaponListEntry(buf.readBlockPos(), buf.readUtf(64), buf.readBoolean(), buf.readByte(),
                    buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(),
                    buf.readUtf(com.yourname.radaraddon.aam.AamRackSettings.CALL_MAX), FleetCellWire.read(buf), buf.readUnsignedByte()));
        }
        return new FcrWeaponListPacket(pos, list);
    }

    public static void handle(FcrWeaponListPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("fcrWeaponList", FcrWeaponListPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
