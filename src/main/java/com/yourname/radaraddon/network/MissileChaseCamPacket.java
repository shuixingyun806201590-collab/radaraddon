package com.yourname.radaraddon.network;

import com.yourname.radaraddon.MissileChaseChunkSupport;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S：导弹跟飞会话。
 * START/HEARTBEAT 带 entityId → 服务端按实体挂临时票并回推位姿；STOP 立即卸票。
 * 不用 forceload。
 */
public class MissileChaseCamPacket {

    public static final byte START = 0;
    public static final byte HEARTBEAT = 1;
    public static final byte STOP = 2;

    public final byte mode;
    public final int entityId;
    public final double x, y, z;

    public MissileChaseCamPacket(byte mode, int entityId, double x, double y, double z) {
        this.mode = mode;
        this.entityId = entityId;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static void encode(MissileChaseCamPacket pkt, FriendlyByteBuf buf) {
        buf.writeByte(pkt.mode);
        buf.writeVarInt(pkt.entityId);
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
    }

    public static MissileChaseCamPacket decode(FriendlyByteBuf buf) {
        return new MissileChaseCamPacket(buf.readByte(), buf.readVarInt(),
                buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(MissileChaseCamPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;

            if (pkt.mode == STOP) {
                MissileChaseChunkSupport.release(sl, player.getUUID());
                return;
            }

            if ((pkt.mode==START || pkt.mode==HEARTBEAT) && MissileChaseChunkSupport.exactPulse(player,pkt.entityId))return;

            if (pkt.mode == HEARTBEAT) {
                // 心跳在无会话时会用这组坐标开会话挂票：不可信就改用玩家自身位置
                if (coordsOk(player, pkt.x, pkt.y, pkt.z)) {
                    MissileChaseChunkSupport.clientPulse(sl, player, pkt.entityId, pkt.x, pkt.y, pkt.z);
                } else {
                    MissileChaseChunkSupport.clientPulse(sl, player, pkt.entityId);
                }
                // 与会话内 entityId 保持一致（EoTvSessions 的非光电线控按它校验归属）
                if (pkt.entityId >= 0 && player.getPersistentData().getBoolean("missile_chase_cam")) {
                    player.getPersistentData().putInt("missile_chase_eid", pkt.entityId);
                }
                return;
            }
            if (pkt.mode == START) {
                if (pkt.entityId < 0) return;
                Entity e = sl.getEntity(pkt.entityId);
                if (e != null && e.isAlive()) {
                    // 实体在服务端：必须在跟飞范围内，挂票点用实体真实位置
                    if (!withinRange(player, e.getX(), e.getZ())) {
                        RadarAddonNetwork.sendToClient(player, MissileChaseStatePacket.dead());
                        return;
                    }
                    MissileChaseChunkSupport.start(sl, player, pkt.entityId, e.getX(), e.getY(), e.getZ());
                    return;
                }
                // 实体未加载（远处跨块）：只接受玩家跟飞范围内的有限坐标作首个挂票点
                if (!coordsOk(player, pkt.x, pkt.y, pkt.z)) {
                    RadarAddonNetwork.sendToClient(player, MissileChaseStatePacket.dead());
                    return;
                }
                MissileChaseChunkSupport.start(sl, player, pkt.entityId, pkt.x, pkt.y, pkt.z);
            }
        });
        ctx.get().setPacketHandled(true);
    }

    /** 与 MissileChaseChunkSupport.MAX_RANGE 一致：跟飞实体离玩家的最大水平距离 */
    private static final double MAX_CHASE_RANGE = 8192.0;

    private static boolean coordsOk(ServerPlayer player, double x, double y, double z) {
        return NetworkGuards.isFiniteVec(x, y, z) && withinRange(player, x, z);
    }

    private static boolean withinRange(ServerPlayer player, double x, double z) {
        double dx = x - player.getX();
        double dz = z - player.getZ();
        return dx * dx + dz * dz <= MAX_CHASE_RANGE * MAX_CHASE_RANGE;
    }
}
