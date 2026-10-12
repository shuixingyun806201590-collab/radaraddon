package com.yourname.radaraddon;

import com.yourname.radaraddon.client.AgentDebugLog;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import com.yourname.radaraddon.network.MissileChaseStatePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 导弹跟飞 / MITL：临时区块票（可过期、可卸票）。
 * <ul>
 *   <li>不用 /forceload，避免永久占块（VS2.3 类问题）</li>
 *   <li>TicketType 短超时；心跳/服务端 tick 续命；停跟飞立即 removeRegionTicket</li>
 *   <li>按弹药实体坐标挂票，不限玩家 512 视距</li>
 * </ul>
 */
public final class MissileChaseChunkSupport {

    /** ~2s 无续票则引擎自动丢弃；我们仍主动 remove 避免堆积 */
    private static final TicketType<ChunkPos> TICKET = TicketType.create(
            "radaraddon_mchase",
            Comparator.comparingLong(ChunkPos::toLong),
            40
    );
    /** 半径 4 → 9×9；巡航弹高速跨块时 5×5 会把实体卸掉 */
    private static final int RADIUS = 4;
    /** 实体暂时找不到（区块未到）时先续票，不立刻 dead */
    private static final int ENTITY_GRACE_TICKS = 200;
    /** 客户端超过该 tick 无心跳 → 卸票（防掉线残留） */
    private static final int STALE_TICKS = 160;
    /** 跟飞最大水平距离（防滥用） */
    private static final double MAX_RANGE = 8192.0;

    private static final class Session {
        int entityId;
        ChunkPos ticketPos;
        long lastClientPulse;
        long lastStateSend;
        int missTicks;
        boolean hasPose;
        double lastX, lastY, lastZ;
        float lastYaw, lastPitch;
        boolean hasAim;
        double aimDx, aimDy, aimDz;

        Session(int entityId, long now, double x, double y, double z) {
            this.entityId = entityId;
            this.lastClientPulse = now;
            this.lastStateSend = 0L;
            this.lastX = x;
            this.lastY = y;
            this.lastZ = z;
        }
    }

    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    private MissileChaseChunkSupport() {}

    public static void start(ServerLevel level, ServerPlayer player, int entityId) {
        start(level, player, entityId, player.getX(), player.getY(), player.getZ());
    }

    public static void start(ServerLevel level, ServerPlayer player, int entityId,
                             double x, double y, double z) {
        if (level == null || player == null) return;
        long now = level.getGameTime();
        Session prev = SESSIONS.put(player.getUUID(), new Session(entityId, now, x, y, z));
        if (prev != null && prev.ticketPos != null) {
            dropChaseTicket(level, prev.ticketPos);
        }
        player.getPersistentData().putBoolean("missile_chase_cam", true);
        player.getPersistentData().putInt("missile_chase_eid", entityId);
        tickOne(level, player, SESSIONS.get(player.getUUID()), true);
    }

    /** 客户端心跳：只刷新存活计时；真正挂票在 tick。eid<0 仍续命。 */
    public static void clientPulse(ServerLevel level, ServerPlayer player, int entityId) {
        clientPulse(level, player, entityId,
                player != null ? player.getX() : 0,
                player != null ? player.getY() : 0,
                player != null ? player.getZ() : 0);
    }

    public static void clientPulse(ServerLevel level, ServerPlayer player, int entityId,
                                   double x, double y, double z) {
        if (level == null || player == null) return;
        Session s = SESSIONS.get(player.getUUID());
        if (s == null) {
            if (entityId < 0) return;
            start(level, player, entityId, x, y, z);
            return;
        }
        if (entityId >= 0) s.entityId = entityId;
        s.lastClientPulse = level.getGameTime();
        player.getPersistentData().putBoolean("missile_chase_cam", true);
    }

    public static void setSessionAim(java.util.UUID playerId, double dx, double dy, double dz) {
        if (playerId == null) return;
        Session s = SESSIONS.get(playerId);
        if (s == null) return;
        s.hasAim = true;
        s.aimDx = dx;
        s.aimDy = dy;
        s.aimDz = dz;
    }

    /** 近防/爆炸等真实销毁：立刻死链，不当成丢块宽限。 */
    public static void notifyDestroyed(ServerLevel level, int entityId) {
        if (level == null || entityId < 0 || SESSIONS.isEmpty()) return;
        for (var it = SESSIONS.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            Session s = en.getValue();
            if (s.entityId != entityId) continue;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(en.getKey());
            // #region agent log
            AgentDebugLog.emit("M2", "MissileChaseChunkSupport.notifyDestroyed", "kill",
                    "{\"eid\":" + entityId + "}", true);
            // #endregion
            if (player != null) {
                RadarAddonNetwork.sendToClient(player, MissileChaseStatePacket.dead());
                player.getPersistentData().putBoolean("missile_chase_cam", false);
                player.getPersistentData().remove("missile_chase_eid");
            }
            if (s.ticketPos != null) {
                dropChaseTicket(level, s.ticketPos);
            }
            it.remove();
        }
    }

    public static boolean isChasingEntity(int entityId) {
        if (entityId < 0 || SESSIONS.isEmpty()) return false;
        for (Session s : SESSIONS.values()) {
            if (s.entityId == entityId) return true;
        }
        return false;
    }

    public static void release(ServerLevel level, UUID playerId) {
        if (playerId == null) return;
        Session s = SESSIONS.remove(playerId);
        if (level != null && s != null && s.ticketPos != null) {
                dropChaseTicket(level, s.ticketPos);
        }
        if (level != null) {
            ServerPlayer sp = level.getServer().getPlayerList().getPlayer(playerId);
            if (sp != null) {
                sp.getPersistentData().putBoolean("missile_chase_cam", false);
                sp.getPersistentData().remove("missile_chase_eid");
            }
        }
    }

    public static void releaseAllIn(ServerLevel level) {
        if (level == null) return;
        for (var it = SESSIONS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Session s = e.getValue();
            if (s.ticketPos != null) {
                dropChaseTicket(level, s.ticketPos);
            }
            it.remove();
        }
    }

    public static void tickLevel(ServerLevel level) {
        if (level == null || SESSIONS.isEmpty()) return;
        long now = level.getGameTime();
        Iterator<Map.Entry<UUID, Session>> it = SESSIONS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Session> en = it.next();
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(en.getKey());
            if (player == null || player.level() != level) {
                if (en.getValue().ticketPos != null) {
                    dropChaseTicket(level, en.getValue().ticketPos);
                }
                it.remove();
                continue;
            }
            Session s = en.getValue();
            if (now - s.lastClientPulse > STALE_TICKS) {
                // #region agent log
                AgentDebugLog.emit("M2", "MissileChaseChunkSupport.tickLevel", "stale",
                        "{\"eid\":" + s.entityId + ",\"gap\":" + (now - s.lastClientPulse) + "}", true);
                // #endregion
                if (s.ticketPos != null) {
                    dropChaseTicket(level, s.ticketPos);
                }
                player.getPersistentData().putBoolean("missile_chase_cam", false);
                player.getPersistentData().remove("missile_chase_eid");
                RadarAddonNetwork.sendToClient(player, MissileChaseStatePacket.dead());
                it.remove();
                continue;
            }
            tickOne(level, player, s, false);
        }
    }

    private static void tickOne(ServerLevel level, ServerPlayer player, Session s, boolean forceState) {
        if (s == null) return;
        Entity e = level.getEntity(s.entityId);
        boolean live = e != null && e.isAlive() && !e.isRemoved();
        if (!live) {
            s.missTicks++;
            // #region agent log
            AgentDebugLog.emit("M2", "MissileChaseChunkSupport.tickOne", "miss",
                    "{\"eid\":" + s.entityId + ",\"miss\":" + s.missTicks
                            + ",\"hasPose\":" + s.hasPose
                            + ",\"grace\":" + ENTITY_GRACE_TICKS + "}",
                    s.missTicks <= 3 || (s.missTicks % 20) == 0);
            // #endregion
            // 票把块拉热之后实体仍可能还没进表（C2ME/跨块）。真销毁走 notifyDestroyed。
            if (s.missTicks >= ENTITY_GRACE_TICKS) {
                // #region agent log
                AgentDebugLog.emit("M2", "MissileChaseChunkSupport.tickOne", "dead",
                        "{\"eid\":" + s.entityId + ",\"miss\":" + s.missTicks + "}", true);
                // #endregion
                RadarAddonNetwork.sendToClient(player, MissileChaseStatePacket.dead());
                if (s.ticketPos != null) {
                    dropChaseTicket(level, s.ticketPos);
                    s.ticketPos = null;
                }
                SESSIONS.remove(player.getUUID());
                player.getPersistentData().putBoolean("missile_chase_cam", false);
                player.getPersistentData().remove("missile_chase_eid");
                return;
            }
            holdTicket(level, s, s.lastX, s.lastY, s.lastZ);
            long nowMiss = level.getGameTime();
            if (s.hasPose && (forceState || nowMiss - s.lastStateSend >= 2)) {
                s.lastStateSend = nowMiss;
                RadarAddonNetwork.sendToClient(player, MissileChaseStatePacket.alive(
                        s.entityId, s.lastX, s.lastY, s.lastZ, s.lastYaw, s.lastPitch));
            }
            return;
        }

        s.missTicks = 0;
        if (s.hasAim) {
            LaserSpotGuidance.setManualAim(e, s.aimDx, s.aimDy, s.aimDz);
        }
        double dx = e.getX() - player.getX();
        double dz = e.getZ() - player.getZ();
        if (dx * dx + dz * dz > MAX_RANGE * MAX_RANGE) {
            RadarAddonNetwork.sendToClient(player, MissileChaseStatePacket.dead());
            release(level, player.getUUID());
            return;
        }

        holdTicket(level, s, e.getX(), e.getY(), e.getZ());
        WeaponFlightChunkSupport.pulse(level, e);

        long now = level.getGameTime();
        Vec3 vel = e.getDeltaMovement();
        Vec3 dir = vel.lengthSqr() > 1.0e-6 ? vel.normalize() : e.getLookAngle();
        if (dir.lengthSqr() < 1.0e-6) dir = new Vec3(0, 0, 1);
        float yaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
        float pitch = (float) (Mth.atan2(-dir.y, Math.sqrt(dir.x * dir.x + dir.z * dir.z)) * (180.0 / Math.PI));
        s.hasPose = true;
        s.lastX = e.getX();
        s.lastY = e.getY() + e.getBbHeight() * 0.45;
        s.lastZ = e.getZ();
        s.lastYaw = yaw;
        s.lastPitch = pitch;
        if (forceState || now - s.lastStateSend >= 2) {
            s.lastStateSend = now;
            RadarAddonNetwork.sendToClient(player, MissileChaseStatePacket.alive(
                    e.getId(), s.lastX, s.lastY, s.lastZ, yaw, pitch));
        }
    }

    private static void holdTicket(ServerLevel level, Session s, double x, double y, double z) {
        Vec3 world = VS2ReflectionHelper.worldPosForFlightTicket(level, x, y, z);
        if (world == null) return;
        if (Math.abs(world.x) > 8.0e6 || Math.abs(world.z) > 8.0e6) return;
        x = world.x;
        z = world.z;
        int cx = Mth.floor(x) >> 4;
        int cz = Mth.floor(z) >> 4;
        if (VS2ReflectionHelper.chunkRegionTouchesShipyard(level, cx, cz, RADIUS)) return;
        ChunkPos center = new ChunkPos(cx, cz);
        var src = level.getChunkSource();
        if (s.ticketPos != null && (s.ticketPos.x != center.x || s.ticketPos.z != center.z)) {
            dropChaseTicket(level, s.ticketPos);
        }
        src.addRegionTicket(TICKET, center, RADIUS, center, true);
        s.ticketPos = center;
    }

    private static void dropChaseTicket(ServerLevel level, ChunkPos pos) {
        if (level == null || pos == null) return;
        if (VS2ReflectionHelper.chunkRegionTouchesShipyard(level, pos.x, pos.z, RADIUS)) return;
        level.getChunkSource().removeRegionTicket(TICKET, pos, RADIUS, pos, true);
    }
}
