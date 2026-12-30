package com.yourname.radaraddon.eventplatform.air;

import com.yourname.radaraddon.block.entity.AiCiwsBlockEntity;
import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.eventveh.EventFleet;
import com.yourname.radaraddon.fleet.FleetLauncherBlockEntity;
import com.yourname.radaraddon.fleet.FleetPartBlockEntity;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Station configuration survives rounds. Live tracks, code locks and flights do not. */
public final class EventAir {
    private static final List<AirNode> NODES = new ArrayList<>();
    private static final Map<ResourceKey<Level>,Map<BlockPos,AirNode>> ACTIVE = new HashMap<>();
    private static Map<BlockPos,Set<String>> handGuns=Map.of();
    private static final Map<Long,Integer> CODES = new ConcurrentHashMap<>();
    private static final Set<UUID> AUDIENCE = new HashSet<>();
    private static volatile MinecraftServer server;
    private static boolean running;
    private static final Map<String,Long> NEXT = new HashMap<>();
    // A respawn can reuse both player UUID and entity id. Never carry a lock into another life.
    private static final Map<UUID,UUID> LIVES = new HashMap<>();
    static UUID life(UUID id) { return LIVES.computeIfAbsent(id,k->UUID.randomUUID()); }
    static void forget(UUID id) { LIVES.remove(id); }

    static boolean available(String side,long now) { return now>=NEXT.getOrDefault(side,0L); }
    static void reserve(String side,long now) { NEXT.put(side,now+AirCycle.STAGGER); }

    private EventAir() {}

    public static int speedLimit(MinecraftServer srv, UUID user) {
        if (srv == null || !EventPlatform.active(srv)) return 1000;
        return AirRules.speedLimit(true,EventPlatform.team(srv,user), EventPlatform.data(srv).maxSpeed);
    }

    public static int lockedCode(ServerLevel level, long id) {
        if (id <= 0 || level == null || server == null || level.getServer() != server || CODES.isEmpty()) return 0;
        return CODES.getOrDefault(id,0);
    }

    public static void bind(ServerLevel level, long id, String side) {
        if (!VsPhysics.isLiveLevel(level) || id <= 0 || AirRules.code(side) == 0) return;
        var srv = level.getServer();
        if (!EventPlatform.active(srv)) return;
        load(srv);
        CODES.put(id,AirRules.code(side));
        AirIff.install(level,id,AirRules.code(side));
    }

    private static void load(MinecraftServer srv) {
        if (server == srv) return;
        clear(server);
        server = srv;
        var rows = EventPlatform.data(srv).air.getList("nodes",Tag.TAG_COMPOUND);
        for (int i=0; i<rows.size() && i<AirRules.MAX_NODES; ++i) {
            CompoundTag row = rows.getCompound(i);
            if (AirRules.code(row.getString("team")) == 0 || row.getString("id").isBlank()) continue;
            NODES.add(new AirNode(row));
        }
        handGuns=gunIndex(NODES);
    }

    static void save(MinecraftServer srv) {
        ListTag rows = new ListTag();
        for (var node : NODES) rows.add(node.write());
        var data = EventPlatform.data(srv);
        data.air.put("nodes",rows);
        data.setDirty();
    }

    public static void action(ServerPlayer player, String op, CompoundTag input) {
        if (!player.hasPermissions(2)) return;
        ServerLevel level = player.serverLevel();
        var srv = level.getServer();
        load(srv);
        if ("air_unbind".equals(op)) {
            EventPlatform.notice(player,remove(srv,input.getString("id"))?"已解除防空节点":"节点已失效，请刷新");
            EventPlatform.refresh(player);
            return;
        }
        boolean place="air_place".equals(op);
        if (!place && !"air_bind".equals(op)) return;
        String side = input.getString("team");
        if (AirRules.code(side)==0 || NODES.size()>=AirRules.MAX_NODES) {
            EventPlatform.notice(player,"请选择阵营，防空节点上限为 32 处");
            return;
        }
        if (!VsPhysics.isLiveLevel(level) || !(player.pick(32,1,false) instanceof BlockHitResult hit)
                || hit.getType()!=HitResult.Type.BLOCK) {
            EventPlatform.notice(player,"请在 32 格内对准"+(place?"地面":"防空设备"));
            return;
        }
        if (place) {
            String kind=input.getString("kind");
            if (!kind.equals("long") && !kind.equals("close")) return;
            if (hit.getDirection()!=Direction.UP || VsPhysics.shipAt(level,hit.getBlockPos())!=null) {
                EventPlatform.notice(player,"请瞄准固定地面的上表面");
                return;
            }
            BlockPos start=hit.getBlockPos().above();
            boolean close=kind.equals("close");
            Direction facing=player.getDirection();
            for (int sign:new int[]{1,-1}) {
                BlockPos radar=close?start:start.relative(facing.getClockWise(),sign*8);
                if (registered(level,start)!=null || registered(level,radar)!=null) continue;
                var site=new AirNode(level,start,side,close,facing,radar);
                if (!AirSite.build(level,site,player)) continue;
                NODES.add(site);
                changed(player,"已部署"+(close?"近防":"远防")+"节点 "+site.id);
                return;
            }
            EventPlatform.notice(player,"请确认本方基地内地面平整、净空足够，远防需在侧方八格留出雷达位置");
            return;
        }
        BlockPos pos = root(level,hit.getBlockPos());
        var be = ExistingBlockEntities.get(level,pos);
        boolean close = be instanceof AiCiwsBlockEntity;
        if (!close && (!(be instanceof FleetLauncherBlockEntity rack) || !AirNode.supported(rack) || rack.busy())) {
            EventPlatform.notice(player,"请对准空闲的四联装远程防空架或自动近防炮");
            return;
        }
        var base = EventPlatform.base(srv,side);
        if (!base.contains(level, Vec3.atCenterOf(pos)) || VsPhysics.shipAt(level,pos)!=null
                || com.yourname.radaraddon.campaign.CampaignProtection.locked(level,pos)) {
            EventPlatform.notice(player,"仅可绑定本方基地内独立放置的地面设备");
            return;
        }
        if (registered(level,pos)!=null) {
            EventPlatform.notice(player,"节点已经绑定，请先解除旧阵营");
            return;
        }
        NODES.add(new AirNode(level,pos,side,close));
        if (close) handGuns=gunIndex(NODES);
        changed(player,close?"已绑定近防炮":"已绑定四联装远防");
    }

    /** Called only by the director's permission-checked actions and command. */
    public static boolean remove(MinecraftServer srv,String id) {
        load(srv);
        for (var it=NODES.iterator();it.hasNext();) {
            var n=it.next();
            if (!n.id.equals(id) || n.cycle.retired) continue;
            n.cycle.retired=true;
            n.restore(srv);
            if (!n.managed || erase(srv,n)) it.remove();
            if (!n.managed && n.close) handGuns=gunIndex(NODES);
            save(srv);
            if (running) index(srv);
            return true;
        }
        return false;
    }

    private static boolean erase(MinecraftServer srv,AirNode n) {
        for (var level:srv.getAllLevels()) if (n.at(level,n.pos)) return AirSite.erase(level,n);
        return false;
    }

    static AirNode registered(ServerLevel level,BlockPos pos) {
        if (!VsPhysics.isLiveLevel(level)) return null;
        load(level.getServer());
        if (NODES.isEmpty()) return null;
        var location=root(level,pos);
        for (var n:NODES) if (n.at(level,n.pos) && (n.pos.equals(location) || n.radar.equals(location))) return n;
        return null;
    }

    private static void changed(ServerPlayer player,String msg) {
        var srv = player.serverLevel().getServer();
        save(srv);
        if (EventPlatform.active(srv)) index(srv);
        EventPlatform.notice(player,msg);
        EventPlatform.refresh(player);
    }

    public static void view(ServerPlayer player, CompoundTag out) {
        if (!player.hasPermissions(2)) return;
        var srv=player.serverLevel().getServer();
        load(srv);
        ListTag rows=new ListTag();
        for (var node:NODES) if (!node.cycle.retired) rows.add(node.view(srv));
        out.put("nodes",rows);
    }

    private static BlockPos root(ServerLevel level,BlockPos pos) {
        return ExistingBlockEntities.get(level,pos) instanceof FleetPartBlockEntity part ? part.root() : pos;
    }

    public static AirNode node(ServerLevel level,BlockPos pos) {
        if (!running || server != level.getServer()) return null;
        var map=ACTIVE.get(level.dimension());
        var n=map==null ? null : map.get(pos);
        return n!=null && n.managed && !AirSite.tagged(ExistingBlockEntities.get(level,pos),n.id) ? null : n;
    }

    /** A hand-bound gun belongs to the event between rounds, even without a live target index. */
    public static boolean boundGun(ServerLevel level,BlockPos pos) {
        if (server!=level.getServer()) {
            if (!VsPhysics.isLiveLevel(level)) return false;
            load(level.getServer());
        }
        if (handGuns.isEmpty()) return false;
        var dimensions=handGuns.get(pos);
        return dimensions!=null && dimensions.contains(level.dimension().location().toString());
    }

    static Map<BlockPos,Set<String>> gunIndex(List<AirNode> nodes) {
        var index=new HashMap<BlockPos,Set<String>>();
        for (var n:nodes) if (n.close && !n.managed && !n.cycle.retired)
            index.computeIfAbsent(n.pos,k->new HashSet<>()).add(n.dim);
        return index;
    }

    static boolean hasNodes(ServerLevel level) {
        return server==level.getServer() && !NODES.isEmpty();
    }

    public static boolean protectedNode(ServerLevel level,BlockPos pos) {
        if (!VsPhysics.isLiveLevel(level)) return false;
        var n=registered(level,pos);
        if (n==null) return false;
        return n.managed ? AirSite.tagged(ExistingBlockEntities.get(level,root(level,pos)),n.id) : node(level,n.pos)==n;
    }

    public static boolean release(ServerLevel level,BlockPos pos,Projectile round,Vec3 origin,Vec3 direction) {
        var node = node(level,pos);
        return node!=null && node.release(level,round,origin,direction);
    }

    private static void index(MinecraftServer srv) {
        ACTIVE.clear();
        for (var node:NODES) {
            if (node.cycle.retired) continue;
            var base=EventPlatform.base(srv,node.side);
            ServerLevel level=base.level(srv);
            if (level!=null && node.at(level,node.pos) && base.contains(level,Vec3.atCenterOf(node.pos))) {
                ACTIVE.computeIfAbsent(level.dimension(), k->new HashMap<>()).put(node.pos,node);
            } else node.restore(srv);
        }
    }

    public static void tick(MinecraftServer srv) {
        load(srv);
        boolean active=EventPlatform.active(srv);
        if (!NODES.isEmpty() && srv.getTickCount()%5==0) {
            boolean changed=false;
            for (var it=NODES.iterator();it.hasNext();) {
                var n=it.next();
                if (!n.managed) continue;
                if (n.cycle.retired) {
                    if (erase(srv,n)) {it.remove();changed=true;}
                    continue;
                }
                for (var level:srv.getAllLevels()) if (n.at(level,n.pos)) {
                    boolean enabled=active && EventPlatform.base(srv,n.side).contains(level,n.center);
                    changed|=n.maintain(level,enabled);
                }
            }
            if (changed) save(srv);
        }
        if (!active) {
            if (running) finish(srv);
            return;
        }
        int now=srv.getTickCount();
        boolean update=!running || now%AirRules.REFRESH==0;
        if (update) index(srv);
        running=true;
        if (update) {
            var ships=EventFleet.ships(srv);
            CODES.keySet().removeIf(id->!ships.containsKey(id));
            for (var entry:ships.entrySet()) {
                String side=EventPlatform.team(srv,entry.getValue());
                long id=entry.getKey();
                if (AirRules.code(side)==0) CODES.remove(id);
                else if (CODES.getOrDefault(id,0)!=AirRules.code(side)) {
                    for (var dimension:srv.getAllLevels()) if (VsPhysics.loadedShipById(dimension,id)!=null) {
                        bind(dimension,id,side);
                        break;
                    }
                }
            }
        }
        for (var level:srv.getAllLevels()) {
            var live=ACTIVE.get(level.dimension());
            if (live!=null) for (var node:live.values()) node.tick(level,update);
            if (update) publish(level,live);
        }
        if (update) AUDIENCE.removeIf(id->srv.getPlayerList().getPlayer(id)==null);
    }

    private static void publish(ServerLevel level, Map<BlockPos,AirNode> live) {
        var srv=level.getServer();
        ListTag red=new ListTag(), blue=new ListTag(), nodes=new ListTag();
        if (live!=null) for (var node:live.values()) {
            if (!node.managed && !node.ready(level)) continue;
            var mark=node.marker(level.getGameTime());
            if (node.managed && !node.ready(level) && node.cycle.repair==0) mark.putString("state","SILENT");
            nodes.add(mark);
        }
        for (var pilot:level.players()) {
            String side=EventPlatform.team(pilot);
            if (AirRules.code(side)==0) continue;
            var rows="red".equals(side)?red:blue;
            if (rows.size()>=AirRules.MAX_CONTACTS) continue;
            long id=EventFleet.primary(srv,pilot.getUUID());
            if (id<=0 || lockedCode(level,id)!=AirRules.code(side)) continue;
            Object ship=VsPhysics.loadedShipById(level,id);
            Vec3 p=ship==null?null:VsPhysics.worldPos(ship);
            if (p==null || !Double.isFinite(p.lengthSqr()) || !CraftSessions.active(pilot)
                    || VsPhysics.shipId(VsPhysics.seatedShip(pilot))!=id) continue;
            var nose=CraftSessions.cannonHeading(pilot,ship);
            var v=nose!=null?VsPhysics.directionToWorld(ship,Vec3.atLowerCornerOf(nose.getNormal()),false):VsPhysics.linearVelocity(ship);
            if (v==null || v.horizontalDistanceSqr()<.1) v=VsPhysics.directionToWorld(ship,new Vec3(0,0,1),false);
            if (v==null) continue;
            var mark=new CompoundTag();
            mark.putString("name",pilot.getGameProfile().getName());
            mark.putDouble("x",p.x);
            mark.putDouble("z",p.z);
            mark.putFloat("yaw",(float)Math.atan2(v.z,v.x));
            rows.add(mark);
        }
        for (var player:level.players()) {
            String side=EventPlatform.team(player);
            UUID who=player.getUUID();
            if (AirRules.code(side)==0) {
                if (AUDIENCE.remove(who)) EventPlatform.send(player,"air_clear",new CompoundTag());
                continue;
            }
            var state=new CompoundTag();
            state.putString("dim",level.dimension().location().toString());
            state.putString("team",side);
            state.putInt("limit",EventPlatform.data(srv).maxSpeed);
            state.put("flights",AirRules.visible(side,"red")?red:blue);
            state.put("nodes",nodes);
            var eye=VsPhysics.viewerPosition(player);
            if (live!=null) for (var node:live.values()) {
                if (AirRules.hostile(side,node.side) && node.ready(level)
                        && node.center.distanceToSqr(eye)<=node.range*node.range) {
                    state.putBoolean("warning",true);
                    break;
                }
            }
            AUDIENCE.add(who);
            EventPlatform.send(player,"air_view",state);
        }
    }

    public static void finish(MinecraftServer srv) {
        if (server!=srv) return;
        running=false;
        NEXT.clear();
        LIVES.clear();
        ACTIVE.clear();
        CODES.clear();
        for (var node:NODES) node.restore(srv);
        for (var p:srv.getPlayerList().getPlayers()) if (AUDIENCE.contains(p.getUUID()))
            EventPlatform.send(p,"air_clear",new CompoundTag());
        AUDIENCE.clear();
    }

    public static void clear(MinecraftServer srv) {
        if (server != srv) return;
        running=false;
        NEXT.clear();
        LIVES.clear();
        NODES.clear();
        handGuns=Map.of();
        ACTIVE.clear();
        CODES.clear();
        AUDIENCE.clear();
        server=null;
    }
}
