package com.yourname.radaraddon.observer;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.compat.ControlCraftCameras;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.munitions.ChaseableMunitions;
import com.yourname.radaraddon.observer.net.ObserverNetwork;
import com.yourname.radaraddon.observer.net.ObserverAnchorPacket;
import com.yourname.radaraddon.observer.net.ObserverRequestPacket;
import com.yourname.radaraddon.observer.net.ObserverStatePacket;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Real spectator follow: the server moves only the approved observer, keeping normal terrain/entity/VS subscriptions.
 * No ship teleports, loaded-chunk scans, force tickets, or arbitrary client camera coordinates are accepted.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ObserverServer {
    private static final Map<UUID, ObserverSession> SESSIONS = new HashMap<>();
    private static final Map<UUID, Long> REQUEST_TICKS = new HashMap<>();
    private static final HashSet<UUID> STOP_ACK_DUE = new HashSet<>();
    /** Munitions first seen while someone observes: entity ID -> dimension and judged launcher. */
    private static final Map<Integer, ObserverLaunch> LAUNCHES = new HashMap<>();
    private static final int HEARTBEAT_TIMEOUT = 100;
    static final double FOLLOW_RANGE = 8192, LAUNCH_INFLATE = 8;
    static final int FOLLOW_LINGER_TICKS = 60, RETURN_GRACE_TICKS = 100, MAX_LAUNCHES = 1024;
    private ObserverServer() {}

    /** Network handler calls this on the server main thread. STOP is always allowed and never rate-limited. */
    public static void request(ServerPlayer player, ObserverRequestPacket request) {
        if (player == null || !request.valid()) return;
        UUID id = player.getUUID();
        if (request.action() == ObserverRequestPacket.STOP) {
            // One explicit acknowledgement per START/cancel cycle, including rejected or rate-limited STARTs.
            // Duplicate idle STOPs neither create late acknowledgements nor amplify an idle packet flood.
            boolean acknowledge = STOP_ACK_DUE.remove(id) || SESSIONS.containsKey(id);
            stop(player, "", false);
            if (acknowledge) ObserverNetwork.send(player, new ObserverStatePacket(false, "已退出观战", 0, List.of(), true));
            return;
        }
        if (request.action() == ObserverRequestPacket.RECORD_ON || request.action() == ObserverRequestPacket.RECORD_OFF) {
            // A flag on an existing session only (never starts one), so it bypasses the request rate limit like STOP:
            // the client resends RECORD_ON with its heartbeat and a dropped one must not stop the feed.
            ObserverSession session = SESSIONS.get(id);
            boolean on=request.action()==ObserverRequestPacket.RECORD_ON;
            if (session != null && session.recordFeed!=on) {
                ObserverFeedServer.resetCombat(player,on);
                session.recordFeed=on;
            }
            return;
        }
        long now = player.server.getTickCount();
        boolean newStart = request.action() == ObserverRequestPacket.START && STOP_ACK_DUE.add(id);
        Long previous = REQUEST_TICKS.get(id);
        if (previous != null && now - previous < 2) {
            if (newStart) deny(player, "操作过快，请稍后重试");
            return;
        }
        REQUEST_TICKS.put(id, now);
        ObserverSession session = SESSIONS.get(id);
        if (request.action() == ObserverRequestPacket.START) {
            if (session != null) { send(player, session, "正在观战"); return; }
            start(player, request.shipId(), now);
        } else if (session != null && request.action() == ObserverRequestPacket.HEARTBEAT) {
            session.lastHeartbeat = now;
        } else if (session != null && request.action() == ObserverRequestPacket.SELECT) {
            ObserverTarget listed = session.targets.stream().filter(t -> t.shipId() == request.shipId()).findFirst().orElse(null);
            if (listed == null) { send(player, session, "该载具不在观战清单中"); return; }
            Object ship = VsPhysics.loadedShipById(player.serverLevel(), request.shipId());
            if (ship == null) { send(player,session,"所选载具暂未同步，继续跟随当前目标"); return; }
            session.selectedId = request.shipId(); session.lastSelected = listed; session.lastHeartbeat = now; clearFollow(session);
            send(player, session, "已切换观战载具");
            if (!follow(player, session,ship, true)) stop(player, "目标位置不可用，已退出观战", true);
        } else if (session != null && request.action() == ObserverRequestPacket.FOLLOW_MUNITION) {
            session.lastHeartbeat = now;
            Entity munition = player.serverLevel().getEntity(request.entityId());
            String rejected = followRejection(player, session, munition);
            if (rejected != null) { send(player, session, rejected); return; }
            session.followEntityId = munition.getId(); session.followLostTick = -1; session.followEnd = munition.position();
            resetVehicleBudget(player,session,munition.position());
            if (LAUNCHES.size() < MAX_LAUNCHES) LAUNCHES.putIfAbsent(munition.getId(), new ObserverLaunch(player.serverLevel().dimension(), 0));
            anchor(player, munition.position(), true);
            session.munitions = munitions(player.serverLevel(), session);
            send(player, session, "跟随弹药：" + label(munition));
        } else if (session != null && request.action() == ObserverRequestPacket.UNFOLLOW) {
            session.lastHeartbeat = now;
            if (session.followEntityId == 0) { send(player, session, "当前未跟随弹药"); return; }
            if (!returnToVehicle(player, session, now)) stop(player, "目标已卸载或删除，已退出观战", true);
        }
    }

    /** Server-side checks for a client's follow request; null = accepted. The client only names an entity ID. */
    private static String followRejection(ServerPlayer player, ObserverSession session, Entity munition) {
        if (munition == null) return "弹药不存在或已消失";
        if (munition.level() != player.serverLevel()) return "弹药不在当前维度";
        if (!ChaseableMunitions.isChaseable(munition)) return "该对象不是可跟随的弹药";
        Vec3 at = munition.position();
        if (!anchorable(at)) return "弹药位置不可用";
        Object ship = VsPhysics.loadedShipById(player.serverLevel(), session.selectedId);
        Vec3 from = ship == null ? null : VsPhysics.worldPos(ship);
        if (from == null) from = player.position();
        if (at.distanceToSqr(from) > FOLLOW_RANGE * FOLLOW_RANGE) return "弹药距观战载具超过 8192 格";
        return null;
    }

    private static void start(ServerPlayer player, long requested, long now) {
        if (!player.isAlive() || player.isRemoved()) return;
        if (!player.hasPermissions(2) && !player.isSpectator()) {
            deny(player, "仅旁观者或管理员可启用观战"); return;
        }
        if (player.isPassenger()) { deny(player, "请先离开座椅或载具再进入观战"); return; }
        // A surviving marker means a prior crash/disconnect still has a return to finish; never overwrite it.
        if (player.getPersistentData().contains(ObserverSession.RETURN_TAG)) {
            recover(player, false); deny(player, "已恢复上次观战返回点，请再次进入"); return;
        }
        ObserverSession session = new ObserverSession(player, now);
        session.targets = roster(player.serverLevel(), player.position(), requested);
        ObserverTarget selected = null;
        if (requested > 0) {
            for (ObserverTarget t : session.targets) if (t.shipId() == requested) { selected = t; break; }
        } else {
            double nearest = Double.POSITIVE_INFINITY;
            for (ObserverTarget t : session.targets) {
                double distance = player.distanceToSqr(t.x(), t.y(), t.z());
                if (distance < nearest) { nearest = distance; selected = t; }
            }
        }
        if (selected == null) { deny(player, "当前维度没有可观战的已加载载具"); return; }
        Object ship = VsPhysics.loadedShipById(player.serverLevel(), selected.shipId());
        if (ship == null) { deny(player, "目标已卸载，请重试"); return; }
        session.selectedId = selected.shipId(); session.lastSelected = selected; session.save(player);
        SESSIONS.put(player.getUUID(), session);
        ControlCraftCameras.resetServer(player.getUUID());
        player.setCamera(player);
        player.setGameMode(GameType.SPECTATOR);
        send(player, session, "观战已开启");
        if (!follow(player, session,ship, true)) stop(player, "目标位置不可用，已退出观战", true);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SESSIONS.isEmpty()) return;
        MinecraftServer server = event.getServer(); long now = server.getTickCount();
        for (UUID id : List.copyOf(SESSIONS.keySet())) {
            ObserverSession session = SESSIONS.get(id);
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (session == null) continue;
            if (player == null) { SESSIONS.remove(id); REQUEST_TICKS.remove(id); continue; }
            if (!player.isAlive() || player.isRemoved()) { stop(player, "观战已结束", true); continue; }
            if (!player.level().dimension().equals(session.watchDimension)) {
                stop(player, "维度已变化，已返回观战起点", true); continue;
            }
            if (!player.isSpectator()) { stop(player, "游戏模式已变化，观战结束", true); continue; }
            if (now - session.lastHeartbeat > HEARTBEAT_TIMEOUT) {
                stop(player, "观战连接超时，已返回", true); continue;
            }
            Object ship = VsPhysics.loadedShipById(player.serverLevel(), session.selectedId);
            if (session.followEntityId != 0) {
                if (!followMunition(player, session, now)) { stop(player, "目标已卸载或删除，已退出观战", true); continue; }
            } else if ((ship == null || !follow(player, session,ship, false)) && now >= session.returnGraceUntil
                    && !session.anchorBudget.waiting(now)) {
                // After a munition follow the vehicle may still be streaming back in around the returned anchor.
                stop(player, "目标已卸载或删除，已退出观战", true); continue;
            }
            if (now - session.lastRoster >= 20) {
                session.lastRoster = now;
                session.targets = roster(player.serverLevel(), player.position(), session.selectedId);
                if (session.targets.stream().noneMatch(t -> t.shipId() == session.selectedId)) {
                    // A vehicle left behind while following a munition may unload; keep its last entry until it is back.
                    boolean away = session.followEntityId != 0 || now < session.returnGraceUntil || session.anchorBudget.waiting(now);
                    if (!away || session.lastSelected == null) { stop(player, "目标位置不可用，已退出观战", true); continue; }
                    session.targets = withEntry(session.targets, session.lastSelected);
                }
                for (ObserverTarget t : session.targets) if (t.shipId() == session.selectedId) session.lastSelected = t;
                session.munitions = munitions(player.serverLevel(), session);
                session.launchSeen = false;
                send(player, session, "");
            } else if (session.launchSeen) {
                session.launchSeen = false;
                session.munitions = munitions(player.serverLevel(), session);
                send(player, session, "");
            }
        }
        if (now % 20 == 0) pruneLaunches(server);
    }

    /** Anchor rides the munition; once it is gone hold at the end point, then go back to the selected vehicle. */
    private static boolean followMunition(ServerPlayer player, ObserverSession session, long now) {
        Entity munition = session.followLostTick < 0 ? player.serverLevel().getEntity(session.followEntityId) : null;
        if (munition != null && munition.level() == player.serverLevel() && ChaseableMunitions.isChaseable(munition)
                && anchorable(munition.position())) {
            session.followEnd = munition.position();
            anchor(player, session.followEnd, false);
            return true;
        }
        if (session.followLostTick < 0) session.followLostTick = now;   // vanished: no cause is claimed
        if (now - session.followLostTick < FOLLOW_LINGER_TICKS) return true;
        return returnToVehicle(player, session, now);
    }

    private static boolean returnToVehicle(ServerPlayer player, ObserverSession session, long now) {
        clearFollow(session);
        session.returnGraceUntil = now + RETURN_GRACE_TICKS;
        Object ship = VsPhysics.loadedShipById(player.serverLevel(), session.selectedId);
        if (ship != null) {
            if (!follow(player, session,ship, true)) return false;
        } else if (session.lastSelected != null && anchorable(new Vec3(session.lastSelected.x(), session.lastSelected.y(), session.lastSelected.z()))) {
            Vec3 previous=new Vec3(session.lastSelected.x(), session.lastSelected.y()+16, session.lastSelected.z());
            anchor(player,previous,true);
            resetVehicleBudget(player,session,previous);
        } else return false;
        send(player, session, "已返回观战载具");
        return true;
    }

    private static void clearFollow(ObserverSession session) {
        session.followEntityId = 0; session.followLostTick = -1; session.followEnd = null;
    }

    private static List<ObserverTarget> withEntry(List<ObserverTarget> roster, ObserverTarget kept) {
        List<ObserverTarget> out = new ArrayList<>(roster);
        if (out.size() >= ObserverStatePacket.MAX_TARGETS) out.remove(out.size() - 1);
        out.add(kept);
        out.sort(Comparator.comparingLong(ObserverTarget::shipId));
        return List.copyOf(out);
    }

    /** Actual player position is a server-selected subscription anchor; client cinema framing is independent. */
    private static boolean follow(ServerPlayer player, ObserverSession session,Object ship, boolean selectionChanged) {
        Vec3 at = VsPhysics.worldPos(ship);
        if (!anchorable(at)) return false;
        Vec3 desired = new Vec3(at.x, at.y + 16, at.z);
        if (!anchorable(desired)) return false;
        if (selectionChanged) {
            anchor(player,desired,true);
            resetVehicleBudget(player,session,desired);
            return true;
        }
        ObserverAnchorBudget budget = session.anchorBudget;
        boolean wasPaced = budget.paced(), wasLimited = budget.beyondBurst();
        var subscribed = player.getLastSectionPos();
        boolean move = budget.move(player.server.getTickCount(),desired.x,desired.y,desired.z,
                subscribed.x(),subscribed.z(),player.server.getPlayerList().getViewDistance());
        if (move) anchor(player,desired,false);
        if (wasPaced!=budget.paced() || wasLimited!=budget.beyondBurst() || move&&budget.paced())
            sendAnchor(player,session);
        return true;
    }

    private static void resetVehicleBudget(ServerPlayer player,ObserverSession session,Vec3 point) {
        boolean wasPaced=session.anchorBudget.paced();
        session.anchorBudget.reset(player.server.getTickCount(),point.x,point.y,point.z);
        if(wasPaced)sendAnchor(player,session);
    }
    private static void sendAnchor(ServerPlayer player,ObserverSession session) {
        Vec3 actual=player.position();
        ObserverNetwork.sendAnchor(player,new ObserverAnchorPacket(session.selectedId,session.followEntityId,
                actual.x,actual.y,actual.z,session.anchorBudget.paced(),session.anchorBudget.beyondBurst()));
    }

    private static boolean anchorable(Vec3 at) {
        return at != null && ObserverTarget.finite(at.x, at.y, at.z)
                && Math.abs(at.x) < 29_999_000 && Math.abs(at.z) < 29_999_000 && Math.abs(at.y)<30_000_000;
    }

    /**
     * Moves only the approved observer. A jump (new target) is one teleport; tracking never makes teleport handshakes.
     * PERF-4: Forge's Entity.setPosRaw loads the destination chunk synchronously (spark k4o903l3G9: anchor in getChunkBlocking).
     * While that chunk is not loaded the move is skipped this tick; the next tick's follow / munition step asks again.
     */
    private static void anchor(ServerPlayer player, Vec3 at, boolean jump) {
        if (player.serverLevel().getChunkSource().getChunkNow((int) Math.floor(at.x) >> 4, (int) Math.floor(at.z) >> 4) == null) return;
        player.setCamera(player);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        if (jump) {
            player.teleportTo(at.x, at.y, at.z);
        } else {
            // ServerPlayer.teleportTo increments an acknowledgement ID and sends a position packet each time.
            // Continuous tracking must not create 20 teleport handshakes/s. The independent client camera also
            // makes vanilla LocalPlayer.sendPosition skip body movement packets (isControlledCamera == false).
            player.setPos(at.x, at.y, at.z);
            player.connection.resetPosition();
        }
        // Updates entity trackers, cache centre, existing terrain and VS subscriptions from the authoritative anchor.
        // With spectatorsGenerateChunks=false vanilla only sends already-ticking chunks; we keep that rule intact.
        player.serverLevel().getChunkSource().move(player);
    }

    /**
     * OBS-05: the players whose clients record (session open, RECORD_ON), for ObserverFeedServer. A copy; the feed never touches the
     * session itself.
     */
    public static List<ServerPlayer> recordingObservers(MinecraftServer server) {
        List<ServerPlayer> out = new ArrayList<>();
        for (Map.Entry<UUID, ObserverSession> e : SESSIONS.entrySet()) {
            if (!e.getValue().recordFeed) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p != null && p.isSpectator() && p.isAlive() && !p.isRemoved() && p.level().dimension().equals(e.getValue().watchDimension)) out.add(p);
        }
        return out;
    }
    static boolean recordingIn(ServerLevel level){
        for(ObserverSession session:SESSIONS.values())if(session.recordFeed&&session.watchDimension.equals(level.dimension()))return true;
        return false;
    }

    /** OBS-05: entity IDs of the munitions seen launched in this dimension while someone observes (ObserverFeedServer's rounds). */
    public static List<Integer> launchedIn(ServerLevel level) {
        List<Integer> out = new ArrayList<>();
        for (Map.Entry<Integer, ObserverLaunch> e : LAUNCHES.entrySet()) if (e.getValue().dimension().equals(level.dimension())) out.add(e.getKey());
        return out;
    }

    /** Followable rounds near the watched vehicle, newest first; the followed one is always listed while it flies. */
    private static List<ObserverMunition> munitions(ServerLevel level, ObserverSession session) {
        Object ship = VsPhysics.loadedShipById(level, session.selectedId);
        Vec3 near = ship == null ? null : VsPhysics.worldPos(ship);
        if (near == null && session.lastSelected != null) near = new Vec3(session.lastSelected.x(), session.lastSelected.y(), session.lastSelected.z());
        List<Entity> found = new ArrayList<>();
        Entity followed = null;
        for (Map.Entry<Integer, ObserverLaunch> launch : LAUNCHES.entrySet()) {
            if (!launch.getValue().dimension().equals(level.dimension())) continue;
            Entity e = level.getEntity(launch.getKey());
            if (!ChaseableMunitions.isChaseable(e) || !anchorable(e.position())) continue;
            if (e.getId() == session.followEntityId) followed = e;
            else if (near != null && e.position().distanceToSqr(near) <= FOLLOW_RANGE * FOLLOW_RANGE) found.add(e);
        }
        if (followed == null && session.followEntityId != 0) {
            Entity e = level.getEntity(session.followEntityId);
            if (ChaseableMunitions.isChaseable(e) && anchorable(e.position())) followed = e;
        }
        if (followed != null) found.add(followed);
        found.sort(Comparator.comparingInt((Entity e) -> e.tickCount).thenComparingInt(Entity::getId));
        if (found.size() > ObserverStatePacket.MAX_MUNITIONS) {
            boolean kept = found.subList(0, ObserverStatePacket.MAX_MUNITIONS).contains(followed);
            found = new ArrayList<>(found.subList(0, ObserverStatePacket.MAX_MUNITIONS));
            if (followed != null && !kept) found.set(found.size() - 1, followed);
        }
        List<ObserverMunition> out = new ArrayList<>();
        for (Entity e : found) {
            ObserverMunition m = new ObserverMunition(e.getId(), label(e), LAUNCHES.containsKey(e.getId()) ? LAUNCHES.get(e.getId()).launcherShipId() : 0);
            if (m.valid()) out.add(m);
        }
        return List.copyOf(out);
    }

    private static String label(Entity e) {
        String name = ChaseableMunitions.munitionLabel(e);
        name = name == null ? "" : name.replaceAll("[\\p{Cntrl}§]", "");
        if (name.isBlank()) name = "弹药";
        return name.length() > ObserverMunition.MAX_LABEL ? name.substring(0, ObserverMunition.MAX_LABEL) : name;
    }

    /**
     * Launcher of a munition as it first appears: the one watched vehicle whose world box (+8 blocks) holds its owner, else
     * its spawn point. No match or several matches stay 0 — never attributed by guess.
     */
    static long launcher(ServerLevel level, Entity munition) {
        java.util.LinkedHashSet<Long> watched = new java.util.LinkedHashSet<>();
        for (ObserverSession s : SESSIONS.values()) if (s.watchDimension.equals(level.dimension())) for (ObserverTarget t : s.targets) watched.add(t.shipId());
        Entity owner = munition instanceof Projectile p ? p.getOwner() : null;
        long byOwner = owner == null ? 0 : containing(level, watched, owner.position());
        return byOwner > 0 ? byOwner : containing(level, watched, munition.position());
    }

    private static long containing(ServerLevel level, Iterable<Long> ships, Vec3 at) {
        long found = 0;
        for (long id : ships) {
            AABB box = VsPhysics.worldBounds(VsPhysics.loadedShipById(level, id));
            if (box == null || !box.inflate(LAUNCH_INFLATE).contains(at)) continue;
            if (found != 0) return 0;
            found = id;
        }
        return found;
    }

    @SubscribeEvent public static void onJoin(EntityJoinLevelEvent event) {
        if (SESSIONS.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) return;
        Entity e = event.getEntity();
        if (LAUNCHES.size() >= MAX_LAUNCHES || LAUNCHES.containsKey(e.getId()) || !ChaseableMunitions.isChaseable(e)) return;
        // A round reloaded from disk did not just leave a launcher: its origin is unknown.
        long launcher = event.loadedFromDisk() ? 0 : launcher(level, e);
        LAUNCHES.put(e.getId(), new ObserverLaunch(level.dimension(), launcher));
        // Observers of the launching vehicle hear about it on the next tick (auto-follow), not at the next roster second.
        if (launcher > 0) for (ObserverSession s : SESSIONS.values())
            if (s.selectedId == launcher && s.watchDimension.equals(level.dimension())) s.launchSeen = true;
    }

    private static void pruneLaunches(MinecraftServer server) {
        if (SESSIONS.isEmpty()) { LAUNCHES.clear(); return; }
        LAUNCHES.entrySet().removeIf(entry -> {
            ServerLevel level = server.getLevel(entry.getValue().dimension());
            return level == null || !ChaseableMunitions.isChaseable(level.getEntity(entry.getKey()));
        });
    }

    /** Metadata only, once per second while watching. No enumeration of block entities or forced chunk loads. */
    private static List<ObserverTarget> roster(ServerLevel level, Vec3 origin, long selected) {
        List<ObserverTarget> candidates = new ArrayList<>();
        Map<Long, Object> loaded = new HashMap<>();
        for (Object candidate : VsPhysics.allShips(level)) {
            long id = VsPhysics.shipId(candidate);
            if (loaded.containsKey(id)) continue;
            // This facade is strict about the current dimension; VS's ship world itself is shared across dimensions.
            Object ship = VsPhysics.loadedShipById(level, id);
            if (ship == null) continue;
            Vec3 at = VsPhysics.worldPos(ship);
            if (at == null) continue;
            ObserverTarget cheap = new ObserverTarget(id, "", at.x, at.y, at.z, 1, 1, 1, 3);
            if (!cheap.valid()) continue;
            loaded.put(id, ship); candidates.add(cheap);
        }
        // Freeze positions once: comparator must never perform reflection/VS lookups O(N log N) times.
        candidates.sort(Comparator.<ObserverTarget>comparingInt(t -> t.shipId() == selected ? 0 : 1)
                .thenComparingDouble(t -> { double x=t.x()-origin.x,y=t.y()-origin.y,z=t.z()-origin.z; return x*x+y*y+z*z; })
                .thenComparingLong(ObserverTarget::shipId));
        List<ObserverTarget> out = new ArrayList<>();
        for (ObserverTarget candidate : candidates) {
            if (out.size() >= ObserverStatePacket.MAX_TARGETS) break;
            long id = candidate.shipId();
            Object ship = loaded.get(id);
            AABB bounds = VsPhysics.localBounds(ship);
            if (bounds == null) continue;
            double sx = bounds.getXsize(), sy = bounds.getYsize(), sz = bounds.getZsize();
            Vec3 localFacing = TaovAirFlightBridge.flightFacing(level, ship);
            Direction facing = localFacing == null || localFacing.lengthSqr() < 1.0e-8
                    ? (sx > sz ? Direction.EAST : Direction.SOUTH)
                    : Direction.getNearest(localFacing.x, localFacing.y, localFacing.z);
            boolean xAxis = facing.getAxis() == Direction.Axis.X;
            String name = VsPhysics.shipName(ship);
            if (name == null || name.isBlank()) name = "载具 #" + id;
            name = name.replaceAll("[\\p{Cntrl}§]", "");
            if (name.length() > ObserverTarget.MAX_NAME) name = name.substring(0, ObserverTarget.MAX_NAME);
            ObserverTarget target = new ObserverTarget(id, name, candidate.x(), candidate.y(), candidate.z(),
                    Math.max(.5, (xAxis ? sz : sx) * .5), Math.max(.5, sy * .5), Math.max(.5, (xAxis ? sx : sz) * .5), facing.get3DDataValue());
            if (target.valid()) out.add(target);
        }
        out.sort(Comparator.comparingLong(ObserverTarget::shipId));
        return List.copyOf(out);
    }

    private static void deny(ServerPlayer p, String message) {
        ObserverNetwork.send(p, new ObserverStatePacket(false, message, 0, List.of()));
    }
    private static void send(ServerPlayer p, ObserverSession s, String message) {
        ObserverNetwork.send(p, new ObserverStatePacket(true, message, s.selectedId, s.targets, false, s.followEntityId, s.munitions));
    }

    private static void stop(ServerPlayer p, String message, boolean notify) {
        ObserverSession session = SESSIONS.remove(p.getUUID());
        if (session == null) session = ObserverSession.load(p);
        if (session != null && p.isAlive() && !p.isRemoved()) restore(p, session);
        // If dead, leave the saved marker for Clone/Respawn. Never resurrect or switch a dead entity's mode.
        if (notify) deny(p, message);
    }

    private static void restore(ServerPlayer p, ObserverSession session) {
        ServerLevel destination = p.server.getLevel(session.originDimension);
        // Remove before teleport: PlayerChangedDimensionEvent can synchronously re-enter this handler.
        p.getPersistentData().remove(ObserverSession.RETURN_TAG);
        p.setCamera(p); p.setDeltaMovement(Vec3.ZERO); p.fallDistance = 0;
        if (destination != null) {
            p.teleportTo(destination, session.origin.x, session.origin.y, session.origin.z, session.yaw, session.pitch);
        } else {
            // A removed custom dimension must not leave a survival player at the last airborne camera anchor.
            ServerLevel fallback = p.server.overworld();
            var spawn = fallback.getSharedSpawnPos();
            p.teleportTo(fallback, spawn.getX() + .5, spawn.getY() + 1, spawn.getZ() + .5, session.yaw, session.pitch);
            RadarAddonMod.LOGGER.warn("[Observer] return dimension unavailable for {}; restored mode at overworld spawn", p.getUUID());
        }
        p.setGameMode(session.mode);
    }

    private static void recover(ServerPlayer p, boolean notify) {
        ObserverSession saved = ObserverSession.load(p);
        if (saved == null) {
            if (p.getPersistentData().contains(ObserverSession.RETURN_TAG)) {
                p.getPersistentData().remove(ObserverSession.RETURN_TAG);
                RadarAddonMod.LOGGER.warn("[Observer] invalid return marker for {}; not guessing a game mode", p.getUUID());
            }
            return;
        }
        if (p.isAlive() && !p.isRemoved()) {
            restore(p, saved);
            if (notify) deny(p, "已恢复观战前的位置和模式");
        }
    }

    @SubscribeEvent public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            stop(p, "", false); REQUEST_TICKS.remove(p.getUUID()); STOP_ACK_DUE.remove(p.getUUID());
        }
    }
    @SubscribeEvent public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) { SESSIONS.remove(p.getUUID()); REQUEST_TICKS.remove(p.getUUID()); STOP_ACK_DUE.remove(p.getUUID()); recover(p, true); }
    }
    @SubscribeEvent public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && SESSIONS.containsKey(p.getUUID())) stop(p, "维度已变化，观战结束", true);
    }
    @SubscribeEvent public static void onClone(PlayerEvent.Clone event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var previous = event.getOriginal().getPersistentData();
        if (previous.contains(ObserverSession.RETURN_TAG, 10))
            p.getPersistentData().put(ObserverSession.RETURN_TAG, previous.getCompound(ObserverSession.RETURN_TAG).copy());
        SESSIONS.remove(p.getUUID());
    }
    @SubscribeEvent public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) recover(p, true);
    }
    @SubscribeEvent public static void onStopping(ServerStoppingEvent event) {
        for (ServerPlayer p : List.copyOf(event.getServer().getPlayerList().getPlayers())) stop(p, "", false);
        SESSIONS.clear(); REQUEST_TICKS.clear(); STOP_ACK_DUE.clear(); LAUNCHES.clear();
    }
    @SubscribeEvent public static void onStopped(ServerStoppedEvent event) { SESSIONS.clear(); REQUEST_TICKS.clear(); STOP_ACK_DUE.clear(); LAUNCHES.clear(); }
}
