package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** HUD 黄框候选表：替换 cues，不碰已锁定的绿框。 */
public class SetHudCuesPacket {
    public final BlockPos pos;
    public final List<Long> ids;

    public SetHudCuesPacket(BlockPos pos, List<Long> ids) {
        this.pos = pos;
        this.ids = ids != null ? ids : List.of();
    }

    public static void encode(SetHudCuesPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        int n = Math.min(3, pkt.ids.size());
        buf.writeByte(n);
        for (int i = 0; i < n; i++) buf.writeLong(pkt.ids.get(i));
    }

    public static SetHudCuesPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int n = buf.readUnsignedByte();
        List<Long> ids = new ArrayList<>(n);
        for (int i = 0; i < n; i++) ids.add(buf.readLong());
        return new SetHudCuesPacket(pos, ids);
    }

    public static void handle(SetHudCuesPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.radarAction(sender, pkt.pos);
            if (!com.yourname.radaraddon.world.ExistingBlockEntities.radarActionNear(sender, pkt.pos, be)) return;
            if (be instanceof AirborneRadarBlockEntity radar && be.getLevel() instanceof ServerLevel sl) {
                radar.setCues(pkt.ids, sl);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
