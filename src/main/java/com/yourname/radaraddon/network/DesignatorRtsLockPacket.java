package com.yourname.radaraddon.network;

import com.yourname.radaraddon.DesignatorSurface;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 坐标指示器 RTS 头瞄锁定（F）：船只优先，否则准星下方表层坐标。
 */
public class DesignatorRtsLockPacket {

    public final BlockPos designatorPos;
    public final double eyeX, eyeY, eyeZ;
    public final double lookX, lookY, lookZ;

    public DesignatorRtsLockPacket(BlockPos designatorPos, Vec3 eye, Vec3 look) {
        this.designatorPos = designatorPos;
        this.eyeX = eye.x;
        this.eyeY = eye.y;
        this.eyeZ = eye.z;
        this.lookX = look.x;
        this.lookY = look.y;
        this.lookZ = look.z;
    }

    public static void encode(DesignatorRtsLockPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.designatorPos);
        buf.writeDouble(pkt.eyeX); buf.writeDouble(pkt.eyeY); buf.writeDouble(pkt.eyeZ);
        buf.writeDouble(pkt.lookX); buf.writeDouble(pkt.lookY); buf.writeDouble(pkt.lookZ);
    }

    public static DesignatorRtsLockPacket decode(FriendlyByteBuf buf) {
        return new DesignatorRtsLockPacket(
                buf.readBlockPos(),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble())
        );
    }

    public static void handle(DesignatorRtsLockPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            var level = player.level();
            if (!(level instanceof ServerLevel sl)) return;
            if (!NetworkGuards.requireNearBlock(player, pkt.designatorPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            if (!NetworkGuards.isFiniteVec(pkt.eyeX, pkt.eyeY, pkt.eyeZ)
                    || !NetworkGuards.isFiniteVec(pkt.lookX, pkt.lookY, pkt.lookZ)) {
                return;
            }

            BlockEntity be = sl.getBlockEntity(pkt.designatorPos);
            if (!(be instanceof CoordinateDesignatorBlockEntity designator)) return;
            if (!designator.isPowered()) return;

            Vec3 eye = new Vec3(pkt.eyeX, pkt.eyeY, pkt.eyeZ);
            Vec3 look = new Vec3(pkt.lookX, pkt.lookY, pkt.lookZ);
            if (look.lengthSqr() < 1.0e-8) return;
            look = look.normalize();

            long bestShip = 0;
            double bestAngle = 5.0;
            Vec3 bestShipPos = null;

            // 全图船扫仅允许 RTS 会话内，避免无会话远程刷 getAllShips
            if (NetworkGuards.inDesignatorRts(player)) {
                for (Object ship : VS2ReflectionHelper.getAllShips(sl)) {
                    Vec3 shipPos = VS2ReflectionHelper.getShipPos(ship);
                    if (shipPos == null) continue;
                    long shipId = VS2ReflectionHelper.getShipId(ship);
                    if (shipId == 0) continue;

                    Vec3 toShip = shipPos.subtract(eye);
                    double dist = toShip.length();
                    if (dist < 3.0 || dist > 2000.0) continue;
                    toShip = toShip.normalize();
                    double dot = look.dot(toShip);
                    dot = Math.max(-1.0, Math.min(1.0, dot));
                    double angle = Math.toDegrees(Math.acos(dot));
                    if (angle < bestAngle) {
                        bestAngle = angle;
                        bestShip = shipId;
                        bestShipPos = shipPos;
                    }
                }
            }

            if (bestShip != 0) {
                designator.designate(bestShip);
                player.sendSystemMessage(Component.literal(
                        "§a垂发目标指示器：头瞄锁定 Ship #" + bestShip +
                        " 距离 " + String.format("%.0f", bestShipPos != null ? bestShipPos.distanceTo(eye) : 0) + "m"
                ));
                return;
            }

            // 俯视准星：沿视线落到表层（与地图/SCOPE 手动装定同一套表层规则）
            Vec3 designatorWorldPos = VsShipCache.getRadarWorldPos(sl, pkt.designatorPos);
            double tx, tz;
            if (Math.abs(look.y) > 0.05) {
                double t = (DesignatorSurface.surfaceY(sl, eye.x, eye.z) - eye.y) / look.y;
                // 俯视时 t>0；若算不出则用镜头正下方
                if (t > 0 && t < 5000) {
                    tx = eye.x + look.x * t;
                    tz = eye.z + look.z * t;
                } else {
                    tx = eye.x;
                    tz = eye.z;
                }
            } else {
                tx = eye.x + look.x * 100.0;
                tz = eye.z + look.z * 100.0;
            }
            double surface = DesignatorSurface.surfaceY(sl, tx, tz);
            Vec3 target = new Vec3(tx, surface, tz);
            double heightOffset = surface - designatorWorldPos.y;
            designator.setManualTarget(target, heightOffset);
            player.sendSystemMessage(Component.literal(
                    "§e垂发目标指示器：头瞄锁定表层 X=" + String.format("%.0f", target.x) +
                    " Y=" + String.format("%.0f", target.y) + " Z=" + String.format("%.0f", target.z)
            ));
        });
        ctx.get().setPacketHandled(true);
    }
}
