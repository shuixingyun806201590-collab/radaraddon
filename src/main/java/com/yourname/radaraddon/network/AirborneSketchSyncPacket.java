package com.yourname.radaraddon.network;

import com.yourname.radaraddon.airborne.AirborneSketchBoard;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 同船机组 GPS 图示意笔迹。 */
public class AirborneSketchSyncPacket {
    public final BlockPos fcrPos;
    public final List<AirborneSketchBoard.Mark> marks;

    public AirborneSketchSyncPacket(BlockPos fcrPos, List<AirborneSketchBoard.Mark> marks) {
        this.fcrPos = fcrPos;
        this.marks = marks != null ? marks : List.of();
    }

    public static AirborneSketchSyncPacket from(BlockPos fcrPos, AirborneSketchBoard board) {
        return new AirborneSketchSyncPacket(fcrPos, new ArrayList<>(board.marks()));
    }

    public static void encode(AirborneSketchSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.fcrPos);
        int n = Math.min(AirborneSketchBoard.MAX, p.marks.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) p.marks.get(i).write(buf);
    }

    public static AirborneSketchSyncPacket decode(FriendlyByteBuf buf) {
        return new AirborneSketchSyncPacket(buf.readBlockPos(), AirborneSketchBoard.readList(buf));
    }

    public static void handle(AirborneSketchSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("airborneSketchSync", AirborneSketchSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
