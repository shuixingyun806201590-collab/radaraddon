package com.yourname.radaraddon.observer.record;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignPlayerShip;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.gps.GpsWorldProfile;
import com.yourname.radaraddon.gps.ReplayMapWorldKey;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.guidance.aam.DecoySim;
import com.yourname.radaraddon.munitions.ChaseableMunitions;
import com.yourname.radaraddon.observer.ObserverFeedServer;
import com.yourname.radaraddon.observer.ObserverFeedShip;
import com.yourname.radaraddon.observer.ReplayCombatEvents;
import com.yourname.radaraddon.observer.ObserverFeedShot;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * OBS-07 server recording (user 11-06: "管理能用的指令 直接开始录制战局 … 全服玩家的VS载具都得确保被录到 然后指令停下 最多能保存2小时的回放").
 * While a recording runs, every FRAME_TICKS server ticks and in every dimension:
 * <ul>
 * <li>every online player's vehicle (CampaignPlayerShip: seat, VS mount, deck box; spectators excluded) is sampled with the replay feed's
 * pose basis (ObserverFeedServer.ship), however far it is from any admin;</li>
 * <li>loaded hulls nobody rides: those within NEAR_CREW of a crewed hull every frame, the rest every AI_EVERY_FRAMES-th frame,
 * nearest to crew first, at most MAX_UNCREWED_PER_FRAME; skipped while degraded (tick budget);</li>
 * <li>rounds registered as they appeared while recording (chaseable munitions, and projectiles fired from inside a sampled hull's box),
 * then decoys, within the file's MAX_SHOTS.</li>
 * </ul>
 * Only loaded ships (VsPhysics.loadedShipById) and loaded entities (ServerLevel.getEntity) are read: no chunk is loaded, no ticket is
 * added, nothing in the world changes. Frame bytes and segment headers go to ReplayRecordWriter's thread; the tick never touches disk.
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ReplayRecordServer {
    static final double LAUNCH_INFLATE = 8, DECOY_RANGE = 3.0E7;
    private static ReplayRecordWriter writer;
    private static ReplayRecordSession session;
    private static ReplayHullCapture models;
    /** Rounds seen appearing while recording: entity id -> dimension. */
    private static final Map<Integer, ResourceKey<Level>> LAUNCHES = new LinkedHashMap<>();
    /** World boxes of the hulls sampled in the last frame, per dimension (launch attribution of plain projectiles). */
    private static final Map<ResourceKey<Level>, List<AABB>> BOXES = new HashMap<>();
    /** Name and facing of each hull, read once per recording. */
    private static final Map<Long, ReplayRecordLabel> LABELS = new HashMap<>();

    private ReplayRecordServer() {
    }

    static ReplayRecordWriter writer() {
        if (writer == null) writer = new ReplayRecordWriter();
        return writer;
    }

    static Path root(MinecraftServer server) {
        return ReplayRecordStore.root(server.getWorldPath(LevelResource.ROOT));
    }

    public static boolean recording() {
        return session != null && !session.stopped();
    }

    public static String start(MinecraftServer server, String name, String by) {
        if (recording()) return "已有录制在进行：" + session.name + "。先 /radar_replay record stop。";
        String n = name == null ? "" : name.replaceAll("[\\p{Cntrl}§]", "").strip();
        if (n.length() > ReplayRecordLimits.MAX_NAME) n = n.substring(0, ReplayRecordLimits.MAX_NAME);
        long now = System.currentTimeMillis();
        if (n.isEmpty()) n = "战局 " + java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm").format(java.time.LocalDateTime.now());
        String id = ReplayRecordStore.newId(now, n);
        LAUNCHES.clear();
        BOXES.clear();
        LABELS.clear();
        models = new ReplayHullCapture();
        String mapKey = server.isDedicatedServer() ? ReplayMapWorldKey.forServer(server)
                : GpsWorldProfile.singleplayer(server.getWorldPath(LevelResource.ROOT));
        session = new ReplayRecordSession(writer(), root(server), id, n, by == null ? "" : by, now, server.getTickCount(), mapKey);
        capturePendingCombat(server,session);
        RadarAddonMod.LOGGER.info("[ReplayRecord] start {} '{}' by {}", id, n, by);
        return "开始服务器录制「" + n + "」（编号 " + id + "）：全服玩家载具 5 Hz，无人载具 1 Hz，最长 2 小时。";
    }

    public static String stop(MinecraftServer server, String reason) {
        if (!recording()) return "当前没有服务器录制。";
        ReplayRecordSession s = session;
        capturePendingCombat(server,s);
        s.stop(server.getTickCount(), reason);
        session = null;
        models = null;
        LAUNCHES.clear();
        BOXES.clear();
        LABELS.clear();
        RadarAddonMod.LOGGER.info("[ReplayRecord] stop {}: {}", s.id(), reason);
        long sec = s.elapsedTicks(server.getTickCount()) / 20;
        return String.format(Locale.ROOT, "已停止服务器录制「%s」（%d:%02d:%02d）：%s。正在后台写盘，管理员可在 战地回放 → 服务器战局 下载。",
                s.name, sec / 3600, sec / 60 % 60, sec % 60, reason);
    }

    public static String status(MinecraftServer server) {
        if (!recording()) return "当前没有服务器录制。/radar_replay record start [名字] 开始。";
        return session.status(server.getTickCount()) + " · IO 待写 " + String.format(Locale.ROOT, "%.1f MiB", writer().pendingBytes() / 1048576.0);
    }
    private static void capturePendingCombat(MinecraftServer server,ReplayRecordSession recording){
        for(ServerLevel level:server.getAllLevels()){
            String dim=level.dimension().location().toString();
            recording.recordCombat(server.getTickCount(),dim,ReplayCombatEvents.capture(level,recording.combatCursor(dim),null,0));
        }
    }

    /** Chat line to every operator online (and the log). */
    static void announce(MinecraftServer server, String text) {
        RadarAddonMod.LOGGER.info("[ReplayRecord] {}", text);
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (p.hasPermissions(2)) p.sendSystemMessage(Component.literal("§e[服务器录像] §r" + text));
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (writer != null) for (ReplayRecordEvent e; (e = writer.poll()) != null; ) dispatch(server, e);
        if (!recording()) return;
        long tick = server.getTickCount();
        String auto = session.autoStopReason(tick);
        if (auto != null) {
            announce(server, stop(server, auto));
            return;
        }
        if (tick % 20 == 0) pruneLaunches(server);
        if (!session.due(tick)) return;
        if (writer().backlogged()) {
            session.drop(tick);
            return;
        }
        long t0 = System.nanoTime();
        session.beginFrame(tick);
        models.beginTick();
        boolean far = session.uncrewedDue(), near = !session.degraded();
        try {
            for (ServerLevel level : server.getAllLevels()) sample(level, tick, near, far);
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.warn("[ReplayRecord] frame skipped", e);
        }
        // Appearance has its own 1 ms/cell budget; it must not degrade the already sampled flight poses.
        session.sampled(Math.max(0, System.nanoTime() - t0 - models.spentNanos()));
    }

    private static void dispatch(MinecraftServer server, ReplayRecordEvent e) {
        if (e.ticket() != 0) {
            ReplayRecordArchive.accept(server, e);
            return;
        }
        if (session != null) session.accept(e);
        switch (e.kind()) {
            case FAILED -> announce(server, "录像写盘失败：" + e.message());
            case PRUNED -> announce(server, "录像保留总量超过 2 GiB，已删除最旧的 " + e.bytes() + " 份：" + e.message());
            case FINISHED -> RadarAddonMod.LOGGER.info("[ReplayRecord] {} saved, {} bytes", e.recordingId(), e.bytes());
            default -> {
            }
        }
    }

    static void sample(ServerLevel level, long tick, boolean near, boolean far) {
        String dim = level.dimension().location().toString();
        Set<Long> crewed = new LinkedHashSet<>();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            long id = CampaignPlayerShip.of(p);
            if (id > 0) crewed.add(id);
        }
        List<ReplayRecordHull> hulls = new ArrayList<>();
        List<Vec3> crew = new ArrayList<>();
        List<AABB> boxes = new ArrayList<>();
        for (long id : crewed) {
            Object ship = VsPhysics.loadedShipById(level, id);
            ReplayRecordHull h = hull(level, dim, ship, true, 0);
            if (h == null) continue;
            hulls.add(h);
            crew.add(new Vec3(h.pose().cx(), h.pose().cy(), h.pose().cz()));
            AABB box = VsPhysics.worldBounds(ship);
            if (box != null) boxes.add(box);
        }
        if (near) {
            List<double[]> order = new ArrayList<>();
            List<Object> found = new ArrayList<>();
            Set<Long> seen = new LinkedHashSet<>(crewed);
            for (Object candidate : VsPhysics.allShips(level)) {
                long id = VsPhysics.shipId(candidate);
                if (!seen.add(id)) continue;
                Object ship = VsPhysics.loadedShipById(level, id);
                Vec3 at = ship == null ? null : VsPhysics.worldPos(ship);
                if (at == null) continue;
                double d = Double.MAX_VALUE;
                for (Vec3 c : crew) d = Math.min(d, c.distanceTo(at));
                if (!far && d > ReplayRecordLimits.NEAR_CREW) continue;
                order.add(new double[]{d, found.size()});
                found.add(ship);
            }
            order.sort(ReplayRecordOrder.NEAREST);
            int taken = 0;
            for (double[] row : order) {
                if (taken >= ReplayRecordLimits.MAX_UNCREWED_PER_FRAME) break;
                Object ship = found.get((int) row[1]);
                ReplayRecordHull h = hull(level, dim, ship, false, row[0]);
                if (h == null) continue;
                hulls.add(h);
                taken++;
                AABB box = VsPhysics.worldBounds(ship);
                if (box != null) boxes.add(box);
            }
        }
        BOXES.put(level.dimension(), boxes);
        session.frame(tick, dim, models.sample(level, hulls), shots(level, crew),
                ReplayCombatEvents.capture(level,session.combatCursor(dim),null,0));
    }

    private static ReplayRecordHull hull(ServerLevel level, String dim, Object ship, boolean crewed, double distance) {
        if (ship == null) return null;
        ObserverFeedShip pose = ObserverFeedServer.ship(level,ship);
        if (pose == null) return null;
        ReplayRecordLabel label = LABELS.get(pose.shipId());
        if (label == null) {
            // first sight in this recording: roster name and facing, as ObserverServer's roster computes them (once per hull)
            double sx = pose.maxX() - pose.minX(), sz = pose.maxZ() - pose.minZ();
            Vec3 f = TaovAirFlightBridge.flightFacing(level, ship);
            Direction facing = f == null || f.lengthSqr() < 1.0e-8 ? (sx > sz ? Direction.EAST : Direction.SOUTH) : Direction.getNearest(f.x, f.y, f.z);
            label = new ReplayRecordLabel(ReplayRecordBody.clean(VsPhysics.shipName(ship), pose.shipId()), facing.get3DDataValue());
            if (LABELS.size() < ReplayRecordLimits.MAX_LAUNCHES) LABELS.put(pose.shipId(), label);
        }
        return new ReplayRecordHull(pose, crewed, distance, label.name(), label.facing());
    }

    private static List<ObserverFeedShot> shots(ServerLevel level, List<Vec3> crew) {
        List<ObserverFeedShot> out = new ArrayList<>();
        int roundsCap = ReplayRecordLimits.MAX_SHOTS - ReplayRecordLimits.MAX_DECOYS;
        for (Map.Entry<Integer, ResourceKey<Level>> e : LAUNCHES.entrySet()) {
            if (out.size() >= roundsCap) break;
            if (!e.getValue().equals(level.dimension())) continue;
            Entity en = level.getEntity(e.getKey());   // loaded entities only
            if (en == null || !en.isAlive() || en.isRemoved()) continue;
            ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(en.getType());
            Vec3 v = en.getDeltaMovement().scale(20);
            ObserverFeedShot s = new ObserverFeedShot(en.getUUID(), key == null ? "unknown:entity" : key.toString(),
                    en.getX(), en.getY(), en.getZ(), (float) v.x, (float) v.y, (float) v.z);
            if (s.valid()) out.add(s);
        }
        if (crew.isEmpty() && out.isEmpty()) return out;
        Vec3 centre = crew.isEmpty() ? new Vec3(out.get(0).x(), out.get(0).y(), out.get(0).z()) : crew.get(0);
        int decoys = 0;
        for (DecoySim d : DecoyCloudIndex.query(level, centre, DECOY_RANGE, null)) {
            if (decoys >= ReplayRecordLimits.MAX_DECOYS || out.size() >= ReplayRecordLimits.MAX_SHOTS) break;
            Vec3 v = d.vel == null ? Vec3.ZERO : d.vel.scale(20);
            ObserverFeedShot s = new ObserverFeedShot(d.id, ObserverFeedShot.DECOY_PREFIX + d.type.toLowerCase(Locale.ROOT),
                    d.pos.x, d.pos.y, d.pos.z, (float) v.x, (float) v.y, (float) v.z);
            if (s.valid()) {
                out.add(s);
                decoys++;
            }
        }
        return out;
    }

    /** Registers rounds as they appear while recording: chaseable munitions anywhere, other projectiles fired from a sampled hull. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!recording() || !(event.getLevel() instanceof ServerLevel level)) return;
        Entity e = event.getEntity();
        if (LAUNCHES.size() >= ReplayRecordLimits.MAX_LAUNCHES || LAUNCHES.containsKey(e.getId())) return;
        boolean keep = ChaseableMunitions.isChaseable(e);
        if (!keep && e instanceof Projectile p) {
            Entity owner = p.getOwner();
            keep = inBoxes(level, e.position()) || (owner != null && inBoxes(level, owner.position()));
        }
        if (keep) LAUNCHES.put(e.getId(), level.dimension());
    }

    private static boolean inBoxes(ServerLevel level, Vec3 at) {
        List<AABB> boxes = BOXES.get(level.dimension());
        if (boxes == null) return false;
        for (AABB b : boxes) if (b.inflate(LAUNCH_INFLATE).contains(at)) return true;
        return false;
    }

    private static void pruneLaunches(MinecraftServer server) {
        for (Iterator<Map.Entry<Integer, ResourceKey<Level>>> it = LAUNCHES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, ResourceKey<Level>> e = it.next();
            ServerLevel level = server.getLevel(e.getValue());
            Entity en = level == null ? null : level.getEntity(e.getKey());
            if (en == null || !en.isAlive() || en.isRemoved()) it.remove();
        }
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        if (recording()) RadarAddonMod.LOGGER.info("[ReplayRecord] {}", stop(event.getServer(), "服务器关闭，录制结束"));
        ReplayRecordArchive.clear();
        ReplayCombatEvents.clear();
        if (writer != null && !writer.drain(30_000)) RadarAddonMod.LOGGER.warn("[ReplayRecord] IO did not finish within 30 s");
    }
}
