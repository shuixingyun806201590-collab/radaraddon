package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.block.entity.PeriscopeBlockEntity;
import com.yourname.radaraddon.radionet.TacticalRadioBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.*;

/** One small server-side description per active hull. Only real, supported adapters expose control options. */
public final class CrewModules {
    private static final Map<Long,CrewModules> caches=new HashMap<>();
    final UUID identity;
    final long ship;
    final int until;
    final List<BlockPos> seats=new ArrayList<>();
    final Map<BlockPos,String> keys=new HashMap<>();
    BlockPos anchor;
    boolean lua;

    private CrewModules(ServerLevel level,Object body,CrewVehicle car) {
        identity=car.id; ship=VsPhysics.shipId(body);
        until=level.getServer().getTickCount()+40;
        CrewShipScan.forEach(level,body,be -> {
            if (be.isRemoved()) return;
            BlockPos p=be.getBlockPos();
            if (be instanceof CrewSeatBlockEntity s && CrewBoarding.crewSeat(level,p)
                    && VsPhysics.shipId(VsPhysics.shipAt(level,p))==ship) {
                seats.add(p.immutable());
                if (s.seatId().equals(car.anchor)) anchor=p.immutable();
            }
            if (CrewDrive.backend().scriptController(be)) lua=true;
        });
        seats.sort(Comparator.<BlockPos>comparingInt(p -> CrewDriveRules.controlRank(CrewBoarding.role(level,p))).thenComparing(BlockPos::compareTo));
        if (anchor==null && !seats.isEmpty()) {
            anchor=seats.get(0);
            if (car.anchor==null) {
                car.anchor=CrewSeats.seatIdAt(level,anchor);
                CrewVehicleData.get(level.getServer()).setDirty();
            }
        }
    }
    static CrewModules get(ServerLevel l,Object ship,CrewVehicle car) {
        long id=VsPhysics.shipId(ship);
        CrewModules cache=caches.get(id);
        if (cache==null || !cache.identity.equals(car.id) || cache.until<=l.getServer().getTickCount()) {
            cache=new CrewModules(l,ship,car);
            caches.put(id,cache);
        }
        return cache;
    }
    static BlockPos anchor(ServerLevel l,Object ship,CrewVehicle v) { return get(l,ship,v).anchor; }
    static void expire(int now) { if (now%80==0) caches.values().removeIf(c->c.until<=now); }
    static void invalidate(CrewVehicle v) { caches.values().removeIf(c->c.identity.equals(v.id)); }
    static void clear() { caches.clear(); }

    static String kind(BlockEntity be) {
        if (be instanceof PeriscopeBlockEntity) return "view";
        if (be instanceof TacticalRadioBlockEntity) return "radio";
        if (CrewDrive.backend().isDriveUnit(be)) return "drive";
        return null;
    }
    private String key(ServerLevel l,Object body,BlockEntity be) {
        return keys.computeIfAbsent(be.getBlockPos(),p->CrewConsole.componentKey(l,body,be));
    }
    private int group(ServerLevel l,CrewVehicle car,String key,String family) {
        int requested=car.options.getOrDefault("group/"+key,0);
        if (requested!=0) return requested-1;
        if ("drive".equals(family)) return CrewSeatAssign.ROLE_DRIVER;
        for (int role:new int[]{2,1,0}) for (BlockPos p:seats)
            if (l.hasChunkAt(p) && CrewBoarding.role(l,p)==role) return role;
        return CrewSeatAssign.ROLE_COMMANDER;
    }
    private BlockPos occupied(ServerLevel l,int role) {
        for (BlockPos pos:seats) {
            if (!l.hasChunkAt(pos) || CrewBoarding.role(l,pos)!=role) continue;
            Entity e=CrewFleet.occupant(l,pos);
            if (e!=null && e.isAlive() && CrewFleet.qualified(l,pos,e)) return pos;
        }
        return null;
    }
    /** Called only for the manual crew channel. Original kinetics and AI operation remain untouched. */
    public static boolean crewInput(ServerLevel l,Object ship,long id,BlockEntity wheel) {
        if (com.yourname.radaraddon.tank.TankSeatSessions.driving(id)) return true;
        CrewVehicle car=CrewVehicleData.get(l.getServer()).live.get(id);
        if (car==null) return true;
        CrewModules c=get(l,ship,car);
        if (!c.lua && car.options.isEmpty()) return true;
        String key=c.key(l,ship,wheel);
        if (c.lua && car.options.getOrDefault("script/"+key,0)==0) return false;
        int role=c.group(l,car,key,"drive");
        return role==0 || c.occupied(l,role)!=null;
    }
    static void describe(ServerPlayer p,Object ship,CrewVehicle car,BlockEntity be,CompoundTag r) {
        String family=kind(be);
        if (family==null) return;
        ServerLevel l=p.serverLevel();
        CrewModules c=get(l,ship,car);
        String key=c.key(l,ship,be);
        r.putString("slot",key);
        boolean original=c.lua && car.options.getOrDefault("script/"+key,0)==0;
        describePost(p,car,r,c,family,key,original);
        if (be instanceof TacticalRadioBlockEntity radio && r.getBoolean("panel")) r.putString("callsign",radio.getCallsign());
    }
    static void navigation(ServerPlayer p,Object ship,CrewVehicle car,CompoundTag r) {
        CrewModules c=get(p.serverLevel(),ship,car);
        r.putInt("group",car.options.getOrDefault("group/nav",0));
        r.putLong("pos",Long.MAX_VALUE);
        r.putString("slot","nav");
        describePost(p,car,r,c,"nav","nav",false);
        if (!r.getBoolean("panel")) return;
        var box=VsPhysics.worldBounds(ship);
        if (box==null) return;
        var center=box.getCenter();
        var velocity=VsPhysics.linearVelocity(ship);
        String course=velocity.horizontalDistanceSqr()<0.25 ? "静止" :
                Math.floorMod(Math.round((float)Math.toDegrees(Math.atan2(velocity.x,-velocity.z))),360)+"°";
        r.putString("reading","X "+(int)Math.floor(center.x)+"  Z "+(int)Math.floor(center.z)+"  /  "+course);
    }
    private static void describePost(ServerPlayer p,CrewVehicle car,CompoundTag r,CrewModules c,String family,String key,boolean original) {
        ServerLevel l=p.serverLevel();
        int role=c.group(l,car,key,family);
        BlockPos seat=c.occupied(l,role);
        Entity operator=seat==null ? null : CrewFleet.occupant(l,seat);
        r.putString("family",family); r.putInt("role",role);
        r.putBoolean("scripted",c.lua && !"nav".equals(family)); r.putBoolean("original",original);
        boolean live=operator!=null && !original;
        r.putBoolean("live",live);
        if (operator!=null) {
            r.putLong("post",seat.asLong());
            r.putBoolean("human",operator instanceof ServerPlayer);
            r.putBoolean("self",operator==p);
            r.putUUID("operator",operator.getUUID());
            boolean self=operator==p;
            boolean npc=!(operator instanceof ServerPlayer);
            boolean commander=p.getVehicle() instanceof CrewSeatEntity s && s.seatRole()==2;
            boolean delegate=commander && (npc || CrewAccess.grants.contains(new CrewAccess(car.id,p.getUUID(),operator.getUUID(),seat.asLong(),true)));
            r.putBoolean("panel",live && (self || delegate));
            CrewAccess cam=new CrewAccess(car.id,p.getUUID(),operator.getUUID(),seat.asLong(),false);
            r.putBoolean("held",self || CrewAccess.held.containsKey(cam));
            r.putBoolean("camera",live && (self || commander && (npc || CrewAccess.grants.contains(cam))));
        }
    }
}
