package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.tac.GaDriver;
import com.yourname.radaraddon.ai.tac.GaDropOrder;
import com.yourname.radaraddon.ai.tac.GaDropRun;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.compat.taov.TaovPilotOwner;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.para.ParaCarrierEntity;
import com.yourname.radaraddon.para.ParaContent;
import com.yourname.radaraddon.para.ParaRally;
import com.yourname.radaraddon.para.ParaRules;
import com.yourname.radaraddon.para.ParaZone;
import com.yourname.radaraddon.para.ParaZones;
import com.yourname.radaraddon.para.ParatrooperEntity;
import com.yourname.radaraddon.logistics.AirliftStock;
import com.yourname.radaraddon.logistics.FastCd;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PA-4 server glue: order a transport, seat the stick on the same tick, hold, hand the track to
 * {@link GaDriver}, and delete the ship when the run is over. No new save keys. The static tables
 * are cleared when the server stops. A player logging out does not despawn a sortie that has
 * already spawned and does not refund it. Top-level.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AirdropOps {
    private static final Map<Long, AirdropSortie> SORTIES = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> COOLDOWN_UNTIL = new ConcurrentHashMap<>();
    private static final int CAMPAIGN_IFF = 9;
    private static long nextId = 1;
    private static String lastRefusal = "";

    private AirdropOps() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer() == null) return;
        tick(event.getServer());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) logout(sp);
    }

    @SubscribeEvent
    public static void onStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        for (var s : List.copyOf(SORTIES.values())) {
            if (s.load != null) finish(event.getServer(), s, "服务器关闭", s.phase == AirdropSortie.SEAT);
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        SORTIES.clear();
        COOLDOWN_UNTIL.clear();
    }

    /** A radio calls a real squad, or one tank with a dedicated transport. */
    public static String summon(ServerPlayer player, BlockPos radio, Vec3 point, int n) {
        if (player == null) return "§c空投失败";
        if (radio == null || BlockPos.ZERO.equals(radio)) {
            RadioStationSnap near = RadioNetOps.findNear(player);
            radio = near == null ? BlockPos.ZERO : near.pos;
        }
        if (!RadioNetOps.nearRadio(player, radio)) return "§c附近 10 格需要电台或机载火控，或背上背负电台";
        RadioStationSnap self = RadioNetIndex.get(player.serverLevel(), radio);
        if (self == null || self.iff <= 0) return "§c先打开电台/火控设置 IFF";
        if (n == 0) {
            String no = refuse(player, self.iff, point, 0);
            if (no != null) return no;
            String team = TaovFactionBridge.teamKey(player);
            String issue = FriendlyArmor.dropRefusal(player, team);
            if (issue != null) return "§c" + issue;
            ServerLevel l = player.serverLevel();
            if (!l.getWorldBorder().isWithinBounds(BlockPos.containing(point))) return "§c投放点在世界边界外";
            Vec3 dz = new Vec3(point.x, GaDriver.groundAt(l,point.x,point.z), point.z);
            return dispatch(player, self.iff, team, dz, 0, true);
        }
        return summonAs(player, self.iff, point, n, true);
    }

    /** Only the existing permission-2 test command bypasses industrial inventory. */
    public static String summonAs(ServerPlayer player, int iff, Vec3 point, int n, boolean radio) {
        if (n < 1 || n > AirdropCatalog.SEATS) return "§c伞兵人数无效";
        // For radio orders, the roster (not the requested seat count) determines the cap check below.
        String no = refuse(player, iff, point, radio ? 0 : n);
        if (no != null) return no;
        if (!radio && !player.hasPermissions(2)) return "§c需要管理员权限";
        int room = com.yourname.radaraddon.campaign.soldier.FriendGroup.paraRoom(player.getUUID());
        if (room <= 0) return "§c空降增援编制已满";
        return dispatch(player, iff, teamOf(player), point, Math.min(n, room), radio);
    }

    private static String dispatch(ServerPlayer player, int iff, String team, Vec3 point, int count, boolean radio) {
        AirliftStock load = null;
        if (radio) {
            var request = AirliftStock.reserve(player, count == 0);
            if (request.load() == null) return "§c" + request.refusal();
            load = request.load();
        }
        ServerLevel level = player.serverLevel();
        boolean launched = false;
        try {
            if (load != null && count > 0) {
                int members = load.personnel();
                if (members < 1 || members > count || ParaRules.spawnCode(members, alive(player)) != ParaRules.SPAWN_OK)
                    return "§c无法容纳完整步兵班，未消耗库存";
                count = members;
            }
            String err = launch(level, player.getUUID(), player.getGameProfile().getName(), iff, team,
                    point, headingOf(player, point), count, load, -1);
            if (err != null) return "§c运输机起飞失败：" + err;
            launched = true;
            return count == 0 ? "§a已调度 IL-76 与 N90M，开伞时核销载具"
                    : "§a运输机准备起飞，" + count + " 名伞兵，目标 (" + Math.round(point.x) + ", " + Math.round(point.z) + ")";
        } finally {
            if (!launched && load != null) load.finish(false, false, level.getGameTime());
        }
    }

    /** Campaign enemy drop. No payment. The node's team string is the TAOV side; the nameplates are hostile. */
    @Nullable
    public static String launchCampaign(ServerLevel l, int site, String team, Vec3 point, int n) {
        return launchCampaign(l, site, team, point, n, 0);
    }

    /** {@code headingDeg} is degrees, 0 = +Z, from the node toward the stronghold. */
    @Nullable
    public static String launchCampaign(ServerLevel l, int site, String team, Vec3 point, int n, double headingDeg) {
        if (l == null || point == null || !NetworkGuards.isFiniteVec(point)) return "空投点无效";
        int count = Mth.clamp(n, 1, AirdropCatalog.SEATS);
        return launch(l, null, "", CAMPAIGN_IFF, team == null || team.isBlank() ? "campaign" : team, point, headingDeg, count, null, site);
    }

    public static void tick(MinecraftServer server) {
        if (server == null) return;
        for (Iterator<AirdropSortie> it = SORTIES.values().iterator(); it.hasNext(); ) {
            AirdropSortie s = it.next();
            ServerLevel l = server.getLevel(s.dim);
            if (l == null) continue;
            long now = l.getGameTime();
            if (s.phase == AirdropSortie.DONE) {
                it.remove();
                continue;
            }
            Object ship = s.shipId > 0 ? VsPhysics.shipById(l, s.shipId) : null;
            if (ship == null) {
                s.transportLost = true;
                finish(server, s, "运输机损失", s.phase == AirdropSortie.SEAT);
                it.remove();
                continue;
            }
            if (s.phase == AirdropSortie.SEAT) {
                if (s.armor()) {
                    boolean aligned = ArmorFlight.prepare(l,s,ship,now);
                    if (aligned && now-s.startTick >= AirdropCatalog.SEAT_HOLD_TICKS) release(l,s);
                    else if (now-s.startTick > 120) {
                        s.failure = "运输机未能对准航线或飞控未就绪";
                        finish(server,s,s.failure,false);
                        it.remove();
                    }
                    continue;
                }
                hold(l, ship);
                int seated = seated(l, s);
                if (seated >= s.troops.size() && !s.troops.isEmpty()) {
                    if (s.seatedAt < 0) s.seatedAt = now;
                    if (now - s.seatedAt >= AirdropCatalog.SEAT_HOLD_TICKS) release(l, s);
                } else if (now - s.startTick > AirdropCatalog.SEAT_HOLD_TICKS) {
                    finish(server, s, "入座超时", true);
                    it.remove();
                }
                continue;
            }
            GaDropOrder order = GaDriver.dropOf(s.shipId);
            if (s.armor()) {
                if (order == null || order.phase == GaDropRun.GONE || now-s.startTick > 20L*360
                        || !ArmorFlight.track(l,s,order,ship,now)) {
                    if (order == null) s.failure = "飞控已离线";
                    finish(server,s,s.offShipAt < 0 ? s.failure : "运输结束",false);
                    it.remove();
                    continue;
                }
                if (s.offShipAt < 0 && order.phase == GaDropRun.RUN && now % 5 == 0) {
                    ServerPlayer p = server.getPlayerList().getPlayer(s.owner);
                    if (p != null && p.level()==l && FriendlyArmor.drop(p,s.team,s.point,ship,s.headingDeg,s.load,why -> s.failure=why)) {
                        s.offShipAt=now;
                        RadarAddonMod.LOGGER.info("[ArmorDrop] sortie {} released at {}",s.id,VsPhysics.worldPos(ship));
                    }
                }
                order.anyAboard=s.offShipAt<0;
                continue;
            }
            if (now % 20 == 0) {
                boolean aboard = anyAboard(l, s);
                if (order != null) order.anyAboard = aboard;
                if (!aboard && s.offShipAt < 0) s.offShipAt = now;
                RadarAddonMod.LOGGER.info("[PA4] sortie {} phase {} aboard {} seated {}", s.id, order == null ? -1 : order.phase, aboard, seated(l, s));
            }
            if (order != null && order.phase == GaDropRun.GONE) {
                finish(server, s, "离场", false);
                it.remove();
            }
        }
    }

    /** Campaign conversion: the stick is already off the book. Deletes the transport, no refund. */
    public static void close(MinecraftServer server, AirdropSortie s, String why) {
        if (s == null) return;
        finish(server, s, why, false);
        SORTIES.remove(s.id);
    }

    /** Already airborne: keep flying, no refund. */
    public static void logout(ServerPlayer player) {
        if (player == null) return;
        AirdropSortie s = ownedBy(player.getUUID());
        if (s == null) return;
        RadarAddonMod.LOGGER.info("[PA4] {} logged out; sortie {} keeps flying, no refund", s.ownerName, s.id);
    }

    public static Vec3 lookPoint(ServerPlayer player) {
        ServerLevel l = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(AirdropCatalog.MAX_RANGE));
        BlockHitResult hit = l.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player));
        if (hit.getType() != HitResult.Type.MISS) return hit.getLocation();
        return new Vec3(end.x, GaDriver.groundAt(l, end.x, end.z), end.z);
    }

    @Nullable
    private static String launch(ServerLevel l, @Nullable UUID owner, String ownerName, int iff, String team, Vec3 point, double headingDeg, int n, AirliftStock load, int site) {
        double heading = Math.toRadians(headingDeg);
        Vec3 dir = new Vec3(Math.sin(heading), 0, Math.cos(heading));
        Vec3 flat = point.subtract(dir.scale(AirdropCatalog.SPAWN_DIST));
        double ground = GaDriver.groundAt(l, flat.x, flat.z);
        double initial = Math.max(ground, l.getSeaLevel()) + AirdropCatalog.DROP_AGL + 40;
        if (n == 0) initial = Math.max(initial, ArmorFlight.routeHeight(l,flat,dir,point));
        Vec3 at = new Vec3(flat.x, initial, flat.z);
        loadChunks(l, at);
        String key = "default:" + AirdropCatalog.BLUEPRINT;
        long[] out = new long[1];
        String err = AirSupportSpawn.spawn(l, key, at, team, site < 0, out);
        if (err != null) return err;
        long sid = out[0];
        GaDriver.reserveDrop(sid);
        AirSupportHulls.add(sid);
        IffRegistry.setTransient(l, sid, iff);
        List<BlockPos> seats = com.yourname.radaraddon.para.ParaBoarding.troopSeats(l, VsPhysics.shipById(l, sid));
        if (seats.size() < n) {
            deleteShip(l, sid);
            GaDriver.endDrop(l, sid, "座位不够");
            AirSupportHulls.remove(sid);
            return "蓝图只有 " + seats.size() + " 个运兵座，需要 " + n;
        }
        AirdropSortie s = new AirdropSortie(nextId++, owner, ownerName, l.dimension(), iff, team, point, headingDeg, n, load, l.getGameTime(), site);
        s.shipId = sid;
        if (s.armor()) {
            s.routeHeight=initial;
            SORTIES.put(s.id,s);
            RadarAddonMod.LOGGER.info("[ArmorDrop] sortie {} IL-76 {} from {} heading {} inbound to {}",s.id,sid,at,headingDeg,point);
            return null;
        }
        int missed = 0;
        for (int i = 0; i < n; i++) {
            UUID id = spawnTrooper(l, seats.get(i), owner, site);
            if (id == null) missed++;
            else s.troops.add(id);
        }
        if (missed > 0 && load != null) {
            finish(l.getServer(), s, "伞兵未能全员登机", true);
            return "伞兵未能全员登机，班组已归还";
        }
        if (s.troops.isEmpty()) {
            deleteShip(l, sid);
            GaDriver.endDrop(l, sid, "没有人坐下");
            AirSupportHulls.remove(sid);
            return "伞兵没能入座";
        }
        SORTIES.put(s.id, s);
        RadarAddonMod.LOGGER.info("[PA4] sortie {} spawned ship {} seated {}/{} at ({}, {})", s.id, sid, s.troops.size(), n, Math.round(point.x), Math.round(point.z));
        return null;
    }

    private static void release(ServerLevel l, AirdropSortie s) {
        String no = GaDriver.drop(l, s.shipId, s.point, s.headingDeg);
        if (no != null) {
            finish(l.getServer(), s, "接管失败：" + no, true);
            return;
        }
        if (s.load != null && !s.load.takeOff()) {
            finish(l.getServer(), s, "载荷或运力已失效", true);
            return;
        }
        if (s.armor()) {
            GaDropOrder order = GaDriver.dropOf(s.shipId);
            if (order != null) { order.heavyCargo = true; order.terrainFloor = s.routeHeight; }
        }
        if (!s.armor()) s.zone = ParaZones.set(s.dim, s.point.x, s.point.z, AirdropCatalog.ZONE_R);
        s.phase = AirdropSortie.FLY;
        if (!s.armor()) RadarAddonMod.LOGGER.info("[PA4] sortie {} released, zone r {}", s.id, Math.round(AirdropCatalog.ZONE_R));
    }

    private static void hold(ServerLevel l, Object ship) {
        TaovAirFlightBridge.tickTakeover(l, ship, TaovPilotOwner.PROGRAM, 0, 0.15, 1, 0);
    }

    private static void finish(MinecraftServer server, AirdropSortie s, String why, boolean discardAll) {
        if (s.phase == AirdropSortie.DONE) return;
        boolean flew = s.phase == AirdropSortie.FLY;
        s.phase = AirdropSortie.DONE;
        ServerLevel l = server == null ? null : server.getLevel(s.dim);
        if (s.load != null) s.load.finish(s.transportLost, s.armor() && s.offShipAt >= 0,
                l == null ? s.startTick : l.getGameTime());
        if (l != null) {
            GaDriver.endDrop(l, s.shipId, why);
            if (s.zone != null) ParaZones.remove(s.dim, s.zone);
            for (UUID id : s.troops) {
                if (!(l.getEntity(id) instanceof ParatrooperEntity t) || !t.isAlive()) continue;
                boolean onShip = t.getVehicle() instanceof CrewSeatEntity || t.getVehicle() instanceof ParaCarrierEntity;
                if (discardAll || onShip) t.discard();
            }
            deleteShip(l, s.shipId);
            if (s.armor() && s.offShipAt < 0) {
                ServerPlayer p = server.getPlayerList().getPlayer(s.owner);
                if (p != null) p.sendSystemMessage(net.minecraft.network.chat.Component.literal("IL-76 未投放 N90M。原因：" + why));
            }
            if (flew && s.owner != null) COOLDOWN_UNTIL.put(s.owner, l.getGameTime() + AirdropCatalog.COOLDOWN_TICKS);
        }
        AirSupportHulls.remove(s.shipId);
        RadarAddonMod.LOGGER.info("[PA4] sortie {} done ({})", s.id, why);
    }

    @Nullable
    private static UUID spawnTrooper(ServerLevel l, BlockPos seat, @Nullable UUID owner, int site) {
        if (ParaContent.PARATROOPER == null) return null;
        ParatrooperEntity t = ParaContent.PARATROOPER.create(l);
        if (t == null) return null;
        t.moveTo(seat.getX() + 0.5, seat.getY(), seat.getZ() + 0.5, 0, 0);
        t.finalizeSpawn(l, l.getCurrentDifficultyAt(t.blockPosition()), MobSpawnType.COMMAND, null, null);
        t.setOwner(owner);
        t.setParaState(ParatrooperEntity.FOLLOW);
        if (site >= 0) t.addTag("radaraddon_pa4_site_" + site);
        if (!l.addFreshEntity(t)) return null;
        if (!CrewSeats.sit(l, seat, t)) {
            t.discard();
            return null;
        }
        return t.getUUID();
    }

    private static int seated(ServerLevel l, AirdropSortie s) {
        int n = 0;
        for (UUID id : s.troops) {
            if (l.getEntity(id) instanceof ParatrooperEntity t && t.isAlive() && t.getVehicle() instanceof CrewSeatEntity) n++;
        }
        return n;
    }

    private static boolean anyAboard(ServerLevel l, AirdropSortie s) {
        for (UUID id : s.troops) {
            if (!(l.getEntity(id) instanceof ParatrooperEntity t) || !t.isAlive()) continue;
            if (t.getVehicle() != null) return true;
        }
        return false;
    }

    /** Campaign: the stick has finished gathering, or has been on the ground for 1200 ticks. */
    public static boolean campaignReady(ServerLevel l, AirdropSortie s, long now) {
        if (!s.campaign() || s.phase != AirdropSortie.FLY) return false;
        boolean allIdle = true;
        boolean any = false;
        for (UUID id : s.troops) {
            if (!(l.getEntity(id) instanceof ParatrooperEntity t) || !t.isAlive()) continue;
            any = true;
            if (t.paraState() != ParatrooperEntity.IDLE || t.getVehicle() != null || ParaRally.busy(id)) allIdle = false;
        }
        if (!any) return true;
        if (allIdle) return true;
        return s.offShipAt > 0 && now - s.offShipAt >= 1200;
    }

    public static List<ParatrooperEntity> living(ServerLevel l, AirdropSortie s) {
        List<ParatrooperEntity> out = new ArrayList<>();
        for (UUID id : s.troops) {
            if (l.getEntity(id) instanceof ParatrooperEntity t && t.isAlive()) out.add(t);
        }
        return out;
    }

    public static Iterable<AirdropSortie> sorties() {
        return SORTIES.values();
    }

    @Nullable
    public static AirdropSortie ownedBy(UUID owner) {
        if (owner == null) return null;
        for (AirdropSortie s : SORTIES.values()) if (owner.equals(s.owner) && s.phase != AirdropSortie.DONE) return s;
        return null;
    }

    @Nullable
    private static String refuse(ServerPlayer player, int iff, Vec3 point, int n) {
        lastRefusal = null;
        if (player == null || !(player.level() instanceof ServerLevel l) || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) return lastRefusal = "§c空投失败";
        if (iff <= 0) return lastRefusal = "§c先设置 IFF";
        if (point == null || !NetworkGuards.isFiniteVec(point)) return lastRefusal = "§c空投点无效";
        if (n < 0 || n > AirdropCatalog.SEATS) return lastRefusal = "§c人数要在 1 到 " + AirdropCatalog.SEATS + " 之间";
        Vec3 me = player.position();
        if (me.distanceToSqr(point.x, me.y, point.z) > AirdropCatalog.MAX_RANGE * AirdropCatalog.MAX_RANGE) return lastRefusal = "§c空投点太远（2100 格内）";
        if (ownedBy(player.getUUID()) != null) return lastRefusal = "§e你已有一架运输机（每人同时 " + AirdropCatalog.PER_PLAYER + " 架）";
        long until = FastCd.deadline(l, COOLDOWN_UNTIL.getOrDefault(player.getUUID(), 0L), AirdropCatalog.COOLDOWN_TICKS);
        long now = l.getGameTime();
        if (until > now) return lastRefusal = "§e空投冷却中，还要 " + Math.max(1, (until - now + 19) / 20) + " 秒";
        int code = n == 0 ? ParaRules.SPAWN_OK : ParaRules.spawnCode(n, alive(player));
        if (code != ParaRules.SPAWN_OK) return lastRefusal = code == ParaRules.SPAWN_FULL ? "§c空降兵太多了" : "§c人数不对";
        if (!AirSupportSpawn.available("default:" + AirdropCatalog.BLUEPRINT)) return lastRefusal = "§c服务器没有蓝图 default:" + AirdropCatalog.BLUEPRINT;
        return null;
    }

    private static int alive(ServerPlayer p) {
        int n = 0;
        for (ServerLevel l : p.getServer().getAllLevels())
            for (var e : l.getAllEntities()) if (e instanceof ParatrooperEntity t && t.isAlive()) n++;
        return n;
    }

    private static String teamOf(ServerPlayer player) {
        String team = TaovFactionBridge.teamKey(player);
        return team == null || team.isBlank() ? player.getUUID().toString() : team;
    }

    private static double headingOf(ServerPlayer player, Vec3 point) {
        Vec3 me = player.position();
        double dx = point.x - me.x, dz = point.z - me.z;
        if (dx * dx + dz * dz < 1) {
            Vec3 look = player.getLookAngle();
            dx = look.x;
            dz = look.z;
        }
        return Math.toDegrees(Math.atan2(dx, dz));
    }

    private static void loadChunks(ServerLevel l, Vec3 at) {
        int cx = Mth.floor(at.x) >> 4, cz = Mth.floor(at.z) >> 4;
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++) l.getChunk(cx + x, cz + z);
    }

    private static void deleteShip(ServerLevel l, long sid) {
        if (sid <= 0) return;
        AiCombatMass.discardAi(l, sid);
        VS2ShipOps.deleteShipById(l, sid);
    }
}
