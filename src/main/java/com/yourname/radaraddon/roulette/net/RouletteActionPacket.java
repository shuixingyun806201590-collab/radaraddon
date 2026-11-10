package com.yourname.radaraddon.roulette.net;

import com.yourname.radaraddon.roulette.RouletteOp;
import com.yourname.radaraddon.roulette.RouletteOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：轮盘操作（op 序号、参数、呼叫电台坐标）。 */
public final class RouletteActionPacket {
    public final RouletteOp op;
    public final int arg;
    public final BlockPos hall;

    public RouletteActionPacket(RouletteOp op, int arg, BlockPos hall) {
        this.op = op;
        this.arg = arg;
        this.hall = hall == null ? BlockPos.ZERO : hall.immutable();
    }

    public static void encode(RouletteActionPacket p, FriendlyByteBuf b) {
        b.writeEnum(p.op);
        b.writeVarInt(p.arg);
        b.writeBlockPos(p.hall);
    }

    public static RouletteActionPacket decode(FriendlyByteBuf b) {
        return new RouletteActionPacket(b.readEnum(RouletteOp.class), b.readVarInt(), b.readBlockPos());
    }

    public static void handle(RouletteActionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> RouletteOps.handle(ctx.get().getSender(), p.op, p.arg, p.hall));
        ctx.get().setPacketHandled(true);
    }
}
