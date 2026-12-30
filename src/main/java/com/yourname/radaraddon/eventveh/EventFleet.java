package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipLostReason;
import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.eventplatform.air.EventAir;
import com.yourname.radaraddon.vs2.ShipPresence;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import java.util.*;

/** Main-thread ownership of the activity pool. No schematic bytes or shipyard positions leave the server. */
public final class EventFleet {
    private static MinecraftServer current;
    private static final Map<Long,UUID> OWNERS = new HashMap<>();
    private static final Map<Long,UUID> INDEX = Collections.unmodifiableMap(OWNERS);
    private static final Map<UUID,EventFleetJob> JOBS = new HashMap<>();
    private static final Map<UUID,EventService> SERVICES = new HashMap<>();
    private static final ArrayDeque<String> RETIRING = new ArrayDeque<>();
    private static final int MAX_JOBS = 32;
    private EventFleet() {}

    private static CompoundTag table(MinecraftServer s,String key) {
        var t = EventPlatform.data(s).fleet;
        if (!t.contains(key)) t.put(key,new CompoundTag());
        return t.getCompound(key);
    }

    private static void dirty(MinecraftServer s) { EventPlatform.data(s).setDirty(); }

    private static void init(MinecraftServer s) {
        if (current == s) return;
        clear(current);
        current = s;
        RETIRING.addAll(table(s,"retiring").getAllKeys());
        var roster = table(s,"live");
        for (String key : roster.getAllKeys()) {
            var t = roster.getCompound(key);
            if (!t.hasUUID("P")) continue;
            for (long ship : t.getLongArray("S")) OWNERS.put(ship,t.getUUID("P"));
        }
    }

    public static Map<Long,UUID> ships(MinecraftServer s) { init(s); return INDEX; }
    public static UUID owner(MinecraftServer s,long shipId) { return ships(s).get(shipId); }

    // Retiring ships no longer have a pilot, but their inventory stays sealed until deletion is confirmed.
    public static boolean managed(MinecraftServer server,long id) {
        if (id<=0 || server==null || server.overworld()==null) return false;
        init(server);
        return managed(id,OWNERS,table(server,"retiring"));
    }

    static boolean managed(long id,Map<Long,UUID> live,CompoundTag retiring) {
        return id>0 && (live.containsKey(id) || !retiring.isEmpty() && retiring.contains(Long.toString(id)));
    }

    public static boolean managed(ServerLevel level,BlockPos pos) {
        if (level==null || pos==null || !VsPhysics.isLiveLevel(level) || !VsPhysics.isShipyardBlock(level,pos)) return false;
        return managed(level.getServer(),VsPhysics.shipId(VsPhysics.shipAt(level,pos)));
    }
    public static long primary(MinecraftServer s,UUID id) {
        return table(s,"live").getCompound(id.toString()).getLong("primary");
    }

    static boolean reserved(ServerLevel level,AABB bounds) {
        for (var job : JOBS.values())
            if (job.level() == level && job.area() != null && job.area().intersects(bounds)) return true;
        return false;
    }

    static boolean eligible(CompoundTag row, UUID who,String team) {
        if (!"red".equals(team) && !"blue".equals(team)) return false;
        if (row.getBoolean("pending") || !row.getBoolean("enabled") || !row.getBoolean("clean")) return false;
        return switch(row.getString("scope")) {
            case "all" -> true;
            case "self" -> who.toString().equals(row.getString("owner"));
            case "team" -> team.equals(row.getString("team"));
            default -> false;
        };
    }

    private static int used(MinecraftServer s,String id) {
        int count = 0;
        var live = table(s,"live");
        for (String key : live.getAllKeys()) if (id.equals(live.getCompound(key).getString("id"))) count++;
        for (var job : JOBS.values()) if (id.equals(job.entry())) count++;
        return count;
    }

    private static int cooldown(ServerPlayer p,String id) {
        long end = table(p.server,"cooldowns").getLong(p.getUUID()+":"+id);
        return (int)Math.max(0,(end - p.server.overworld().getGameTime()+19)/20);
    }

    public static void view(ServerPlayer p,CompoundTag out) {
        var s = p.server;
        init(s);
        var entries = table(s,"entries");
        ListTag list = new ListTag();
        String live = table(s,"live").getCompound(p.getStringUUID()).getString("id");
        for (String id : entries.getAllKeys().stream().sorted().toList()) {
            var source = entries.getCompound(id);
            boolean allowed = eligible(source,p.getUUID(),EventPlatform.team(p));
            if (!EventVehOps.isOp(p) && !allowed && !p.getStringUUID().equals(source.getString("owner"))) continue;
            var row = new CompoundTag();
            for (String key : source.getAllKeys())
                if (!"points".equals(key) && !"owner".equals(key)) row.put(key,source.get(key));
            row.putBoolean("live",live.equals(id));
            row.putBoolean("allowed",allowed);
            row.putInt("left",cooldown(p,id));
            if (EventVehOps.isOp(p)) row.putInt("used",used(s,id));
            list.add(row);
        }
        out.put("fleet",list);
        out.putString("liveId",live);
        out.putBoolean("submissions",EventPlatform.data(s).submissions);
    }

    public static void action(ServerPlayer p,String op,CompoundTag input) {
        if (!VsPhysics.isLiveLevel(p.serverLevel())) return;
        init(p.server);
        try {
            String msg = handle(p,op,input);
            if (msg != null) EventPlatform.notice(p,msg);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            RadarAddonMod.LOGGER.error("[Event] Vehicle operation failed {}",op,e);
            EventPlatform.notice(p,"蓝图处理失败，未放行");
        }
        if (!"fleet_check".equals(op) && !"fleet_preview".equals(op)) EventPlatform.refresh(p);
    }

    private static String handle(ServerPlayer p,String op,CompoundTag input) throws ReflectiveOperationException {
        var s = p.server;
        boolean admin = EventVehOps.isOp(p);
        if (op.equals("fleet_open")) {
            if (!admin) return "仅管理员可调整投稿通道";
            EventPlatform.data(s).submissions = input.getBoolean("enabled");
            dirty(s);
            EventPlatform.sync(s);
            return EventPlatform.data(s).submissions ? "投稿已开放" : "投稿已关闭";
        }
        if (op.equals("fleet_recall")) {
            if (!EventPlatform.atBase(p)) return "请在本方基地回收载具";
            remove(s,p.getUUID());
            return "已请求回收本次出击载具";
        }
        if (op.equals("fleet_capture")) return capture(p,input);
        String id = input.getString("id");
        if (!EventVehRules.safeFileId(id)) return "载具编号无效";
        var entries = table(s,"entries");
        var row = entries.getCompound(id);
        if (row.isEmpty()) return "载具已下架";
        boolean allowed = eligible(row,p.getUUID(),EventPlatform.team(p));
        if (op.equals("fleet_preview")) {
            if (!admin && !allowed) return "尚未获得该载具授权";
            var packet = new CompoundTag();
            for (String key : List.of("id","hx","hy","hz","points")) packet.put(key,row.get(key));
            EventPlatform.send(p,"fleet_preview",packet);
            return null;
        }
        if (op.equals("fleet_check") || op.equals("fleet_spawn")) {
            if (!EventPlatform.active(s) || !allowed || !EventPlatform.atBase(p) || p.isSpectator()) return "当前不允许部署";
            var pose = new EventFleetPlacement();
            String reason = unavailable(p,row,id);
            if (reason == null) reason = pose.check(p,row,input);
            if (op.equals("fleet_spawn")) return reason == null ? spawn(p,row,pose) : reason;
            var answer = new CompoundTag();
            answer.putInt("seq",input.getInt("seq"));
            answer.putString("id",id);
            answer.putString("reason",reason == null ? "" : reason);
            answer.putDouble("x",input.getDouble("x"));
            answer.putDouble("z",input.getDouble("z"));
            answer.putDouble("yaw",input.getDouble("yaw"));
            answer.putDouble("y",pose.center == null ? p.getY()+row.getDouble("hy") : pose.center.y);
            EventPlatform.send(p,"fleet_check",answer);
            return null;
        }
        if (!admin) return "仅管理员可审核";
        UUID file = UUID.fromString(id);
        boolean pending = row.getBoolean("pending");
        if (op.equals("fleet_reject") || op.equals("fleet_delete")) {
            if (!pending && op.equals("fleet_reject")) return "该投稿已经通过";
            if (used(s,id) != 0) return "请先收回已部署的载具";
            EventVehLibrary.delete(EventVehLibrary.staged(s,file,pending));
            entries.remove(id);
            dirty(s);
            if (op.equals("fleet_reject")) {
                String reason = input.getString("reason").strip();
                inform(s,row,"投稿已驳回 "+row.getString("name")+"  "+reason.substring(0,Math.min(96,reason.length())));
            }
            return pending ? "已移出审核队列" : "已移出载具库";
        }
        if (!op.equals("fleet_approve") && !op.equals("fleet_edit")) return null;
        if (pending != op.equals("fleet_approve")) return "请刷新后重新审核";
        String scope = input.contains("scope") ? input.getString("scope") : row.getString("scope");
        String team = input.contains("team") ? input.getString("team") : row.getString("team");
        if (!List.of("all","team","self").contains(scope)) return "共享范围无效";
        if (scope.equals("team") && !"red".equals(team) && !"blue".equals(team)) return "请指定红方或蓝方";
        if (pending) {
            var path = EventVehLibrary.staged(s,file,true);
            byte[] screened = EventBlueprint.sanitize(EventVehLibrary.read(path),row,null,0);
            String problem = EventVehLibrary.write(EventVehLibrary.staged(s,file,false),screened);
            if (problem != null) return problem;
            row.putBoolean("pending",false);
            row.putBoolean("enabled",true);
            EventVehLibrary.delete(path);
            inform(s,row,"投稿已通过 "+row.getString("name"));
        }
        row.putString("scope",scope);
        row.putString("team",team);
        if (input.contains("quota")) row.putInt("quota",Math.max(0,Math.min(512,input.getInt("quota"))));
        if (input.contains("cooldown")) row.putInt("cooldown",EventVehRules.clampCooldown(input.getInt("cooldown")));
        if (input.contains("enabled")) row.putBoolean("enabled",input.getBoolean("enabled"));
        dirty(s);
        return "载具配置已保存";
    }

    private static void inform(MinecraftServer s, CompoundTag row,String text) {
        var player = s.getPlayerList().getPlayer(UUID.fromString(row.getString("owner")));
        if (player != null) EventPlatform.notice(player,text);
    }

    private static String capture(ServerPlayer p, CompoundTag input) {
        boolean official = input.getBoolean("official");
        var s = p.server;
        if (official ? !EventVehOps.isOp(p) : !EventPlatform.data(s).submissions) return "投稿未开放";
        if (table(s,"entries").size() >= EventVehRules.MAX_ENTRIES) return "载具库已满";
        UUID who = p.getUUID();
        if (JOBS.containsKey(who) || JOBS.size() >= MAX_JOBS) return "正在处理蓝图，请稍候";
        ServerLevel level = p.serverLevel();
        long shipId = input.getLong("ship");
        Object ship = EventVehOps.verifyAimedShip(p,level,shipId);
        if (ship == null || !EventBlueprint.owns(p,level,shipId,false)) return "请对准本人已登记的非活动载具";
        String name = EventVehRules.sanitizeName(input.getString("name"));
        if (name == null) name = official ? "官方载具" : p.getGameProfile().getName()+" 的载具";
        var row = new CompoundTag();
        UUID file = UUID.randomUUID();
        row.putString("id",file.toString());
        row.putString("name",name);
        row.putString("owner",p.getStringUUID());
        row.putString("author",p.getGameProfile().getName());
        row.putString("team",EventPlatform.team(p));
        row.putBoolean("official",official);
        row.putBoolean("pending",!official);
        row.putBoolean("enabled",official);
        row.putString("scope",official ? "all" : "self");
        row.putInt("quota",0);
        row.putInt("cooldown",30);
        var job = begin(p,null,null);
        String err = EventVehOps.BACKEND.capture(level,ship,result -> s.execute(() -> {
            if (!JOBS.remove(who,job) || current != s || s.getPlayerList().getPlayer(who) != p) return;
            if (p.serverLevel()!=level || (official ? !EventVehOps.isOp(p) : !EventPlatform.data(s).submissions)) return;
            var entries = table(s,"entries");
            if (entries.size() >= EventVehRules.MAX_ENTRIES) { EventPlatform.notice(p,"载具库已满"); return; }
            if (result == null || result.error != null) {
                EventPlatform.notice(p,result == null ? "采集未完成" : result.error);
                return;
            }
            try {
                byte[] bytes = EventBlueprint.sanitize(result.data,row,p,shipId);
                String failure = EventVehLibrary.write(EventVehLibrary.staged(s,file,!official),bytes);
                if (failure != null) { EventPlatform.notice(p,failure); return; }
                entries.put(file.toString(),row);
                dirty(s);
                EventPlatform.notice(p,official ? "官方载具已登记" : "投稿已清空载荷，等待审核");
                EventPlatform.refresh(p);
                for (var admin : s.getPlayerList().getPlayers())
                    if (admin != p && EventVehOps.isOp(admin)) EventPlatform.refresh(admin);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
                RadarAddonMod.LOGGER.error("[Event] Rejected blueprint {}",file,ex);
                EventPlatform.notice(p,"未通过载具安全检查，请检查归属与挂载");
            }
        }));
        if (err != null) JOBS.remove(who,job);
        return err == null ? "正在采集并检查载具" : err;
    }

    private static EventFleetJob begin(ServerPlayer p,String id,AABB bounds) {
        var job = new EventFleetJob(p.serverLevel(),id,bounds,p.server.overworld().getGameTime()+1200);
        JOBS.put(p.getUUID(),job);
        return job;
    }

    private static String unavailable(ServerPlayer p,CompoundTag row,String id) {
        if (JOBS.containsKey(p.getUUID()) || JOBS.size() >= MAX_JOBS) return "正在处理另一项部署";
        if (table(p.server,"live").contains(p.getStringUUID())) return "请先回收在场载具";
        if (table(p.server,"closing").contains(p.getStringUUID())) return "正在回收上一架载具";
        int remaining = cooldown(p,id);
        if (remaining > 0) return "冷却剩余 "+remaining+" 秒";
        int quota = row.getInt("quota");
        return quota > 0 && used(p.server,id) >= quota ? "该载具已达到出击配额" : null;
    }

    private static String spawn(ServerPlayer p,CompoundTag row,EventFleetPlacement pose) throws ReflectiveOperationException {
        var s = p.server;
        String id = row.getString("id");
        UUID who = p.getUUID();
        String team = EventPlatform.team(p);
        var level = p.serverLevel();
        var bytes = EventVehLibrary.read(EventVehLibrary.staged(s,UUID.fromString(id),false));
        if (bytes == null) return "已审核蓝图不可读";
        var plan = EventBlueprint.deployment(bytes,row);
        var job = begin(p,id,pose.bounds);
        String err = EventVehOps.BACKEND.spawn(level,plan.bytes(),pose.center,pose.yaw,ids -> s.execute(() -> {
            if (current != s) return;
            boolean accepted = JOBS.remove(who,job);
            if (ids.isEmpty()) { EventPlatform.notice(p,"部署失败，未生成载具"); return; }
            var live = new EventVehLive();
            live.player = who;
            live.playerName = p.getGameProfile().getName();
            live.entryId = UUID.fromString(id);
            live.ships.addAll(ids);
            live.dim = EventVehOps.dimKey(level);
            CompoundTag tag = live.save();
            tag.putString("id",id);
            if (!accepted || !EventPlatform.active(s) || s.getPlayerList().getPlayer(who)!=p || p.serverLevel()!=level
                    || !p.isAlive() || p.isSpectator() || !EventPlatform.team(p).equals(team) || !eligible(row,who,team)
                    || !EventPlatform.atBase(p) || unavailable(p,row,id) != null) {
                retire(s,tag);
                return;
            }
            try {
                var parts = new HashSet<>(ids);
                if (ids.size()!=plan.hulls.size() || parts.size()!=ids.size())
                    throw EventLoadout.bad("部署后的子船数量不匹配");
                var snapshots=new ListTag();
                double mass=-1;
                long primary=ids.get(0);
                for (int i=0;i<ids.size();i++) {
                    long part=ids.get(i);
                    var ship=VsPhysics.loadedShipById(level,part);
                    if (ship==null || !VsPhysics.isShipInDimension(level,ship) || VsPhysics.shipLevel(level,ship)!=level)
                        throw EventLoadout.bad("部署后的船体未就绪");
                    snapshots.add(EventHull.capture(level,part,ship,plan.hulls.get(i),pose));
                    double weight=VsPhysics.mass(ship);
                    if (weight>mass) { mass=weight; primary=part; }
                }
                String reason=pose.recheck(p,parts);
                if (reason!=null) {
                    retire(s,tag);
                    EventPlatform.notice(p,reason);
                    return;
                }
                tag.putLong("primary",primary);
                tag.put("hulls",snapshots);
                tag.putString("team",team);
                table(s,"live").put(who.toString(),tag);
                for (long part:ids) OWNERS.put(part,who);
                for (long part:ids) EventAir.bind(level,part,team);
                dirty(s);
            } catch (RuntimeException | LinkageError ex) {
                if (table(s,"live").get(who.toString())==tag) table(s,"live").remove(who.toString());
                retire(s,tag);
                RadarAddonMod.LOGGER.warn("[Event] Deployment verification failed {}",id,ex);
                EventPlatform.notice(p,"部署复核未通过，已安排回收，请检查载具和召唤区");
                return;
            }
            EventPlatform.notice(p,"部署完成，已同步阵营识别");
            EventPlatform.refresh(p);
        }));
        if (err != null) JOBS.remove(who,job);
        return err == null ? "正在部署载具" : err;
    }

    private static void retire(MinecraftServer s,CompoundTag row) {
        var retiring = table(s,"retiring");
        var closing = table(s,"closing");
        String who = row.getUUID("P").toString();
        if (!closing.contains(who)) closing.put(who,new CompoundTag());
        for (long part : row.getLongArray("S")) {
            OWNERS.remove(part);
            String key = Long.toString(part);
            if (!retiring.contains(key)) RETIRING.addLast(key);
            retiring.putString(key,row.getString("Dim"));
            closing.getCompound(who).putBoolean(key,true);
        }
        dirty(s);
    }

    public static void remove(MinecraftServer s,UUID player) {
        init(s);
        JOBS.remove(player);
        SERVICES.remove(player);
        var live = table(s,"live");
        var row = live.getCompound(player.toString());
        if (row.isEmpty()) return;
        String id = row.getString("id");
        int seconds = table(s,"entries").getCompound(id).getInt("cooldown");
        if (seconds>0) table(s,"cooldowns").putLong(player+":"+id,s.overworld().getGameTime()+20L*seconds);
        live.remove(player.toString());
        retire(s,row);
        ServerPlayer pilot = s.getPlayerList().getPlayer(player);
        if (pilot != null) EventPlatform.service(pilot,0);
    }

    public static void finish(MinecraftServer s) {
        init(s);
        JOBS.clear();
        for (String key : Set.copyOf(table(s,"live").getAllKeys())) remove(s,UUID.fromString(key));
        EventPlatform.data(s).fleet.remove("cooldowns");
        dirty(s);
    }

    private static void clean(MinecraftServer s) {
        var retiring = table(s,"retiring");
        var closing = table(s,"closing");
        // Rotate failed or unloaded IDs to the tail, so they never block the next player's cleanup.
        for (int budget=Math.min(4,RETIRING.size()); budget>0; --budget) {
            String key = RETIRING.removeFirst();
            long id = Long.parseLong(key);
            var level = EventVehOps.levelFor(s,retiring.getString(key));
            var ship = level == null ? null : VsPhysics.shipById(level,id);
            boolean gone = ship == null ? VS2ShipOps.shipPresence(s,id) == ShipPresence.ABSENT :
                    VS2ShipOps.deleteShipConfirmed(level,ship, ShipLostReason.DELETED_BY_SHIPYARD);
            if (!gone) { RETIRING.addLast(key); continue; }
            retiring.remove(key);
            closing.getAllKeys().removeIf(who -> {
                var waiting=closing.getCompound(who);
                waiting.remove(key);
                return waiting.isEmpty();
            });
            dirty(s);
        }
    }

    public static void tick(MinecraftServer s) {
        init(s);
        long now = s.overworld().getGameTime();
        if (!JOBS.isEmpty()) JOBS.entrySet().removeIf(e -> now > e.getValue().deadline());
        if (!RETIRING.isEmpty() && now%5==0) clean(s);
        if (now%200==0) {
            var timers = table(s,"cooldowns");
            if (timers.getAllKeys().removeIf(k->timers.getLong(k)<=now)) dirty(s);
        }
        var live = table(s,"live");
        if (live.isEmpty()) return;
        if (!EventPlatform.active(s)) { finish(s); return; }
        for (String key : List.copyOf(live.getAllKeys())) {
            var row = live.getCompound(key);
            UUID who = row.getUUID("P");
            if (now%40==0 && absent(s,row)) {
                remove(s,who);
                continue;
            }
            var pilot = s.getPlayerList().getPlayer(who);
            if (pilot == null) continue;
            try {
                SERVICES.computeIfAbsent(who,unused->new EventService(row)).tick(pilot,now);
            } catch (RuntimeException | LinkageError e) {
                RadarAddonMod.LOGGER.error("[Event] Failed to prepare sortie {}",who,e);
                EventPlatform.notice(pilot,"载具数据异常，已中止整备并回收载具");
                remove(s,who);
            }
        }
    }

    private static boolean absent(MinecraftServer s,CompoundTag row) {
        var level = EventVehOps.levelFor(s,row.getString("Dim"));
        long id = row.getLong("primary");
        return level != null && VsPhysics.loadedShipById(level,id) == null
                && VS2ShipOps.shipPresence(s,id)==ShipPresence.ABSENT;
    }

    public static void clear(MinecraftServer s) {
        RETIRING.clear();
        OWNERS.clear();
        JOBS.clear();
        SERVICES.clear();
        current = null;
    }
}
