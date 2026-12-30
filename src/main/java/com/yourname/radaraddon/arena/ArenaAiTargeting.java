package com.yourname.radaraddon.arena;

import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.FilmMode;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * 仅对战期间生效的索敌。敌舰列表以 {@link ArenaRoom} 席位为准，不用「全图非AI船」。
 */
public final class ArenaAiTargeting {

    private ArenaAiTargeting() {}

    public static boolean shouldOverride(long shooterShipId) {
        return shouldOverride(shooterShipId, null);
    }

    public static boolean shouldOverride(long shooterShipId, Object serverShip) {
        if (!ArenaTeamRegistry.isActive()) return false;
        ArenaSide side = ArenaTeamRegistry.resolveShipSide(shooterShipId, serverShip);
        return side == ArenaSide.BLUE || side == ArenaSide.RED;
    }

    public static ArenaSide enemySide(ArenaSide side) {
        if (side == ArenaSide.BLUE) return ArenaSide.RED;
        if (side == ArenaSide.RED) return ArenaSide.BLUE;
        return ArenaSide.NONE;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List collectEnemyPlayers(ServerLevel level, long shooterShipId, Vec3 from, double range) {
        return collectEnemyPlayers(level, shooterShipId, null, from, range);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List collectEnemyPlayers(ServerLevel level, long shooterShipId, Object shooterShip,
                                           Vec3 from, double range) {
        List out = new ArrayList();
        if (level == null || !ArenaTeamRegistry.isActive()) return out;
        ArenaSide shooter = ArenaTeamRegistry.resolveShipSide(shooterShipId, shooterShip);
        if (shooter == ArenaSide.NONE) return out;
        double r2 = range * range;
        for (ServerPlayer p : level.players()) {
            if (exempt(level, p)) continue;
            ArenaSide ps = ArenaTeamRegistry.resolvePlayerSide(p.getUUID());
            if (!ArenaTeamRegistry.isEnemy(shooter, ps)) continue;
            if (from != null && from.distanceToSqr(CampaignIntel.playerPos(p)) > r2) continue;
            out.add(p);
        }
        sortPlayersByDistance(out, from);
        return out;
    }

    private static boolean exempt(ServerLevel level, ServerPlayer player) {
        return player instanceof FakePlayer || player.isSpectator() || FilmMode.hidden(player)
                || player.isCreative() && !CampaignIntel.engageCreative(level);
    }

    /**
     * 敌舰：只收对面席位的 shipEntityId，避免原版「所有非AI船」把友军投影船算进去。
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List collectEnemyShips(ServerLevel level, long shooterShipId, Vec3 from, double range) {
        return collectEnemyShips(level, shooterShipId, null, from, range);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List collectEnemyShips(ServerLevel level, long shooterShipId, Object shooterShip,
                                         Vec3 from, double range) {
        List out = new ArrayList();
        if (level == null || !ArenaTeamRegistry.isActive()) return out;
        ArenaSide shooter = ArenaTeamRegistry.resolveShipSide(shooterShipId, shooterShip);
        if (shooter == ArenaSide.NONE) return out;
        ArenaSide enemy = enemySide(shooter);
        double r2 = range * range;

        try {
            for (ArenaParticipant p : ArenaRoom.get().fighters(enemy)) {
                if (p.dead || p.shipEntityId <= 0) continue;
                if (p.shipEntityId == shooterShipId) continue;
                ServerPlayer owner = p.isDevBot ? null : level.getServer().getPlayerList().getPlayer(p.playerId);
                if (owner != null && exempt(level, owner)) continue;
                Object ship = VS2ReflectionHelper.getShipById(level, p.shipEntityId);
                if (ship == null) continue;
                Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
                if (from != null && pos != null && from.distanceToSqr(pos) > r2) continue;
                out.add(ship);
            }
        } catch (Throwable ignored) {}

        sortShipsByDistance(out, from);
        return out;
    }

    @SuppressWarnings("rawtypes")
    public static Object nearestEnemyShip(ServerLevel level, long shooterShipId, Vec3 from) {
        return nearestEnemyShip(level, shooterShipId, null, from);
    }

    @SuppressWarnings("rawtypes")
    public static Object nearestEnemyShip(ServerLevel level, long shooterShipId, Object shooterShip, Vec3 from) {
        List ships = collectEnemyShips(level, shooterShipId, shooterShip, from, acquireRange());
        return ships.isEmpty() ? null : ships.get(0);
    }

    @SuppressWarnings("rawtypes")
    public static ServerPlayer nearestEnemyPlayer(ServerLevel level, long shooterShipId, Vec3 from) {
        return nearestEnemyPlayer(level, shooterShipId, null, from);
    }

    @SuppressWarnings("rawtypes")
    public static ServerPlayer nearestEnemyPlayer(ServerLevel level, long shooterShipId, Object shooterShip, Vec3 from) {
        List players = collectEnemyPlayers(level, shooterShipId, shooterShip, from, acquireRange());
        return players.isEmpty() ? null : (ServerPlayer) players.get(0);
    }

    public static double acquireRange() {
        return ArenaConfig.AI_ACQUIRE_RANGE;
    }

    public static ServerLevel levelOf(Object be) {
        if (be == null) return null;
        try {
            Object lvl = be.getClass().getMethod("getLevel").invoke(be);
            if (lvl instanceof ServerLevel sl) return sl;
        } catch (Throwable ignored) {}
        try {
            Object lvl = be.getClass().getMethod("level").invoke(be);
            if (lvl instanceof ServerLevel sl) return sl;
        } catch (Throwable ignored) {}
        return null;
    }

    public static Vec3 shipWorldPos(ServerLevel level, long shipId) {
        if (level == null || shipId <= 0) return null;
        Object ship = VS2ReflectionHelper.getShipById(level, shipId);
        return VS2ReflectionHelper.getShipPos(ship);
    }

    public static Vec3 shipWorldPos(Object ship) {
        return VS2ReflectionHelper.getShipPos(ship);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void sortShipsByDistance(List ships, Vec3 from) {
        if (from == null || ships == null || ships.size() < 2) return;
        ships.sort((a, b) -> {
            Vec3 pa = VS2ReflectionHelper.getShipPos(a);
            Vec3 pb = VS2ReflectionHelper.getShipPos(b);
            double da = pa == null ? Double.MAX_VALUE : from.distanceToSqr(pa);
            double db = pb == null ? Double.MAX_VALUE : from.distanceToSqr(pb);
            return Double.compare(da, db);
        });
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void sortPlayersByDistance(List players, Vec3 from) {
        if (from == null || players == null || players.size() < 2) return;
        players.sort((a, b) -> {
            ServerPlayer pa = (ServerPlayer) a;
            ServerPlayer pb = (ServerPlayer) b;
            return Double.compare(from.distanceToSqr(CampaignIntel.playerPos(pa)), from.distanceToSqr(CampaignIntel.playerPos(pb)));
        });
    }
}
