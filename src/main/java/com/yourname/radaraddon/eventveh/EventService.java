package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.eventplatform.air.EventAir;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Restores missing cells in their existing shipyard claims without removing a pilot or replacing the ship. */
final class EventService {
    private final CompoundTag live;
    private final long primary;
    private final long[] ids;
    private final List<EventHull> hulls = new ArrayList<>();
    private final EventStopwatch clock = new EventStopwatch();
    private int hull, cell;
    private long seat;
    private boolean legacyNotified;

    EventService(CompoundTag live) {
        this.live = live;
        primary = live.getLong("primary");
        ids = live.getLongArray("S");
        // Older sorties stored a later field scan or no hulls at all. Keep them playable until normal recall.
        if (legacy(live)) return;
        for (Tag part : live.getList("hulls",Tag.TAG_COMPOUND)) hulls.add(new EventHull((CompoundTag)part));
        if (!paired(ids,primary,hulls.stream().mapToLong(h->h.id).toArray()) || live.getString("team").isBlank())
            throw EventLoadout.bad("缺少已核验的部署快照");
    }

    static boolean legacy(CompoundTag row) {
        return !row.contains("team") && row.hasUUID("P") && row.getLong("primary")>0 && row.contains("S",Tag.TAG_LONG_ARRAY);
    }

    static boolean paired(long[] ids,long primary,long[] recorded) {
        return ids.length>0 && ids.length<=64 && java.util.Arrays.equals(ids,recorded)
                && java.util.Arrays.stream(ids).filter(id->id>0).distinct().count()==ids.length
                && java.util.Arrays.stream(ids).anyMatch(id->id==primary);
    }

    void tick(ServerPlayer pilot,long now) {
        if (hulls.isEmpty()) {
            if (!legacyNotified) {
                legacyNotified=true;
                EventPlatform.notice(pilot,"旧版活动载具可继续使用，回收并重新部署后可启用返航整备");
            }
            return;
        }
        ServerLevel level = pilot.serverLevel();
        if (!EventVehOps.dimKey(level).equals(live.getString("Dim"))) { reset(pilot); return; }
        Object plane = VsPhysics.loadedShipById(level,primary);
        if (plane == null) { reset(pilot); return; }
        String team = EventPlatform.team(pilot);
        var base = EventPlatform.base(pilot.server,team);
        AABB bounds = VsPhysics.worldBounds(plane);
        if (base==null || bounds==null || !team.equals(live.getString("team"))) { reset(pilot); return; }
        Vec3 position = bounds.getCenter();
        boolean inside = base.contains(level,position);
        double speed = VsPhysics.linearVelocity(plane).length();
        if (!live.getBoolean("away")) {
            if (inside && speed<=1.5) return;
            // Record once per departure. A kit change is checked again before any reload.
            var kit=EventPlatform.supplies(pilot.server);
            for (EventHull h : hulls) h.departure(level,kit);
            live.putBoolean("away",true);
            EventPlatform.data(pilot.server).setDirty();
            return;
        }
        var craft=VsPhysics.seatedShip(pilot);
        long id=VsPhysics.shipId(craft);
        if (seat!=id) { reset(pilot); seat=id; }
        if (id<=0 || !pilot.getUUID().equals(EventFleet.owner(pilot.server,id))
                || !CraftSessions.activeFlightSeat(pilot,id,craft)) { reset(pilot); return; }
        boolean ground = false;
        if (inside && speed<=1.5 && pilot.isAlive() && !pilot.isSpectator() && EventPlatform.atBase(pilot)) {
            Vec3 low = new Vec3(position.x,bounds.minY+.5,position.z);
            var hit = WorldShipRayClip.clip(level,low,low.add(0,-3,0),primary);
            ground = !hit.miss() && (hit.shipId()==0 || !pilot.getUUID().equals(EventFleet.owner(pilot.server,hit.shipId())));
        }
        if (!ground) { reset(pilot); return; }
        int ticks = clock.advance(true);
        if (ticks == 1 || ticks>0 && ticks%5==0 && ticks<200) EventPlatform.service(pilot,ticks);
        if (ticks<200) return;
        try {
            // No write until all parts and stations have passed the same preflight.
            for (var part:hulls) {
                Object ship=VsPhysics.loadedShipById(level,part.id);
                var box=VsPhysics.worldBounds(ship);
                if (ship==null || box==null || !VsPhysics.isShipInDimension(level,ship) || VsPhysics.shipLevel(level,ship)!=level
                        || !base.contains(level,box.getCenter()) || !pilot.getUUID().equals(EventFleet.owner(pilot.server,part.id))
                        || !part.check(level,ship,true)) {
                    stop(pilot);
                    return;
                }
            }
            int budget=512;
            while (hull<hulls.size() && budget>0) {
                var part=hulls.get(hull);
                Object ship=VsPhysics.loadedShipById(level,part.id);
                while (cell<part.positions.length && budget-- > 0) {
                    if (!part.repair(level,ship,cell)) { stop(pilot); return; }
                    cell++;
                }
                if (cell==part.positions.length) { hull++; cell=0; }
            }
            if (hull<hulls.size()) return;
            var mounts=new java.util.LinkedHashMap<net.minecraft.core.BlockPos,CompoundTag>();
            for (var part:hulls) {
                if (!part.check(level,VsPhysics.loadedShipById(level,part.id),false)) { stop(pilot); return; }
                part.manifest(mounts);
            }
            if (!CraftSessions.activeFlightSeat(pilot,id,craft)) { stop(pilot); return; }
            EventRearm.restock(pilot,mounts,EventPlatform.supplies(pilot.server));
            if (!CraftSessions.service(pilot,id,craft)) { stop(pilot); return; }
            for (var part:hulls) {
                AiCombatMass.clear(part.id);
                if (part.id!=id) CraftSessions.eventRepair(level,part.id);
                EventAir.bind(level,part.id,team);
            }
            live.putBoolean("away",false);
            EventPlatform.data(pilot.server).setDirty();
            reset(pilot);
            EventPlatform.notice(pilot,"整备完成，已恢复机体并按出击配给补弹");
        } catch (RuntimeException | LinkageError ex) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Event] Service interrupted on hull {}",primary,ex);
            stop(pilot);
        }
    }

    private void stop(ServerPlayer pilot) {
        reset(pilot);
        EventPlatform.notice(pilot,"整备中止，请检查驾驶席、子船位置与挂点后重新停稳");
    }

    private void reset(ServerPlayer p) {
        if (clock.progress()>0) EventPlatform.service(p,0);
        clock.advance(false);
        cell=hull=0;
    }
}
