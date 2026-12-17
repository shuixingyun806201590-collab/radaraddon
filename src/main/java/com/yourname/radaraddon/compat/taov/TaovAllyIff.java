package com.yourname.radaraddon.compat.taov;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * TAOV 雇佣 AI 友军（指挥电台那套）：本舰已注册团队 + 目标 blackboard.hired/isFriendly
 * 且 team/allies 对得上 → 当作雷达 IFF 友军。反射软耦合，没装 taov_core 则全否。
 */
public final class TaovAllyIff {

    private static final String TAOV_MOD = "taov_core";

    private static boolean resolved;
    private static boolean present;
    private static Method teamStorageGet;
    private static Method teamStorageGetShip;
    private static Method networkGet;
    private static Method attachedData;
    private static Method bbGet;
    private static Field teamIdField;
    private static Field hiredField;
    private static Field isFriendlyField;
    private static Field teamField;
    private static Field alliesField;
    private static Field typeField;
    private static Object aiInfoAddr;

    private static int cacheTick = Integer.MIN_VALUE;
    private static ServerLevel cacheLevel;
    private static final Map<Long, String> REG_TEAM = new HashMap<>();
    private static final Map<Long, Snap> AI = new HashMap<>();

    private TaovAllyIff() {}

    /**
     * 玩家是否本机友军（BVR 不锁不打）。FakePlayer 视为不可打；
     * 队 key 对上黑板/注册 team，或玩家所在 VS 船已是友军，则不当成独立目标。
     */
    public static boolean isFriendlyPlayer(ServerLevel level, long ownShipId, ServerPlayer player) {
        if (player == null || level == null) return true;
        if (FarCoordEntityGuard.isForgeFakePlayer(player)) return true;
        if (!player.isAlive() || player.isSpectator()) return true;
        if (ownShipId == 0L) return false;

        Object pShip = VS2ReflectionHelper.getShipManagingPos(level, player.blockPosition());
        long pSid = pShip == null ? 0L : VS2ReflectionHelper.getShipId(pShip);
        if (pSid != 0L) {
            if (pSid == ownShipId) return true;
            if (IffRegistry.isFriend(level, ownShipId, pSid)) return true;
            if (isSameTeamOrAlly(level, ownShipId, pSid)) return true;
        }

        String pk = TaovFactionBridge.teamKey(player);
        if (pk == null || pk.isEmpty()) return false;
        String own = resolveOwnTeam(level, ownShipId);
        return !own.isEmpty() && own.equals(pk);
    }

    /** 同队、雇佣友军、或对方 allies 含本队 → 近防炮不许打。/radar_ai feud 期间的一对船不算友军（AiFeud，用户 10-25）。 */
    public static boolean isSameTeamOrAlly(ServerLevel level, long ownShipId, long otherShipId) {
        if (!ensure() || level == null || ownShipId == 0L || otherShipId == 0L) {
            return false;
        }
        if (ownShipId == otherShipId) return true;
        if (com.yourname.radaraddon.ai.AiFeud.active(level, ownShipId, otherShipId)) return false;
        if (isAlly(level, ownShipId, otherShipId)) return true;
        String ownTeam = resolveOwnTeam(level, ownShipId);
        if (ownTeam.isEmpty()) return false;
        if (ownTeam.startsWith("campaign_")
                && com.yourname.radaraddon.campaign.CampaignBodies.airAllies(level,ownShipId,otherShipId)) return true;
        String otherReg = registeredTeam(level, otherShipId);
        if (ownTeam.equals(otherReg)) return true;
        Snap other = aiSnap(level, otherShipId);
        if (other != null && other.hasBb) {
            if (ownTeam.equals(other.team)) return true;
            if (containsTeam(other.allies, ownTeam)) return true;
        }
        Snap self = aiSnap(level, ownShipId);
        if (self != null && self.hasBb && other != null && other.hasBb) {
            if (containsTeam(self.allies, other.team)) return true;
        }
        return false;
    }

    /** Hired or player-friendly TAOV AI: a player's own wingmen and escorts (user 10-21: own CIWS shot them). */
    public static boolean isPlayerSideAi(ServerLevel level, long shipId) {
        if (!ensure() || level == null || shipId == 0L) return false;
        begin(level);
        Snap snap = aiSnap(level, shipId);
        return snap != null && snap.hasBb && snap.allyLike;
    }

    public static boolean isAircraft(ServerLevel level, long shipId) {
        if (!ensure() || level == null || shipId == 0L) return false;
        begin(level);
        Snap snap = aiSnap(level, shipId);
        return snap != null && (snap.flightController || snap.hasBb && isAircraftType(snap.type));
    }

    /** Live aircraft controller identity also covers /cai spawns whose blackboard defaults to "ship". */
    public static boolean hasFlightController(ServerLevel level, long shipId) {
        if (!ensure() || level == null || shipId == 0L) return false;
        begin(level);
        return aiSnap(level, shipId).flightController;
    }

    /** BAL-2: TAOV AI blackboard type ("" when the board has none), or null when no AI board was read. */
    public static String aiType(ServerLevel level, long shipId) {
        if (!ensure() || level == null || shipId == 0L) return null;
        begin(level);
        Snap snap = aiSnap(level, shipId);
        return snap != null && snap.hasBb ? (snap.type == null ? "" : snap.type) : null;
    }

    public static boolean isAircraftType(String type) {
        if (type == null || type.isEmpty()) return false;
        String t = type.toLowerCase(java.util.Locale.ROOT);
        // CV-1: TAOV attack / transport helicopters ("...helicopter", HA-1 rseji / ch53) are aircraft too: the CIWS
        // skipped them unless "engage hostile VS" was on, and then hit them with the surface-ship share (0.2 %, not 1.2 %).
        return t.contains("aircraft") || t.contains("plane") || t.contains("seaplane")
                || t.contains("heli") || t.equals("taov_core:bomber");
    }

    private static boolean containsTeam(List<?> list, String team) {
        if (list == null || team == null || team.isEmpty()) return false;
        for (Object a : list) {
            if (team.equals(a)) return true;
        }
        return false;
    }

    public static boolean isAlly(ServerLevel level, long ownShipId, long otherShipId) {
        if (!ensure() || level == null || ownShipId == 0L || otherShipId == 0L || ownShipId == otherShipId) {
            return false;
        }
        begin(level);
        String ownTeam = ownTeam(level, ownShipId);
        if (ownTeam.isEmpty()) return false;
        Snap other = aiSnap(level, otherShipId);
        if (other == null || !other.allyLike) return false;
        if (ownTeam.equals(other.team)) return true;
        if (other.allies != null) {
            for (Object a : other.allies) {
                if (ownTeam.equals(a)) return true;
            }
        }
        return false;
    }

    private static String resolveOwnTeam(ServerLevel level, long shipId) {
        if (!ensure() || level == null || shipId == 0L) return "";
        begin(level);
        String ownTeam = ownTeam(level, shipId);
        if (!ownTeam.isEmpty()) return ownTeam;
        Snap selfBb = aiSnap(level, shipId);
        if (selfBb != null && selfBb.hasBb && selfBb.team != null && !selfBb.team.isEmpty()) {
            return selfBb.team;
        }
        return "";
    }

    private static String ownTeam(ServerLevel level, long shipId) {
        String reg = registeredTeam(level, shipId);
        if (!reg.isEmpty()) return reg;
        Snap self = aiSnap(level, shipId);
        if (self != null && self.allyLike && self.team != null && !self.team.isEmpty()) {
            return self.team;
        }
        return "";
    }

    private static String registeredTeam(ServerLevel level, long shipId) {
        String cached = REG_TEAM.get(shipId);
        if (cached != null) return cached;
        String found = "";
        try {
            for (ServerLevel dest : allLevels(level)) {
                Object storage = teamStorageGet.invoke(null, dest);
                if (storage == null) continue;
                Object data = teamStorageGetShip.invoke(storage, shipId);
                if (data == null) continue;
                Object tid = teamIdField.get(data);
                if (tid instanceof String s && !s.isEmpty()) {
                    found = s;
                    break;
                }
            }
        } catch (Throwable ignored) {
        }
        REG_TEAM.put(shipId, found);
        return found;
    }

    private static Snap aiSnap(ServerLevel level, long shipId) {
        Snap cached = AI.get(shipId);
        if (cached != null) return cached;
        Snap snap = Snap.NONE;
        try {
            Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
            if (ship == null) {
                ship = VS2ReflectionHelper.asLoadedServerShip(VS2ReflectionHelper.getShipById(level, shipId));
            }
            if (ship != null) {
                Object net = networkGet.invoke(null, ship);
                if (net != null) {
                    boolean flight = TaovAirFlightBridge.flightFacing(level, ship) != null;
                    snap = new Snap(false, false, "", Collections.emptyList(), "", flight);
                    Object bb = attachedData.invoke(net);
                    Object info = bbGet.invoke(bb, aiInfoAddr);
                    if (info != null) {
                        boolean hired = hiredField.getBoolean(info);
                        boolean friendly = isFriendlyField.getBoolean(info);
                        Object teamObj = teamField.get(info);
                        String team = teamObj instanceof String s ? s : "";
                        Object alliesObj = alliesField.get(info);
                        List<?> allies = alliesObj instanceof List<?> list ? list : Collections.emptyList();
                        Object typeObj = typeField != null ? typeField.get(info) : null;
                        String type = typeObj instanceof String s ? s : "";
                        snap = new Snap(true, hired || friendly, team, allies, type, flight);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        AI.put(shipId, snap);
        return snap;
    }

    private static void begin(ServerLevel level) {
        MinecraftServer server = level.getServer();
        int tick = server != null ? server.getTickCount() : 0;
        if (cacheLevel != level || cacheTick != tick) {
            cacheLevel = level;
            cacheTick = tick;
            REG_TEAM.clear();
            AI.clear();
        }
    }

    private static Iterable<ServerLevel> allLevels(ServerLevel level) {
        MinecraftServer server = level.getServer();
        if (server != null) return server.getAllLevels();
        return List.of(level);
    }

    private static synchronized boolean ensure() {
        if (resolved) return present;
        resolved = true;
        if (!ModList.get().isLoaded(TAOV_MOD)) {
            present = false;
            return false;
        }
        try {
            Class<?> teamStorage = Class.forName("com.verr1.taov.foundation.data.TaovTeamShipsStorage");
            Class<?> teamData = Class.forName("com.verr1.taov.foundation.data.TaovTeamShipsData");
            Class<?> netClz = Class.forName("com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork");
            Class<?> bbClz = Class.forName("com.verr1.taov.unstable.ai.core.Blackboard");
            Class<?> addrClz = Class.forName("com.verr1.taov.unstable.ai.core.Address");
            Class<?> vehicleBb = Class.forName("com.verr1.taov.foundation.data.battles.AIVehicleBlackboard");
            Class<?> serverShip = Class.forName("org.valkyrienskies.core.api.ships.ServerShip");

            teamStorageGet = teamStorage.getMethod("get", ServerLevel.class);
            teamStorageGetShip = teamStorage.getMethod("get", long.class);
            teamIdField = teamData.getField("teamId");

            networkGet = netClz.getMethod("get", serverShip);
            attachedData = netClz.getMethod("getAttachedData");
            bbGet = bbClz.getMethod("get", addrClz);
            aiInfoAddr = Class.forName("com.verr1.taov.util.TaovAISpawningUtils").getField("AI_INFO").get(null);

            hiredField = vehicleBb.getField("hired");
            isFriendlyField = vehicleBb.getField("isFriendly");
            teamField = vehicleBb.getField("team");
            alliesField = vehicleBb.getField("allies");
            try {
                typeField = vehicleBb.getField("type");
            } catch (Throwable ignored) {
                typeField = null;
            }

            present = true;
        } catch (Throwable t) {
            present = false;
        }
        return present;
    }

    private record Snap(boolean hasBb, boolean allyLike, String team, List<?> allies, String type, boolean flightController) {
        static final Snap NONE = new Snap(false, false, "", Collections.emptyList(), "", false);
    }
}
