package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;

import static com.yourname.radaraddon.crew.CrewConsoleAction.NONE;

/** Queries and mutations always re-resolve the seat or the hull under the player's crosshair on the server. */
public final class CrewConsole {
    private CrewConsole() {}
    private static final Map<UUID,Integer> last = new HashMap<>(), mutations = new HashMap<>();
    private static final Map<UUID,Long> opened = new HashMap<>();
    static void tick(MinecraftServer s) {
        CrewAccess.tick(s);
        CrewModules.expire(s.getTickCount());
        if (s.getTickCount()%5==0) CrewLink.tick(s);
    }
    static void leave(UUID who) {
        last.remove(who); mutations.remove(who); opened.remove(who);
        CrewAccess.forget(a->a.involves(who));
    }
    static void clear() { last.clear(); mutations.clear(); opened.clear(); CrewAccess.forget(a->true); CrewLink.clear(); CrewModules.clear(); }
    static void detach(UUID id) { CrewLink.detach(id); CrewAccess.forget(a->a.car().equals(id)); }
    public static void open(ServerPlayer p) {
        handle(p,new CrewConsoleAction("open",0,NONE,NONE,0));
    }
    private static long focus(ServerPlayer p) {
        if (p.getVehicle() instanceof CrewSeatEntity seat && seat.seatPos()!=null)
            return VsPhysics.shipId(VsPhysics.shipAt(p.serverLevel(),seat.seatPos()));
        if (p.isPassenger()) return 0;
        Vec3 eye=p.getEyePosition();
        var hit=WorldShipRayClip.clip(p.level(),eye,eye.add(p.getLookAngle().scale(8)),0L);
        return hit==null || hit.miss() ? 0 : hit.shipId();
    }
    static void handle(ServerPlayer p, CrewConsoleAction q) {
        if (p==null || !p.isAlive() || p.isSpectator()) return;
        UUID who=p.getUUID();
        String op=q.action();
        int now=p.server.getTickCount();
        if ("release".equals(op)) {
            CrewAccess.held.keySet().removeIf(a -> a.guest().equals(who)); return;
        }
        if (!passiveRequest(op) && !"hold".equals(op) && Objects.equals(mutations.put(who,now),now)) return;
        if ("take".equals(op)) {
            long sid=focus(p);
            CrewVehicle v=CrewVehicleData.get(p.server).live.get(sid);
            if (v==null || !v.member(who) || !v.commissioned || !CrewDrive.request(p,sid))
                CrewFleet.message(p,"请在已编组的本车座位上接管");
            return;
        }
        if (last.getOrDefault(who,-1)==now && (passiveRequest(op) || "hold".equals(op))) return;
        last.put(who,now);
        ServerLevel l=p.serverLevel();
        boolean opening=op.equals("open"), passive=op.equals("ride");
        if (passive && !(p.getVehicle() instanceof CrewSeatEntity)) return;
        long id=focus(p);
        Object ship=VsPhysics.loadedShipById(l,id);
        if (id<=0 || ship==null || !opening && !passive && q.ship()!=id) {
            if (!passive) CrewFleet.message(p,"请在 8 格内对准本车车体");
            return;
        }
        CrewVehicleData data=CrewVehicleData.get(p.server);
        CrewVehicle v=data.live.get(id);
        if (opening) opened.put(who,id);
        if (!opening && !passive && !q.vehicle().equals(v==null ? NONE : v.id)) {
            CrewFleet.message(p,"车辆信息已变化，请重新打开"); return;
        }
        if ("claim".equals(op)) {
            if (v!=null || opened.getOrDefault(who,0L)!=id || !hasSeat(l,ship)) {
                CrewFleet.message(p,"请打开装有车组座椅的车辆管理页"); return;
            }
            v=data.claim(p.server,id,who);
            if (v==null) { CrewFleet.message(p,"本车已有船坞登记人"); return; }
            v.names.put(who,p.getScoreboardName());
            CrewModules.anchor(l,ship,v);
        } else if (!opening && !passive && !"refresh".equals(op)) {
            if (v==null || !action(p,q,v,ship)) { CrewFleet.message(p,"当前无权限，或岗位状态已变化"); return; }
            if ("hold".equals(op)) return;
            data.setDirty();
        }
        snapshot(p,id,ship,v,opening,passive);
    }

    private static boolean passiveRequest(String op) { return op.equals("ride") || op.equals("refresh"); }
    private static boolean hasSeat(ServerLevel l,Object ship) {
        boolean[] found={false};
        CrewShipScan.forEach(l,ship,be->{
            if (be instanceof CrewSeatBlockEntity && CrewBoarding.crewSeat(l,be.getBlockPos())
                    && VsPhysics.shipId(VsPhysics.shipAt(l,be.getBlockPos()))==VsPhysics.shipId(ship)) found[0]=true;
        });
        return found[0];
    }
    private static boolean action(ServerPlayer p,CrewConsoleAction q,CrewVehicle v,Object ship) {
        ServerLevel l=p.serverLevel();
        UUID who=p.getUUID(), target=q.target();
        BlockPos pos=BlockPos.of(q.cell());
        Entity entity=l.getEntity(target);
        boolean manager=v.manages(who), owner=v.owner.equals(who);
        switch (q.action()) {
            case "accept": return v.accept(who);
            case "navGroup":
                if (!manager) return false;
                v.options.put("group/nav",(v.options.getOrDefault("group/nav",0)+1)%4);
                return true;
            case "ridePolicy": if (!owner) return false; v.rides=!v.rides; return true;
            case "invite": {
                ServerPlayer player=p.server.getPlayerList().getPlayer(target);
                if (player==null || !v.invite(who,target)) return false;
                v.names.put(target,player.getScoreboardName());
                CrewFleet.message(player,"收到车辆 #"+q.ship()+" 邀请，对准车体打开管理页加入");
                return true;
            }
            case "rank": return v.rank(who,target);
            case "remove": {
                if (!v.remove(who,target)) return false;
                if (entity instanceof ServerPlayer sp && sp.getVehicle() instanceof CrewSeatEntity s
                        && s.seatPos()!=null && CrewFleet.at(l,s.seatPos())==v) sp.stopRiding();
                CrewAccess.forget(a->a.car().equals(v.id) && a.involves(target));
                return true;
            }
            case "enlist": {
                if (!(entity instanceof CrewMember npc)) return false;
                Vec3 at=CrewSeats.worldPos(npc);
                var box=VsPhysics.worldBounds(ship);
                return box!=null && at!=null && box.distanceToSqr(at)<32*32 && CrewFleet.confirm(l,v,p,npc);
            }
            case "retire": {
                if (!manager && !who.equals(v.recruits.get(target))) return false;
                if (entity instanceof CrewMember npc && v.recruits.containsKey(target)) {
                    if (npc.getVehicle() instanceof CrewSeatEntity seat && !CrewSeats.standOne(l,seat,npc)) return false;
                    CrewBoarding.end(l,npc,null);
                }
                return v.release(who,target);
            }
            case "join","remember","unlink": {
                CrewVehicle peer=CrewVehicleData.get(p.server).live.get(q.cell());
                return peer!=null && peer.id.equals(target) && CrewLink.vote(l,q.ship(),q.cell(),who,q.action().equals("remember"),q.action().equals("unlink"));
            }
        }
        if (l.isOutsideBuildHeight(pos) || !l.hasChunkAt(pos) || CrewFleet.at(l,pos)!=v) return false;
        if ("group".equals(q.action()) || "script".equals(q.action())) {
            BlockEntity be=com.yourname.radaraddon.world.ExistingBlockEntities.get(l,pos);
            if (!manager || be==null || be instanceof CrewSeatBlockEntity || CrewModules.kind(be)==null) return false;
            String key=q.action()+"/"+componentKey(l,ship,be);
            v.options.put(key,(v.options.getOrDefault(key,0)+1)%("group".equals(q.action())?4:2));
            CrewModules.invalidate(v);
            return true;
        }
        if (CrewSeats.seatBe(l,pos)==null) return false;
        Entity occupant=CrewFleet.occupant(l,pos);
        switch (q.action()) {
            case "sit": {
                CrewSeats.playerUse(l,pos,p);
                return true;
            }
            case "usage": {
                if (!manager || CrewBoarding.role(l,pos)!=CrewSeatAssign.ROLE_OTHER) return false;
                v.options.put(CrewFleet.usageKey(l,pos),(CrewFleet.usage(l,pos,v)+1)%3); return true;
            }
            case "assign": {
                if (!manager || !(entity instanceof CrewMember m) || m.owner()==null || !m.owner().equals(v.recruits.get(target))
                        || occupant!=null || CrewOrders.has(target) || CrewFleet.usage(l,pos,v)==1) return false;
                Vec3 point=CrewSeats.worldPos(m);
                var box=VsPhysics.worldBounds(ship);
                if (point==null || box==null || box.distanceToSqr(point)>=16*16 || !CrewFleet.move(l,m,pos)) return false;
                v.stoodDown.remove(target);
                return true;
            }
            case "request","requestPanel","hold": {
                if (!(occupant instanceof ServerPlayer player) || player==p) return false;
                CrewAccess a=new CrewAccess(v.id,who,player.getUUID(),q.cell(),q.action().equals("requestPanel"));
                return q.action().equals("hold") ? a.hold(p) : a.ask(p);
            }
            case "grant","grantPanel","revoke","revokePanel": {
                CrewAccess a=new CrewAccess(v.id,target,who,q.cell(),q.action().endsWith("Panel"));
                return a.reply(p,q.action().startsWith("grant"));
            }
            default: return false;
        }
    }
    static String componentKey(ServerLevel l,Object ship,BlockEntity be) {
        var a=VsPhysics.localBounds(ship);
        BlockPos p=be.getBlockPos();
        if (a!=null) {
            CrewVehicle v=CrewVehicleData.get(l.getServer()).live.get(VsPhysics.shipId(ship));
            BlockPos anchor=v==null ? null : CrewModules.anchor(l,ship,v);
            if (anchor==null) anchor=BlockPos.containing(a.minX,a.minY,a.minZ);
            p=p.subtract(anchor);
        }
        return BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock())+"/"+p.asLong();
    }
    static CompoundTag row(ListTag rows, String kind, String name, UUID id) {
        CompoundTag t=new CompoundTag(); t.putString("kind",kind);
        t.putString("name",name.substring(0,Math.min(60,name.length())));
        t.putUUID("id",id); rows.add(t); return t;
    }
    static String label(CrewVehicle v,UUID id) { return v.names.getOrDefault(id,id.toString().substring(0,8)); }
    private static void snapshot(ServerPlayer p,long id,Object ship,CrewVehicle v,boolean opening,boolean passive) {
        ServerLevel l=p.serverLevel();
        UUID who=p.getUUID();
        CompoundTag t=new CompoundTag();
        t.putLong("ship",id); t.putUUID("vehicle",v==null?NONE:v.id);
        t.putBoolean("open",opening); t.putBoolean("ride",passive);
        t.putBoolean("aboard",p.getVehicle() instanceof CrewSeatEntity);
        t.putBoolean("driver",who.equals(CrewDrive.controller(id)));
        t.putBoolean("commander",p.getVehicle() instanceof CrewSeatEntity s && s.seatRole()==CrewSeatAssign.ROLE_COMMANDER);
        boolean member=v!=null && v.member(who), manager=v!=null && v.manages(who);
        t.putBoolean("member",member); t.putBoolean("manage",manager);
        ListTag rows=new ListTag();
        if (v!=null) {
            t.putBoolean("owner",who.equals(v.owner)); t.putBoolean("invited",v.invited.contains(who));
            t.putBoolean("ready",v.commissioned); t.putBoolean("rides",v.rides);
            t.putString("holder",label(v,v.owner));
            if (member) {
                t.putInt("speed",(int)Math.round(3.6*VsPhysics.linearVelocity(ship).horizontalDistance()));
                CrewModules.navigation(p,ship,v,row(rows,"part","位置与行进方向",NONE));
            }
            if (!passive && member) {
                row(rows,"owner",label(v,v.owner),v.owner);
                for (UUID u:v.members) row(rows,v.officers.contains(u)?"officer":"member",label(v,u),u);
                if (manager) {
                    for (UUID u:v.invited) row(rows,"invited",label(v,u),u);
                    for (ServerPlayer player:p.server.getPlayerList().getPlayers())
                        if (!v.member(player.getUUID()) && !v.invited.contains(player.getUUID())) row(rows,"player",player.getScoreboardName(),player.getUUID());
                }
                for (UUID u:v.recruits.keySet()) row(rows,"npc",label(v,u),u).putBoolean("recruiter",who.equals(v.recruits.get(u)));
                var box=VsPhysics.worldBounds(ship);
                if (box!=null) for (CrewMember m:l.getEntitiesOfClass(CrewMember.class,box.inflate(32),m -> who.equals(m.owner()) && !v.recruits.containsKey(m.getUUID())))
                    row(rows,"enlist",m.getDisplayName().getString(),m.getUUID());
                for (CrewSeatEntity seat:CrewSeatTicker.snapshot()) if (seat.level()==l && seat.seatPos()!=null
                        && seat.getFirstPassenger() instanceof CrewMember m && who.equals(m.owner()) && !v.recruits.containsKey(m.getUUID())
                        && CrewFleet.at(l,seat.seatPos())==v) row(rows,"enlist",m.getDisplayName().getString(),m.getUUID());
                for (var a:CrewAccess.requests) if (a.host().equals(who) && a.car().equals(v.id))
                    row(rows,a.panel()?"grantPanel":"grant",label(v,a.guest()),a.guest()).putLong("pos",a.cell());
                for (var a:CrewAccess.grants) if (a.host().equals(who) && a.car().equals(v.id))
                    row(rows,a.panel()?"revokePanel":"revoke",label(v,a.guest()),a.guest()).putLong("pos",a.cell());
            }
        }
        Set<Long> candidates=new LinkedHashSet<>();
        var scope=member ? CrewLink.scope(l,id,v,candidates) : Map.of(id,ship);
        if (!passive && manager) for (long peer:candidates) {
            CrewVehicle other=CrewVehicleData.get(p.server).live.get(peer);
            if (other==null) continue;
            var r=row(rows,"link","#"+peer+"  "+label(other,other.owner),other.id);
            r.putLong("pos",peer); r.putBoolean("joined",CrewLink.joined(v,other));
            r.putBoolean("remember",v.paired.contains(other.id)); r.putBoolean("pending",CrewLink.pending(v,other));
        }
        for (var e:scope.entrySet()) {
            if (passive && !member) break;
            long part=e.getKey();
            Object hull=e.getValue();
            boolean remote=part!=id;
            if (!passive) row(rows,"hull","结构 #"+part,NONE).putLong("part",part);
            CrewShipScan.forEach(l,hull,be->{
                if (be.isRemoved() || rows.size()>=1024 || VsPhysics.shipId(VsPhysics.shipAt(l,be.getBlockPos()))!=part) return;
                BlockPos pos=be.getBlockPos();
                if (be instanceof CrewSeatBlockEntity seat) {
                    int role=CrewBoarding.role(l,pos);
                    Entity rider=CrewFleet.occupant(l,pos);
                    if (v!=null && !member && role!=3) return;
                    var r=row(rows,"seat",rider==null?"空缺":rider.getDisplayName().getString(),rider==null?NONE:rider.getUUID());
                    r.putLong("part",part); r.putLong("pos",pos.asLong()); r.putInt("role",role);
                    r.putBoolean("remote",remote); r.putBoolean("self",rider==p);
                    if (!remote) r.putString("slot","seat/"+seat.seatId());
                    r.putInt("usage",CrewFleet.usage(l,pos,v));
                    r.putBoolean("reserved",CrewFleet.reserved(l,pos,who));
                    boolean valid=member && rider!=null && rider.isAlive() && CrewFleet.qualified(l,pos,rider);
                    r.putBoolean("live",valid);
                    r.putLong("post",pos.asLong());
                    if (valid && rider instanceof ServerPlayer player) {
                        CrewAccess cam=new CrewAccess(v.id,who,player.getUUID(),pos.asLong(),false);
                        r.putBoolean("human",true);
                        r.putBoolean("held",player==p || CrewAccess.held.containsKey(cam));
                        r.putBoolean("camera",player==p || CrewAccess.grants.contains(cam));
                        r.putBoolean("panel",player==p || CrewAccess.grants.contains(new CrewAccess(v.id,who,player.getUUID(),pos.asLong(),true)));
                        r.putFloat("yaw",player.getYRot()); r.putFloat("pitch",player.getXRot());
                    } else if (valid) { r.putBoolean("camera",true); r.putBoolean("panel",true); }
                } else if (member && (!passive || CrewModules.kind(be)!=null && !CrewModules.kind(be).equals("drive"))) {
                    var block=be.getBlockState().getBlock();
                    var r=row(rows,"part",BuiltInRegistries.BLOCK.getKey(block).getPath(),NONE);
                    r.putLong("part",part); r.putLong("pos",pos.asLong()); r.putBoolean("remote",remote);
                    if (!remote || CrewVehicleData.get(p.server).live.get(part)==null) {
                        var key=componentKey(l,hull,be);
                        r.putInt("group",v.options.getOrDefault("group/"+key,0));
                        r.putBoolean("script",v.options.getOrDefault("script/"+key,0)==0);
                        CrewModules.describe(p,hull,v,be,r);
                    }
                }
            });
        }
        t.put("rows",rows);
        CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new CrewConsoleState(t));
    }
}
