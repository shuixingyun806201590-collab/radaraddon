package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.para.ParaBoarding;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.*;
import java.util.*;

final class CrewFleet {
    private CrewFleet() {}
    private static final Map<UUID,Long> FOLLOWING = new HashMap<>();
    private static final Set<UUID> HITCHED = new HashSet<>();

    static CrewVehicle at(ServerLevel l, BlockPos p) {
        long id = VsPhysics.shipId(VsPhysics.shipAt(l,p));
        return id <= 0 ? null : CrewVehicleData.get(l.getServer()).live.get(id);
    }
    static boolean qualified(ServerLevel l, BlockPos pos, Entity rider) {
        CrewVehicle v = at(l,pos);
        if (v == null) return true;
        return rider instanceof Player ? v.commissioned && v.member(rider.getUUID()) :
                rider instanceof CrewMember m && m.owner() != null && m.owner().equals(v.recruits.get(m.getUUID()));
    }
    static void message(ServerPlayer p, String text) { p.displayClientMessage(Component.literal(text),true); }
    static Entity occupant(ServerLevel level, BlockPos pos) {
        CrewSeatEntity se = CrewSeats.seatEntityAt(level,pos);
        return se == null ? null : se.getFirstPassenger();
    }
    static boolean confirm(ServerLevel l, CrewVehicle v, ServerPlayer p, CrewMember npc) {
        UUID who = npc.getUUID();
        if (p == null || npc.owner() == null || !npc.isAlive() || !v.member(p.getUUID())) return false;
        if (npc.owner().equals(v.recruits.get(who))) return v.manages(p.getUUID()) || p.getUUID().equals(npc.owner());
        CrewVehicleData data = CrewVehicleData.get(l.getServer());
        for (CrewVehicle other : data.live.values()) if (other.recruits.containsKey(who)) return false;
        for (CrewVehicle other : data.stored.values()) if (other.recruits.containsKey(who)) return false;
        if (!v.enlist(p.getUUID(),who,npc.owner())) return false;
        v.names.put(who,npc.getDisplayName().getString());
        data.setDirty();
        return true;
    }
    static boolean allied(ServerLevel l, UUID a, UUID b) {
        if (a.equals(b)) return true;
        var players = l.getServer().getPlayerList();
        ServerPlayer x = players.getPlayer(a), y = players.getPlayer(b);
        return x != null && y != null && x.isAlliedTo(y);
    }
    static String usageKey(ServerLevel l, BlockPos p) {
        var seat=CrewSeats.seatBe(l,p);
        Object ship=VsPhysics.shipAt(l,p);
        return "seat/" + (ship!=null && seat!=null ? CrewConsole.componentKey(l,ship,seat) : CrewSeats.seatIdAt(l,p));
    }
    static int usage(ServerLevel l, BlockPos p, CrewVehicle v) {
        return v == null ? 0 : v.options.getOrDefault(usageKey(l,p),0);
    }
    static boolean reserved(ServerLevel l, BlockPos p, UUID who) {
        CrewSeatBlockEntity be = CrewSeats.seatBe(l,p);
        return be == null || be.reservedBy() != null && !be.reservedBy().equals(who) && be.reservedUntil() > l.getGameTime();
    }
    static BlockPos spare(ServerLevel l, Object ship, CrewVehicle v, UUID who) {
        BlockPos fallback = null;
        for (BlockPos pos : ParaBoarding.troopSeats(l,ship)) {
            if (VsPhysics.shipId(VsPhysics.shipAt(l,pos)) != VsPhysics.shipId(ship) || !ParaBoarding.seatFree(l,pos,l.getGameTime(),who)) continue;
            int use = usage(l,pos,v);
            if (use == 2) return pos;
            if (use == 0) fallback = pos;
        }
        return fallback;
    }
    static boolean move(ServerLevel level, LivingEntity rider, BlockPos dest) {
        if (!rider.isAlive() || rider.level()!=level || !level.hasChunkAt(dest)
                || reserved(level,dest,rider.getUUID()) || occupant(level,dest)!=null) return false;
        if (rider.isPassenger() && !(rider.getVehicle() instanceof CrewSeatEntity)) return false;
        BlockPos old = rider.getVehicle() instanceof CrewSeatEntity s ? s.seatPos() : null;
        boolean was = CrewSeats.releasing;
        CrewSeats.releasing = true;
        try {
            if (CrewSeats.sit(level,dest,rider)) {
                FOLLOWING.remove(rider.getUUID());
                HITCHED.remove(rider.getUUID());
                return true;
            }
            if (old != null && !rider.isPassenger()) CrewSeats.sit(level,old,rider);
            return false;
        } finally { CrewSeats.releasing = was; }
    }
    static boolean useSeat(ServerLevel l, BlockPos pos, ServerPlayer p, Entity occupant) {
        CrewVehicle v = at(l,pos);
        if (v == null) return false; // legacy unregistered builds keep their boarding flow
        UUID id = p.getUUID();
        boolean formal = CrewBoarding.role(l,pos) != CrewSeatAssign.ROLE_OTHER;
        if (reserved(l,pos,id)) { message(p,"座位已预留"); return true; }
        if (!v.member(id) && (formal || occupant != null || (!allied(l,id,v.owner) && !com.yourname.radaraddon.compat.taov.TaovAllyIff.isFriendlyPlayer(l,VsPhysics.shipId(VsPhysics.shipAt(l,pos)),p)) || usage(l,pos,v)==2)) {
            message(p,"请先加入本车车组"); return true;
        }
        if (formal && !v.commissioned) { message(p,"先在车辆管理中编入 NPC 车组"); return true; }
        if (occupant == p) return true;
        CrewMember replaced = null;
        if (occupant != null) {
            if (!(occupant instanceof CrewMember m) || !qualified(l,pos,m) || !v.member(id)) {
                message(p,"座位已占用"); return true;
            }
            BlockPos spare = spare(l,VsPhysics.shipAt(l,pos),v,m.getUUID());
            if (spare == null || !move(l,m,spare)) {
                if (!(m.getVehicle() instanceof CrewSeatEntity s) || !CrewSeats.standOne(l,s,m)) {
                    message(p,"没有空座或安全下车位置"); return true;
                }
                m.setHold(null,CrewCommandRules.ORDER_FOLLOW);
            }
            replaced = m;
        }
        if (!move(l,p,pos)) {
            if (replaced != null) move(l,replaced,pos);
            message(p,"换座失败，原座位已保留");
        }
        return true;
    }
    static boolean followingVehicle(UUID who) { return FOLLOWING.containsKey(who); }
    static void leave(UUID id) { CrewDrive.leave(id); CrewConsole.leave(id); }
    static void detach(UUID id) { CrewConsole.detach(id); }
    static void clear() { FOLLOWING.clear(); HITCHED.clear(); CrewConsole.clear(); }

    static void tick(MinecraftServer server) {
        CrewConsole.tick(server);
        if (server.getTickCount()%10!=0) return;
        CrewVehicleData data = CrewVehicleData.get(server);
        if (data.live.isEmpty()) { FOLLOWING.clear(); HITCHED.clear(); return; }
        Set<Long> seen = new HashSet<>();
        Set<UUID> active = new HashSet<>();
        for (CrewSeatEntity seat : CrewSeatTicker.snapshot()) {
            if (!(seat.level() instanceof ServerLevel l) || seat.seatPos()==null || seat.isRemoved() || seat.getPassengers().isEmpty()) continue;
            Object ship = VsPhysics.shipAt(l,seat.seatPos());
            long id = VsPhysics.shipId(ship);
            CrewVehicle v = data.live.get(id);
            if (v!=null && !v.recruits.isEmpty() && seen.add(id)) service(l,ship,v,active);
        }
        // An empty vehicle may still have an unseated reserve nearby.
        for (var entry : data.live.entrySet()) {
            if (seen.contains(entry.getKey()) || entry.getValue().recruits.isEmpty()) continue;
            for (ServerLevel l : server.getAllLevels()) {
                Object ship = VsPhysics.loadedShipById(l,entry.getKey());
                if (ship!=null) { service(l,ship,entry.getValue(),active); break; }
            }
        }
        FOLLOWING.keySet().retainAll(active);
        HITCHED.retainAll(active);
    }

    private static void service(ServerLevel l, Object ship, CrewVehicle v, Set<UUID> active) {
        List<CrewMember> reserve = new ArrayList<>(), outside = new ArrayList<>();
        for (UUID key : v.recruits.keySet()) {
            if (v.stoodDown.contains(key) || !(l.getEntity(key) instanceof CrewMember m) || !m.isAlive() || CrewOrders.has(key)
                    || m.owner()==null || !m.owner().equals(v.recruits.get(key))) continue;
            if (m.getVehicle() instanceof CrewSeatEntity s && s.seatPos()!=null) {
                if (CrewBoarding.role(l,s.seatPos()) != CrewSeatAssign.ROLE_OTHER) continue;
                if (at(l,s.seatPos()) == v) reserve.add(m); else outside.add(m);
            } else if (!m.isPassenger() && m.holdAt()==null) outside.add(m);
        }
        if (reserve.isEmpty() && outside.isEmpty()) return;
        AABB box = VsPhysics.worldBounds(ship);
        if (box == null) return;
        List<BlockPos> empty = new ArrayList<>();
        CrewShipScan.forEach(l,ship,be -> {
            BlockPos p = be.getBlockPos();
            if (be instanceof CrewSeatBlockEntity && CrewBoarding.crewSeat(l,p) && at(l,p)==v
                    && ParaBoarding.seatFree(l,p,l.getGameTime(),null)) empty.add(p.immutable());
        });
        empty.sort(Comparator.comparingInt(p -> CrewDriveRules.controlRank(CrewBoarding.role(l,p))));
        for (CrewMember m : reserve) if (!empty.isEmpty() && move(l,m,empty.get(0))) empty.remove(0);
        for (CrewMember m : outside) {
            UUID key=m.getUUID();
            Vec3 from=CrewSeats.worldPos(m);
            if (from==null) continue;
            active.add(key);
            double d2=box.distanceToSqr(from);
            if (d2<16 && !empty.isEmpty() && move(l,m,empty.get(0))) { empty.remove(0); continue; }
            if (d2<16 && !m.isPassenger()) {
                BlockPos extra=spare(l,ship,v,key);
                if (extra!=null && move(l,m,extra)) continue;
            }
            if (d2<36) { FOLLOWING.put(key,l.getGameTime()); continue; }
            Vec3 goal=box.getCenter();
            if (!m.isPassenger()) m.getNavigation().moveTo(goal.x,box.minY,goal.z,1.25);
            if (d2<24*24) { FOLLOWING.put(key,l.getGameTime()); continue; }
            long now=l.getGameTime();
            if (now-FOLLOWING.computeIfAbsent(key,k->now)<40) continue;
            if (!m.isPassenger() && HITCHED.add(key) && hitch(l,v,m,from)) { FOLLOWING.put(key,now); continue; }
            if (d2<48*48) continue;
            double[][] points = CrewApproach.candidates(new double[]{box.minX,box.minY,box.minZ},new double[]{box.maxX,box.maxY,box.maxZ});
            if (points==null) continue;
            for (double[] xy : points) {
                Vec3 safe=CrewSeats.stand(l,xy[0],box.minY,xy[1]);
                if (safe==null || box.inflate(0.4).contains(safe)) continue;
                if (m.getVehicle() instanceof CrewSeatEntity seat && !CrewSeats.standOne(l,seat,m)) break;
                m.teleportTo(safe.x,safe.y,safe.z);
                CrewSeats.watchLanding(m,"reserve return");
                FOLLOWING.remove(key);
                break;
            }
        }
    }
    private static boolean hitch(ServerLevel l,CrewVehicle original,CrewMember m,Vec3 point) {
        for (var entry : CrewVehicleData.get(l.getServer()).live.entrySet()) {
            CrewVehicle host=entry.getValue();
            if (host==original || !host.rides || !allied(l,host.owner,original.owner)) continue;
            Object ship=VsPhysics.loadedShipById(l,entry.getKey());
            AABB bounds=VsPhysics.worldBounds(ship);
            if (bounds==null || bounds.distanceToSqr(point)>64) continue;
            BlockPos p=spare(l,ship,host,m.getUUID());
            if (p!=null && move(l,m,p)) { HITCHED.add(m.getUUID()); return true; }
        }
        return false;
    }
}
