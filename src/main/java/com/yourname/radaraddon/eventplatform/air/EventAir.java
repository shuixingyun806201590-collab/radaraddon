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
    private static final Map<Long,Integer> CODES = new ConcurrentHashMap<>();
    private static final Set<UUID> AUDIENCE = new HashSet<>();
    private static volatile MinecraftServer server;
    private static boolean running;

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
    }

    private static void save(MinecraftServer srv) {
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
            var it = NODES.iterator();
            while (it.hasNext()) {
                var node = it.next();
                if (!node.id.equals(input.getString("id"))) continue;
                node.restore(srv);
                it.remove();
                changed(player,"已解除防空节点");
                return;
            }
            EventPlatform.notice(player,"节点已失效，请刷新");
            return;
        }
        if (!"air_bind".equals(op)) return;
        String side = input.getString("team");
        if (AirRules.code(side)==0 || NODES.size()>=AirRules.MAX_NODES) {
            EventPlatform.notice(player,"请选择阵营，防空节点上限为 32 处");
            return;
        }
        if (!(player.pick(32,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK) {
            EventPlatform.notice(player,"请在 32 格内对准防空设备");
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
        for (var node:NODES) if (node.at(level,pos)) {
            EventPlatform.notice(player,"节点已经绑定，请先解除旧阵营");
            return;
        }
        NODES.add(new AirNode(level,pos,side,close));
        changed(player,close?"已绑定近防炮":"已绑定四联装远防");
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
        for (var node:NODES) rows.add(node.view(srv));
        out.put("nodes",rows);
    }

    private static BlockPos root(ServerLevel level,BlockPos pos) {
        return ExistingBlockEntities.get(level,pos) instanceof FleetPartBlockEntity part ? part.root() : pos;
    }

    public static AirNode node(ServerLevel level,BlockPos pos) {
        if (!running || server != level.getServer()) return null;
        var map=ACTIVE.get(level.dimension());
        return map==null ? null : map.get(pos);
    }

    static boolean hasNodes(ServerLevel level) {
        return running && level.getServer()==server && ACTIVE.containsKey(level.dimension());
    }

    public static boolean protectedNode(ServerLevel level,BlockPos pos) {
        if (!running || !VsPhysics.isLiveLevel(level)) return false;
        var map=ACTIVE.get(level.dimension());
        return map!=null && (map.containsKey(pos) || map.containsKey(root(level,pos)));
    }

    public static boolean release(ServerLevel level,BlockPos pos,Projectile round,Vec3 origin,Vec3 direction) {
        var node = node(level,pos);
        return node!=null && node.release(level,round,origin,direction);
    }

    private static void index(MinecraftServer srv) {
        ACTIVE.clear();
        for (var node:NODES) {
            var base=EventPlatform.base(srv,node.side);
            ServerLevel level=base.level(srv);
            if (level!=null && node.at(level,node.pos) && base.contains(level,Vec3.atCenterOf(node.pos))) {
                ACTIVE.computeIfAbsent(level.dimension(), k->new HashMap<>()).put(node.pos,node);
            } else node.restore(srv);
        }
    }

    public static void tick(MinecraftServer srv) {
        if (!EventPlatform.active(srv)) {
            if (running) finish(srv);
            return;
        }
        load(srv);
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
        if (live!=null) for (var node:live.values()) if (node.ready(level)) nodes.add(node.marker());
        for (var pilot:level.players()) {
            String side=EventPlatform.team(pilot);
            if (AirRules.code(side)==0) continue;
            var rows="red".equals(side)?red:blue;
            if (rows.size()>=AirRules.MAX_CONTACTS) continue;
            long id=EventFleet.primary(srv,pilot.getUUID());
            if (id<=0 || lockedCode(level,id)!=AirRules.code(side)) continue;
            Object ship=VsPhysics.loadedShipById(level,id);
            Vec3 p=ship==null?null:VsPhysics.worldPos(ship);
            if (p==null || !Double.isFinite(p.lengthSqr())) continue;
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
        NODES.clear();
        ACTIVE.clear();
        CODES.clear();
        AUDIENCE.clear();
        server=null;
    }
}
