package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.PeriscopeBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：同步桅杆高度 + 镜头相对 FACING 的偏移。
 * <p>
 * 操作者可改 mast+look；附近玩家在无人占用时可只改 look（墙屏拖动）。
 */
public class PeriscopeMastPacket {

    private final BlockPos pos;
    private final float mastHeight;
    private final float lensYaw;
    private final float lensPitch;

    public PeriscopeMastPacket(BlockPos pos, float mastHeight) {
        this(pos, mastHeight, Float.NaN, Float.NaN);
    }

    public PeriscopeMastPacket(BlockPos pos, float mastHeight, float lensYaw) {
        this(pos, mastHeight, lensYaw, Float.NaN);
    }

    public PeriscopeMastPacket(BlockPos pos, float mastHeight, float lensYaw, float lensPitch) {
        this.pos = pos;
        this.mastHeight = mastHeight;
        this.lensYaw = lensYaw;
        this.lensPitch = lensPitch;
    }

    public static void encode(PeriscopeMastPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeFloat(pkt.mastHeight);
        buf.writeFloat(pkt.lensYaw);
        buf.writeFloat(pkt.lensPitch);
    }

    public static PeriscopeMastPacket decode(FriendlyByteBuf buf) {
        return new PeriscopeMastPacket(
                buf.readBlockPos(), buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(PeriscopeMastPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer player = c.getSender();
            if (player == null || player.level() == null) return;
            BlockEntity be = player.level().getBlockEntity(pkt.pos);
            if (!(be instanceof PeriscopeBlockEntity peri)) return;

            boolean isOp = peri.getUser() != null && peri.getUser().equals(player.getUUID());
            boolean free = peri.getUser() == null;
            if (!isOp && !free) return;

            Vec3 center = Vec3.atCenterOf(pkt.pos);
            if (player.distanceToSqr(center) > 20.0 * 20.0) return;

            if (isOp) {
                peri.setMastHeight(pkt.mastHeight);
            }
            if (!Float.isNaN(pkt.lensYaw) && !Float.isNaN(pkt.lensPitch)) {
                peri.setLensLook(pkt.lensYaw, pkt.lensPitch);
            } else if (!Float.isNaN(pkt.lensYaw)) {
                peri.setLensYaw(pkt.lensYaw);
            } else if (!Float.isNaN(pkt.lensPitch)) {
                peri.setLensPitch(pkt.lensPitch);
            }
        });
        c.setPacketHandled(true);
    }
}
