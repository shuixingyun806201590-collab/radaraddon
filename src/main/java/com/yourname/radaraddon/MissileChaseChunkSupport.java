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
import java.util.Set;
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

    private static final Map<UUID, MissileChaseSession> SESSIONS = new ConcurrentHashMap<>();

    private static final Map<ServerLevel, Set<ChunkPos>> PENDING_DROPS =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private MissileChaseChunkSupport() {}

    /** Authoritative input ownership; a leftover player NBT flag is not a live chase session. */
    public static boolean isChasingPlayer(ServerPlayer player) {
        if(player==null || !player.isAlive() || player.isSpectator()
            || !com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(player.serverLevel()))return false;
        var s=SESSIONS.get(player.getUUID());long now=player.serverLevel().getGameTime();
        return s!=null && s.level==player.serverLevel() && now>=s.lastClientPulse && now-s.lastClientPulse<=STALE_TICKS;
    }

    public static void start(ServerLevel level, ServerPlayer player, int entityId) {
        if (player == null) return;
        start(level, player, entityId, player.getX(), player.getY(), player.getZ());
    }

    public static void start(ServerLevel level, ServerPlayer player, int entityId,
                             double x, double y, double z) {
        if (!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level) || player == null || player.serverLevel()!=level || !player.isAlive() || player.isSpectator()) return;
        long now = level.getGameTime();
        MissileChaseSession prev = SESSIONS.put(player.getUUID(), new MissileChaseSession(level, entityId, now, x, y, z));
        if (prev != null && prev.ticketPos != null) {
            dropChaseTicket(prev.level, prev.ticketPos);
        }
        player.getPersistentData().putBoolean("missile_chase_cam", true);
        player.getPersistentData().putInt("missile_chase_eid", entityId);
        tickOne(level, player, SESSIONS.get(player.getUUID()), true);
    }

    /** Crew observation binds the original UUID, including virtual representations, without steering rights. */
    public static boolean startExact(ServerLevel level,ServerPlayer player,Entity entity,long ship,UUID generation,long request) {
        if(player==null || player.serverLevel()!=level || entity==null || entity.level()!=level || !entity.isAlive() || entity.isRemoved()
            || !com.yourname.radaraddon.crew.CrewFlightAccess.valid(player,ship,generation)
            || !com.yourname.radaraddon.crew.CrewFlightOrigins.belongs(level,entity,ship)
            || !com.yourname.radaraddon.munitions.ChaseableMunitions.isChaseable(entity))return false;
        Vec3 at=com.yourname.radaraddon.flight.MunitionKinematics.worldPos(entity);
        if(at==null||!Double.isFinite(at.lengthSqr()))return false;
        var next=new MissileChaseSession(level,entity.getId(),level.getGameTime(),at.x,at.y,at.z);
        next.exactId=entity.getUUID();next.crewShip=ship;next.originGeneration=generation;next.flightRequest=request;
        var previous=SESSIONS.put(player.getUUID(),next);
        if(previous!=null&&previous.ticketPos!=null)dropChaseTicket(previous.level,previous.ticketPos);
        player.getPersistentData().putBoolean("missile_chase_cam",true);
        player.getPersistentData().putInt("missile_chase_eid",entity.getId());tickOne(level,player,next,true);
        return SESSIONS.get(player.getUUID())==next;
    }
    public static UUID exactTarget(ServerPlayer player,long ship) {
        var s=player==null?null:SESSIONS.get(player.getUUID());
        return s!=null&&s.level==player.serverLevel()&&s.crewShip==ship?s.exactId:null;
    }
    /** An uncorrelated legacy start/pulse cannot replace a vehicle entry with a different entity ID. */
    public static boolean exactPulse(ServerPlayer player,int entityId) {
        var s=SESSIONS.get(player.getUUID());if(s==null||s.exactId==null)return false;
        if(s.level!=player.serverLevel()||!com.yourname.radaraddon.crew.CrewFlightAccess.valid(player,s.crewShip,s.originGeneration)) {
            sendState(player,s,MissileChaseStatePacket.dead());release(s.level,player.getUUID());return true;
        }
        if(entityId==s.entityId || entityId<0)s.lastClientPulse=s.level.getGameTime();
        return true;
    }
    public static void crewPulse(ServerPlayer player,long ship,long request,UUID id,boolean stop) {
        var s=SESSIONS.get(player.getUUID());
        if(s==null||s.exactId==null||s.crewShip!=ship||s.flightRequest!=request)return;
        if(stop){release(s.level,player.getUUID());return;}
        if(!s.exactId.equals(id))return;
        if(s.level!=player.serverLevel()||!com.yourname.radaraddon.crew.CrewFlightAccess.valid(player,ship,s.originGeneration)) {
            sendState(player,s,MissileChaseStatePacket.dead());release(s.level,player.getUUID());return;
        }
        s.lastClientPulse=s.level.getGameTime();
    }
    private static void sendState(ServerPlayer player,MissileChaseSession s,MissileChaseStatePacket pose) {
        if(s.exactId==null)RadarAddonNetwork.sendToClient(player,pose);
        else com.yourname.radaraddon.crew.CrewNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(()->player),
            new com.yourname.radaraddon.crew.CrewFlightPosePacket(s.crewShip,s.flightRequest,s.exactId,pose));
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
        if (!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level) || player == null || player.serverLevel()!=level || !player.isAlive() || player.isSpectator()) return;
        MissileChaseSession s = SESSIONS.get(player.getUUID());
        if (s == null || s.level != level) {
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
        MissileChaseSession s = SESSIONS.get(playerId);
        if (s == null || s.exactId!=null) return;
        s.hasAim = true;
        s.aimDx = dx;
        s.aimDy = dy;
        s.aimDz = dz;
    }

    /** 近防/爆炸等真实销毁：立刻死链，不当成丢块宽限。 */
    public static void notifyDestroyed(ServerLevel level, int entityId) {
        notifyDestroyed(level, entityId, false);
    }

    static void notifyDestroyed(ServerLevel level, int entityId, boolean deferTicket) {
        if (level == null || entityId < 0 || SESSIONS.isEmpty()) return;
        for (var it = SESSIONS.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            MissileChaseSession s = en.getValue();
            if (s.level != level || s.entityId != entityId) continue;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(en.getKey());
            if (player != null) {
                sendState(player,s,MissileChaseStatePacket.dead());
                player.getPersistentData().putBoolean("missile_chase_cam", false);
                player.getPersistentData().remove("missile_chase_eid");
            }
            if (s.ticketPos != null) {
                if (deferTicket) PENDING_DROPS.computeIfAbsent(level, k -> ConcurrentHashMap.newKeySet()).add(s.ticketPos);
                else dropChaseTicket(level, s.ticketPos);
            }
            it.remove();
        }
    }

    public static boolean isChasingEntity(int entityId) {
        if (entityId < 0 || SESSIONS.isEmpty()) return false;
        for (MissileChaseSession s : SESSIONS.values()) {
            if (s.entityId == entityId) return true;
        }
        return false;
    }

    public static void release(ServerLevel level, UUID playerId) {
        if (playerId == null) return;
        MissileChaseSession s = SESSIONS.remove(playerId);
        if (s != null && s.ticketPos != null) {
                dropChaseTicket(s.level, s.ticketPos);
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
        flushDrops(level);
        for (var it = SESSIONS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            MissileChaseSession s = e.getValue();
            if (s.level != level) continue;
            if (s.ticketPos != null) {
                dropChaseTicket(level, s.ticketPos);
            }
            var player=level.getServer().getPlayerList().getPlayer(e.getKey());
            if(player!=null) {
                player.getPersistentData().putBoolean("missile_chase_cam",false);
                player.getPersistentData().remove("missile_chase_eid");
                sendState(player,s,MissileChaseStatePacket.dead());
            }
            it.remove();
        }
    }

    private static void flushDrops(ServerLevel level) {
        var pending = PENDING_DROPS.remove(level);
        if (pending == null) return;
        // Tickets at the same position share a key. Another viewer may have reclaimed it.
        for (var session : SESSIONS.values()) {
            if (session.level == level && session.ticketPos != null) pending.remove(session.ticketPos);
        }
        for (var pos : pending) dropChaseTicket(level, pos);
    }

    public static void tickLevel(ServerLevel level) {
        if (!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level)) return;
        flushDrops(level);
        if (SESSIONS.isEmpty()) return;
        long now = level.getGameTime();
        Iterator<Map.Entry<UUID, MissileChaseSession>> it = SESSIONS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, MissileChaseSession> en = it.next();
            if (en.getValue().level != level) continue;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(en.getKey());
            if (player == null || player.level() != level || !player.isAlive() || player.isSpectator()) {
                if (en.getValue().ticketPos != null) {
                    dropChaseTicket(level, en.getValue().ticketPos);
                }
                if(player!=null) {
                    player.getPersistentData().putBoolean("missile_chase_cam",false);
                    player.getPersistentData().remove("missile_chase_eid");
                    sendState(player,en.getValue(),MissileChaseStatePacket.dead());
                }
                it.remove();
                continue;
            }
            MissileChaseSession s = en.getValue();
            if (now < s.lastClientPulse || now - s.lastClientPulse > STALE_TICKS) {
                if (s.ticketPos != null) {
                    dropChaseTicket(level, s.ticketPos);
                }
                player.getPersistentData().putBoolean("missile_chase_cam", false);
                player.getPersistentData().remove("missile_chase_eid");
                sendState(player,s,MissileChaseStatePacket.dead());
                it.remove();
                continue;
            }
            tickOne(level, player, s, false);
        }
    }

    private static void tickOne(ServerLevel level, ServerPlayer player, MissileChaseSession s, boolean forceState) {
        if (s == null) return;
        if(s.exactId!=null&&!com.yourname.radaraddon.crew.CrewFlightAccess.valid(player,s.crewShip,s.originGeneration)) {
            sendState(player,s,MissileChaseStatePacket.dead());release(level,player.getUUID());return;
        }
        Entity e = s.exactId==null?level.getEntity(s.entityId):ActiveMissileIndex.resolve(level,s.exactId);
        if(s.exactId!=null && e!=null && !com.yourname.radaraddon.crew.CrewFlightOrigins.belongs(level,e,s.crewShip)) {
            sendState(player,s,MissileChaseStatePacket.dead());release(level,player.getUUID());return;
        }
        boolean live = e != null && e.isAlive() && !e.isRemoved();
        if (!live) {
            s.missTicks++;
            // 票把块拉热之后实体仍可能还没进表（C2ME/跨块）。真销毁走 notifyDestroyed。
            if (s.missTicks >= ENTITY_GRACE_TICKS) {
                sendState(player,s,MissileChaseStatePacket.dead());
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
                sendState(player,s,MissileChaseStatePacket.alive(
                        s.entityId, s.lastX, s.lastY, s.lastZ, s.lastYaw, s.lastPitch));
            }
            return;
        }

        s.missTicks = 0;
        if(s.exactId!=null){s.entityId=e.getId();player.getPersistentData().putInt("missile_chase_eid",s.entityId);}
        if (s.hasAim && s.exactId==null) {
            LaserSpotGuidance.setManualAim(e, s.aimDx, s.aimDy, s.aimDz);
        }
        Vec3 position=s.exactId==null?e.position():com.yourname.radaraddon.flight.MunitionKinematics.worldPos(e);
        Vec3 viewer=s.exactId==null?player.position():com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(player);
        if(position==null||viewer==null||!Double.isFinite(position.lengthSqr())||!Double.isFinite(viewer.lengthSqr())){sendState(player,s,MissileChaseStatePacket.dead());release(level,player.getUUID());return;}
        double dx = position.x - viewer.x;
        double dz = position.z - viewer.z;
        if (dx * dx + dz * dz > MAX_RANGE * MAX_RANGE) {
            sendState(player,s,MissileChaseStatePacket.dead());
            release(level, player.getUUID());
            return;
        }

        holdTicket(level, s, position.x, position.y, position.z);
        WeaponFlightChunkSupport.pulse(level, e);

        long now = level.getGameTime();
        Vec3 vel = s.exactId==null?e.getDeltaMovement():com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(e);
        Vec3 dir = vel.lengthSqr() > 1.0e-6 ? vel.normalize() : e.getLookAngle();
        if (dir.lengthSqr() < 1.0e-6) dir = new Vec3(0, 0, 1);
        float yaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
        float pitch = (float) (Mth.atan2(-dir.y, Math.sqrt(dir.x * dir.x + dir.z * dir.z)) * (180.0 / Math.PI));
        s.hasPose = true;
        s.lastX = position.x;
        s.lastY = position.y + e.getBbHeight() * 0.45;
        s.lastZ = position.z;
        s.lastYaw = yaw;
        s.lastPitch = pitch;
        if (forceState || now - s.lastStateSend >= 2) {
            s.lastStateSend = now;
            sendState(player,s,MissileChaseStatePacket.alive(
                    e.getId(), s.lastX, s.lastY, s.lastZ, yaw, pitch));
        }
    }

    private static void holdTicket(ServerLevel level, MissileChaseSession s, double x, double y, double z) {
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
