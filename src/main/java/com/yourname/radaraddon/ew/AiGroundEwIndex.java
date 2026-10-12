package com.yourname.radaraddon.ew;

import com.yourname.radaraddon.block.entity.AiGroundEwBlockEntity;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AI 地面干扰：玩家锁 AI 船时对玩家雷达致盲 20s，随后站冷却 300s。
 */
public final class AiGroundEwIndex {
    public static final int JAM_TICKS = 400;
    public static final int COOL_TICKS = 6000;

    private static final Map<ResourceKey<Level>, Map<Long, AiGroundEwSpot>> BY_DIM = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> JAM_SHIP_UNTIL = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, Long> JAM_PLAYER_UNTIL = new ConcurrentHashMap<>();

    private AiGroundEwIndex() {}

    public static void upsert(ServerLevel sl, BlockPos pos, Vec3 world, long shipId) {
        if (sl == null || pos == null || world == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        Map<Long, AiGroundEwSpot> map = BY_DIM.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>());
        map.put(pos.asLong(), new AiGroundEwSpot(pos, world, shipId));
    }

    public static void remove(ServerLevel sl, BlockPos pos) {
        if (sl == null || pos == null) return;
        Map<Long, AiGroundEwSpot> map = BY_DIM.get(sl.dimension());
        if (map != null) map.remove(pos.asLong());
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim != null) BY_DIM.remove(dim);
    }

    public static boolean isJammed(ServerLevel sl, long victimShipId, Vec3 radarWorld) {
        if (sl == null) return false;
        long now = sl.getGameTime();
        prune(now);
        if (victimShipId != 0L) {
            Long until = JAM_SHIP_UNTIL.get(victimShipId);
            if (until != null && until > now) return true;
        }
        if (radarWorld == null) return false;
        for (Map.Entry<UUID, Long> e : JAM_PLAYER_UNTIL.entrySet()) {
            if (e.getValue() == null || e.getValue() <= now) continue;
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(e.getKey());
            if (p == null || p instanceof FakePlayer) continue;
            if (p.distanceToSqr(radarWorld.x, radarWorld.y, radarWorld.z) <= 48.0 * 48.0) return true;
        }
        return false;
    }

    /**
     * @return true 若此次锁定应被拒绝（正在干扰或刚触发干扰）
     */
    public static boolean tryJamLock(ServerLevel sl, long victimShipId, long targetShipId, @javax.annotation.Nullable Player actor) {
        if (sl == null || targetShipId == 0L) return false;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
        if (victimShipId != 0L && victimShipId == targetShipId) return false;
        if (victimShipId != 0L && AiCombatMass.isTaovAi(victimShipId)) return false;
        boolean aiShip = AiCombatMass.isTaovAi(targetShipId);
        Vec3 radarHint = actor != null ? actor.position() : null;
        boolean already = isJammed(sl, victimShipId, radarHint);
        if (already) {
            return true;
        }
        if (!aiShip) return false;
        Map<Long, AiGroundEwSpot> map = BY_DIM.get(sl.dimension());
        if (map == null || map.isEmpty()) {
            return false;
        }
        for (AiGroundEwSpot spot : map.values()) {
            if (spot == null || spot.shipId != targetShipId) continue;
            BlockEntity be = ExistingBlockEntities.get(sl, spot.pos);
            if (!(be instanceof AiGroundEwBlockEntity ew)) continue;
            if (ew.triggerJam(sl, victimShipId, actor)) return true;
        }
        return false;
    }

    public static void markJam(ServerLevel sl, long victimShipId, @javax.annotation.Nullable Player actor, int ticks) {
        if (sl == null || ticks <= 0) return;
        long until = sl.getGameTime() + ticks;
        if (victimShipId != 0L) JAM_SHIP_UNTIL.put(victimShipId, until);
        if (actor != null && !(actor instanceof FakePlayer)) {
            JAM_PLAYER_UNTIL.put(actor.getUUID(), until);
        }
        if (victimShipId != 0L) {
            for (ServerPlayer p : sl.players()) {
                if (p instanceof FakePlayer) continue;
                Object ship = VS2ReflectionHelper.getShipManagingPos(sl, p.blockPosition());
                long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
                if (id == victimShipId) JAM_PLAYER_UNTIL.put(p.getUUID(), until);
            }
        }
    }

    private static void prune(long now) {
        if (JAM_SHIP_UNTIL.size() > 256) {
            JAM_SHIP_UNTIL.entrySet().removeIf(e -> e.getValue() == null || e.getValue() <= now);
        }
        if (JAM_PLAYER_UNTIL.size() > 256) {
            JAM_PLAYER_UNTIL.entrySet().removeIf(e -> e.getValue() == null || e.getValue() <= now);
        }
    }
}
