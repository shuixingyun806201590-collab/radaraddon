package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.eventplatform.air.EventAir;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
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
    private boolean ready;

    EventService(CompoundTag live) {
        this.live = live;
        primary = live.getLong("primary");
        ids = live.getLongArray("S");
        for (Tag part : live.getList("hulls",Tag.TAG_COMPOUND)) hulls.add(new EventHull((CompoundTag)part));
        ready = !hulls.isEmpty();
    }

    void tick(ServerPlayer pilot,long now) {
        ServerLevel level = pilot.serverLevel();
        if (!EventVehOps.dimKey(level).equals(live.getString("Dim"))) { reset(pilot); return; }
        if (!ready && (now+primary)%5!=0) return;
        Object plane = VsPhysics.loadedShipById(level,primary);
        if (plane == null) { reset(pilot); return; }
        String team = EventPlatform.team(pilot);
        var base = EventPlatform.base(pilot.server,team);
        if (base == null) return;
        AABB bounds = VsPhysics.worldBounds(plane);
        if (bounds == null) return;
        if (!ready) {
            ListTag parts = new ListTag();
            for (long id : ids) {
                var ship = VsPhysics.loadedShipById(level,id);
                if (ship == null) return;
                CompoundTag snapshot = EventHull.capture(level,id,ship);
                if (snapshot == null) return;
                parts.add(snapshot);
            }
            live.put("hulls",parts);
            for (Tag part : parts) {
                EventHull h = new EventHull((CompoundTag)part);
                hulls.add(h);
                EventAir.bind(level,h.id,team);
            }
            ready = true;
            EventPlatform.data(pilot.server).setDirty();
        }
        Vec3 position = bounds.getCenter();
        boolean inside = base.contains(level,position);
        double speed = VsPhysics.linearVelocity(plane).length();
        if (!live.getBoolean("away")) {
            if (inside && speed<=1.5) return;
            // Record once per departure. A kit change is checked again before any reload.
            for (EventHull h : hulls) h.departure(level);
            live.putBoolean("away",true);
            EventPlatform.data(pilot.server).setDirty();
            return;
        }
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
        List<ItemStack> kit = EventPlatform.supplies(pilot.server);
        int budget = 512;
        while (hull < hulls.size() && budget>0) {
            EventHull part = hulls.get(hull);
            Object ship = VsPhysics.loadedShipById(level,part.id);
            if (ship == null) {
                if (com.yourname.radaraddon.vs2.VS2ShipOps.shipPresence(pilot.server,part.id)
                        != com.yourname.radaraddon.vs2.ShipPresence.ABSENT) return;
                hull++;
                cell=0;
                continue;
            }
            while (cell < part.positions.length && budget-- > 0) {
                if (!part.repair(level,ship,cell,kit)) return;
                cell++;
            }
            if (cell==part.positions.length) {
                AiCombatMass.clear(part.id);
                CraftSessions.eventRepair(level,part.id);
                EventAir.bind(level,part.id,team);
                hull++;
                cell=0;
            }
        }
        if (hull==hulls.size()) {
            live.putBoolean("away",false);
            EventPlatform.data(pilot.server).setDirty();
            reset(pilot);
            EventPlatform.notice(pilot,"整备完成，已恢复机体并按出击配给补弹");
        }
    }

    private void reset(ServerPlayer p) {
        if (clock.progress()>0) EventPlatform.service(p,0);
        clock.advance(false);
        cell=hull=0;
    }
}
