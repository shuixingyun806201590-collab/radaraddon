package com.yourname.radaraddon.network;

import com.yourname.radaraddon.DesignatorSurface;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 手动装定 XZ。{@code heightOffset} = 相对表层的高度（默认 0 = 表层，与 RTS F 锁定一致）。
 */
public class DesignatorManualTargetPacket {
    public final BlockPos pos;
    public final double targetX;
    public final double targetZ;
    /** 相对地形/海面表层的高度，不是相对指示器方块。 */
    public final double heightOffset;

    public DesignatorManualTargetPacket(BlockPos pos, double targetX, double targetZ, double heightOffset) {
        this.pos = pos;
        this.targetX = targetX;
        this.targetZ = targetZ;
        this.heightOffset = heightOffset;
    }

    public static void encode(DesignatorManualTargetPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeDouble(pkt.targetX);
        buf.writeDouble(pkt.targetZ);
        buf.writeDouble(pkt.heightOffset);
    }

    public static DesignatorManualTargetPacket decode(FriendlyByteBuf buf) {
        return new DesignatorManualTargetPacket(buf.readBlockPos(), buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(DesignatorManualTargetPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            if (!NetworkGuards.isFiniteVec(pkt.targetX, 0, pkt.targetZ)
                    || !NetworkGuards.isFinite(pkt.heightOffset)
                    || Math.abs(pkt.heightOffset) > 4096) {
                return;
            }
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof CoordinateDesignatorBlockEntity designator) {
                ServerLevel sl = (ServerLevel) level;
                Vec3 designatorWorldPos = VsShipCache.getRadarWorldPos(sl, pkt.pos);
                double surface = DesignatorSurface.surfaceY(sl, pkt.targetX, pkt.targetZ);
                double y = surface + pkt.heightOffset;
                Vec3 target = new Vec3(pkt.targetX, y, pkt.targetZ);
                // BE 仍存相对指示器的偏移，供 GUI「高 ±m」显示
                double relativeToDesignator = y - designatorWorldPos.y;
                designator.setManualTarget(target, relativeToDesignator);
                sender.sendSystemMessage(Component.literal(
                        "§a垂发目标指示器：已设定手动坐标 X=" +
                                String.format("%.0f", target.x) + " Y=" +
                                String.format("%.0f", target.y) + " Z=" +
                                String.format("%.0f", target.z) +
                                "（表层" + (pkt.heightOffset == 0 ? "" : String.format("%+.0f", pkt.heightOffset)) + "）"
                ));
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
