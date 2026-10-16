package com.yourname.radaraddon.network;

import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S：弹头 MITL 鼠标改舵。clear=true 清除手动瞄准（退出追弹）。
 */
public class MissileManualSteerPacket {
    public final int entityId;
    public final double dx, dy, dz;
    public final boolean clear;

    public MissileManualSteerPacket(int entityId, double dx, double dy, double dz, boolean clear) {
        this.entityId = entityId;
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.clear = clear;
    }

    public static MissileManualSteerPacket aim(int entityId, double dx, double dy, double dz) {
        return new MissileManualSteerPacket(entityId, dx, dy, dz, false);
    }

    public static MissileManualSteerPacket clear(int entityId) {
        return new MissileManualSteerPacket(entityId, 0, 0, 0, true);
    }

    public static void encode(MissileManualSteerPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.entityId);
        buf.writeBoolean(p.clear);
        if (!p.clear) {
            buf.writeDouble(p.dx);
            buf.writeDouble(p.dy);
            buf.writeDouble(p.dz);
        }
    }

    public static MissileManualSteerPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        boolean clear = buf.readBoolean();
        if (clear) return clear(id);
        return aim(id, buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(MissileManualSteerPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            if (!pkt.clear) {
                if (!Double.isFinite(pkt.dx) || !Double.isFinite(pkt.dy) || !Double.isFinite(pkt.dz)) return;
                // 改舵只对自己当前跟飞会话的那枚弹生效
                if (!player.getPersistentData().getBoolean("missile_chase_cam")
                        || !player.getPersistentData().contains("missile_chase_eid")
                        || player.getPersistentData().getInt("missile_chase_eid") != pkt.entityId) {
                    return;
                }
            }
            Entity e = sl.getEntity(pkt.entityId);
            if (e == null || !e.isAlive()) {
                if (!pkt.clear) {
                    MissileChaseChunkSupport.setSessionAim(player.getUUID(), pkt.dx, pkt.dy, pkt.dz);
                }
                return;
            }

            if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(e)) return; // UUID/session EO channel owns new visual weapons.
            double dx = e.getX() - player.getX();
            double dy = e.getY() - player.getY();
            double dz = e.getZ() - player.getZ();
            if (dx * dx + dy * dy + dz * dz > 8192.0 * 8192.0) return;

            if (!isSteerable(e)) return;

            if (pkt.clear) {
                LaserSpotGuidance.clearManualAim(e);
                return;
            }
            LaserSpotGuidance.setManualAim(e, pkt.dx, pkt.dy, pkt.dz);
            MissileChaseChunkSupport.setSessionAim(player.getUUID(), pkt.dx, pkt.dy, pkt.dz);
        });
        ctx.get().setPacketHandled(true);
    }

    private static boolean isSteerable(Entity e) {
        if (e.getPersistentData().getBoolean(LaserSpotGuidance.NBT_FROM_POD)) return true;
        String n = e.getClass().getSimpleName().toLowerCase();
        return n.contains("missile") || n.contains("jdam") || n.contains("bomb")
                || n.contains("tanshe") || n.contains("rocket") || n.contains("cruise")
                || n.contains("agm") || n.contains("arm") || n.contains("penetrat")
                || n.contains("antitank");
    }
}
