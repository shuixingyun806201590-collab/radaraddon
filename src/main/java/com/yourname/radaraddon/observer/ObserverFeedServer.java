package com.yourname.radaraddon.observer;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.guidance.aam.DecoySim;
import com.yourname.radaraddon.munitions.ChaseableMunitions;
import com.yourname.radaraddon.observer.net.ObserverFeedPacket;
import com.yourname.radaraddon.observer.net.ObserverCombatPacket;
import com.yourname.radaraddon.observer.net.ObserverNetwork;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * OBS-05 replay feed (user 10-27: "有些载具有时候会消失一段", "导弹轨迹非常短 大概也就是离人远了就没了", "还能显示干扰物"): the observer's
 * client records only what it has loaded (VS hulls and entity tracking end a few hundred blocks out) and never sees the entity-less
 * countermeasure clouds (DecoyCloudIndex). While an observer records (ObserverServer.recordingObservers) the server sends it, every
 * EVERY ticks (10 per second, the recorder's rate), what lies within RANGE of its anchor:
 * <ul>
 * <li>loaded hulls of this dimension, nearest first (ObserverFeedPacket.MAX_SHIPS): shipyard bounds, the world position of the bounds'
 * centre and the world directions of the local axes, as the recorder computes them on the client;</li>
 * <li>the munitions seen launched while someone observes (ObserverServer.launchedIn, ChaseableMunitions) with entity UUID, type id,
 * position and velocity; then the decoys (radaraddon:decoy_flare / decoy_chaff / decoy_both), nearest first, at most MAX_DECOYS, all
 * within ObserverFeedPacket.MAX_SHOTS.</li>
 * </ul>
 * No chunk is loaded, nothing is generated, nothing in the world changes; the observer only sees what its session already lets it
 * watch (ObserverServer: spectators and operators). Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ObserverFeedServer {
    static final int EVERY = 2, MAX_DECOYS = 128;
    static final double RANGE = 8192;
    private static final java.util.Map<ServerPlayer,Long> cursors=new java.util.WeakHashMap<>();
    private static final java.util.Set<ServerPlayer> withLocks=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    static void resetCombat(ServerPlayer p,boolean on){
        withLocks.remove(p);cursors.remove(p);
        if(on)cursors.put(p,ReplayCombatEvents.capture(p.serverLevel(),-1,p.position(),RANGE).cursor());
    }

    private ObserverFeedServer() {
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % EVERY != 0) return;
        for (ServerPlayer p : ObserverServer.recordingObservers(event.getServer())) {
            try {
                ObserverNetwork.sendFeed(p, feed(p.serverLevel(), p.position()));
                var batch=ReplayCombatEvents.capture(p.serverLevel(),cursors.getOrDefault(p,-1L),p.position(),RANGE);
                cursors.put(p,batch.cursor());
                boolean previous=withLocks.remove(p);
                if(!batch.locks().isEmpty())withLocks.add(p);
                if(previous||!batch.changes().isEmpty()||!batch.locks().isEmpty())
                    ObserverNetwork.sendCombat(p,new ObserverCombatPacket(p.level().dimension().location().toString(),batch));
            } catch (RuntimeException e) {
                RadarAddonMod.LOGGER.warn("[Observer] replay feed skipped for {}", p.getUUID(), e);
            }
        }
    }

    static ObserverFeedPacket feed(ServerLevel level, Vec3 origin) {
        return new ObserverFeedPacket(ships(level, origin), shots(level, origin));
    }

    static List<ObserverFeedShip> ships(ServerLevel level, Vec3 origin) {
        List<ObserverFeedShip> out = new ArrayList<>();
        List<double[]> order = new ArrayList<>();
        List<Object> found = new ArrayList<>();
        for (Object candidate : VsPhysics.allShips(level)) {
            Object ship = VsPhysics.loadedShipById(level, VsPhysics.shipId(candidate));
            Vec3 at = ship == null ? null : VsPhysics.worldPos(ship);
            if (at == null || at.distanceToSqr(origin) > RANGE * RANGE) continue;
            order.add(new double[]{at.distanceToSqr(origin), found.size()});
            found.add(ship);
        }
        order.sort(ObserverFeedOrder.NEAREST);
        for (double[] row : order) {
            if (out.size() >= ObserverFeedPacket.MAX_SHIPS) break;
            ObserverFeedShip s = ship(level,found.get((int) row[1]));
            if (s != null) out.add(s);
        }
        return out;
    }

    /**
     * The recorder's pose basis on the server: the bounds' centre and the unit steps along the local axes, in the world. A server ship
     * has no render transform, so pointToWorld(..., true) is its physics shipToWorld matrix, one transform per point (the false path
     * inverts worldPosToShipyard four times per point).
     */
    public static ObserverFeedShip ship(ServerLevel level,Object ship) {
        if(!VsPhysics.isLiveLevel(level))return null;
        AABB b = VsPhysics.localBounds(ship);
        if (b == null) return null;
        Vec3 c = b.getCenter();
        Vec3 p = VsPhysics.pointToWorld(ship, c, true);
        Vec3 x = VsPhysics.pointToWorld(ship, c.add(1, 0, 0), true);
        Vec3 y = VsPhysics.pointToWorld(ship, c.add(0, 1, 0), true);
        Vec3 z = VsPhysics.pointToWorld(ship, c.add(0, 0, 1), true);
        if (p == null || x == null || y == null || z == null) return null;
        x = x.subtract(p);
        y = y.subtract(p);
        z = z.subtract(p);
        long id=VsPhysics.shipId(ship),group=com.yourname.radaraddon.radar.OwnAirframe.representative(level,id);
        ObserverFeedShip s = new ObserverFeedShip(id, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, p.x, p.y, p.z,
                (float) x.x, (float) x.y, (float) x.z, (float) y.x, (float) y.y, (float) y.z, (float) z.x, (float) z.y, (float) z.z,group);
        return s.valid() ? s : null;
    }

    static List<ObserverFeedShot> shots(ServerLevel level, Vec3 origin) {
        List<ObserverFeedShot> out = new ArrayList<>();
        for (int id : ObserverServer.launchedIn(level)) {
            if (out.size() >= ObserverFeedPacket.MAX_SHOTS) return out;
            Entity e = level.getEntity(id);
            if (e == null || !e.isAlive() || !ChaseableMunitions.isChaseable(e) || e.position().distanceToSqr(origin) > RANGE * RANGE) continue;
            ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
            Vec3 v = e.getDeltaMovement().scale(20);
            ObserverFeedShot s = new ObserverFeedShot(e.getUUID(), key == null ? "unknown:entity" : key.toString(),
                    e.getX(), e.getY(), e.getZ(), (float) v.x, (float) v.y, (float) v.z);
            if (s.valid()) out.add(s);
        }
        List<DecoySim> decoys = DecoyCloudIndex.query(level, origin, RANGE, null);
        List<double[]> order = new ArrayList<>();
        for (int i = 0; i < decoys.size(); i++) order.add(new double[]{decoys.get(i).pos.distanceToSqr(origin), i});
        order.sort(ObserverFeedOrder.NEAREST);
        int taken = 0;
        for (double[] row : order) {
            if (out.size() >= ObserverFeedPacket.MAX_SHOTS || taken >= MAX_DECOYS) break;
            DecoySim d = decoys.get((int) row[1]);
            Vec3 v = d.vel == null ? Vec3.ZERO : d.vel.scale(20);
            ObserverFeedShot s = new ObserverFeedShot(d.id, ObserverFeedShot.DECOY_PREFIX + d.type.toLowerCase(Locale.ROOT),
                    d.pos.x, d.pos.y, d.pos.z, (float) v.x, (float) v.y, (float) v.z);
            if (s.valid()) {
                out.add(s);
                taken++;
            }
        }
        return out;
    }
}
