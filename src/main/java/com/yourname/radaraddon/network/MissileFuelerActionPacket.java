package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.MissileFuelerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * op: 0=单发目标%  1=全部目标%  2=点选（仅客户端高亮，服务端记下）
 */
public class MissileFuelerActionPacket {
    public final BlockPos pos;
    public final int op;
    public final BlockPos cell;
    public final int pct;

    public MissileFuelerActionPacket(BlockPos pos, int op, BlockPos cell, int pct) {
        this.pos = pos;
        this.op = op;
        this.cell = cell != null ? cell : BlockPos.ZERO;
        this.pct = pct;
    }

    public static void encode(MissileFuelerActionPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.op);
        buf.writeBlockPos(p.cell);
        buf.writeVarInt(p.pct);
    }

    public static MissileFuelerActionPacket decode(FriendlyByteBuf buf) {
        return new MissileFuelerActionPacket(buf.readBlockPos(), buf.readVarInt(), buf.readBlockPos(), buf.readVarInt());
    }

    public static void handle(MissileFuelerActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            if (!(player.containerMenu instanceof com.yourname.radaraddon.menu.MissileFuelerMenu menu)
                    || !menu.fuelerPos().equals(pkt.pos)) {
                return;
            }
            if (!menu.stillValid(player)) return;
            BlockEntity be = sl.getBlockEntity(pkt.pos);
            if (!(be instanceof MissileFuelerBlockEntity fueler)) return;
            int pct = Mth.clamp(pkt.pct, 0, 100);
            if (pkt.op == 1) {
                fueler.setAllTargets(pct);
            } else if (pkt.op == 0) {
                fueler.setTarget(pkt.cell, pct);
            }
            fueler.syncTo(player);
        });
        ctx.get().setPacketHandled(true);
    }
}
