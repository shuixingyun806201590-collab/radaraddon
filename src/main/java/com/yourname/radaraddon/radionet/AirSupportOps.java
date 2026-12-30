package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.tac.GaSupport;
import com.yourname.radaraddon.ai.tac.SupportDrivers;
import com.yourname.radaraddon.ai.tac.SupportOrbit;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.logistics.RadioAircraft;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 召唤友方 AI 队友机（PL-014 R6，用户 11-05）：真 VS 实体 + jar 内 TAOV 蓝图，四种机型分给三种驾驶员（{@link SupportDrivers}）：
 * jh17 / noxes-jdam 对地攻击，noxes-FOX2 制空，rseji-AGM 直升机。绕召唤点盘旋；本网新鲜敌对标记附近的敌方 AI 自己打；
 * 电台按所选蓝图从最近合法基地调出真实编制，离场结算油弹，确认击落后核销。
 * 旧券账仅处理历史退款。只有 OP 自检使用独立的临时靶场架次。
 * 探针：每架记里程碑（生成→接管→到达盘旋→发现目标→开火→完成呼叫→返航→消失），{@code /radar_support probe} 与日志 [R6] 行可查；
 * {@code /radar_support selftest <机型> <iff>} 免费召唤并刷一个敌方靶机、标敌对标记、到位后自动呼叫，结束时报告每个里程碑是否通过。
 * 服务器线程。顶层类。
 */
public final class AirSupportOps {

    public static final List<String> BLUEPRINTS = AirSupportCatalog.BLUEPRINTS;
    public static final int PER_PLAYER = 1, PER_NET = 2;
    /** 油量：8 分钟（自检 3 分钟）。 */
    public static final long LOITER_TICKS = 8L * 60L * 20L, SELFTEST_TICKS = 3L * 60L * 20L;
    /** 召唤点地面以上（E8）。 */
    public static final double SPAWN_UP = 300, MAX_RANGE = 2100;
    /** TAOV 给了船号但船迟迟不出现 / 接管不上的时限。 */
    public static final long ACK_TICKS = 200L;
    public static final long MAINT_EVERY = 20L;
    /** 到达盘旋：离盘旋中心不超过这些米（对地/制空 700 m 圈、直升机 300 m 圈，各留余量）。 */
    static final double[] ORBIT_OK = {1100, 1100, 500};

    private static final Map<Long, AirSupportSortie> SORTIES = new LinkedHashMap<>();
    private static long nextLocal = 1;
    private static String lastRefusal = "", lastPickWhy = "";

    private AirSupportOps() {}

    public static List<AirSupportSortie> all() {
        return new ArrayList<>(SORTIES.values());
    }

    @Nullable
    public static AirSupportSortie ownedBy(UUID owner) {
        for (AirSupportSortie s : SORTIES.values())
            if (s.onRadio() && s.owner.equals(owner) && s.state != AirSupportSortie.GONE) return s;
        return null;
    }

    /** Prefer the actual cabin, then a radio shuttle, then an available industrial lift. */
    @Nullable
    public static AirSupportSortie transport(ServerPlayer player) {
        AirSupportSortie pick=null;
        for(var s:SORTIES.values()){
            if(!"ch53-lift".equals(s.blueprint) || !s.owner.equals(player.getUUID())
                    || !s.dim.equals(player.serverLevel().dimension()) || s.state==AirSupportSortie.GONE)continue;
            if(com.yourname.radaraddon.campaign.AirTaxi.aboard(player,s))return s;
            if(s.state!=AirSupportSortie.LOITER && s.state!=AirSupportSortie.SPAWNING)continue;
            if(pick==null || !pick.onRadio() && s.onRadio())pick=s;
        }
        return pick;
    }

    public static int activeOnNet(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, int iff) {
        int n = 0;
        for (AirSupportSortie s : SORTIES.values()) if (s.onRadio() && s.iff == iff && s.dim.equals(dim) && s.state != AirSupportSortie.GONE) n++;
        return n;
    }

    // ------------------------------------------------------------------ entry points

    private static AirSupportSortie unit(ServerLevel l, UUID owner, UUID unit) {
        if (unit != null) for (AirSupportSortie s : SORTIES.values())
            if (unit.equals(s.logisticsUnit) && s.dim.equals(l.dimension()) && s.owner.equals(owner)) return s;
        return null;
    }

    public static long hull(ServerLevel l, UUID owner, UUID unit) {
        var s = unit(l, owner, unit);
        return s == null ? 0 : s.shipId;
    }

    public static boolean unconfirmed(ServerLevel l,UUID owner,UUID unit) {
        var s=unit(l,owner,unit);
        return s!=null && s.state==AirSupportSortie.SPAWNING && s.replacementTick==0;
    }

    public static boolean airborne(ServerLevel l, UUID owner, UUID unit) {
        var s = unit(l, owner, unit);
        return s != null && s.state == AirSupportSortie.LOITER;
    }

    public static boolean clearOfCrew(ServerLevel l, AirSupportSortie s) {
        if (s == null || s.state != AirSupportSortie.LOITER || !AirSupportHulls.contains(s.shipId)
                || !s.dim.equals(l.dimension()) || VsPhysics.shipById(l,s.shipId)==null) return false;
        GaSupport g = SupportDrivers.supportOf(s.driver, s.shipId);
        if (g == null || g.passengers) return false;
        return !occupied(l,s.shipId);
    }

    private static boolean occupied(ServerLevel l,long id){
        if(l==null)return true;
        for (var p : l.players()) if (com.yourname.radaraddon.campaign.CampaignIntel.playerShip(p)==id) return true;
        return false;
    }

    public static boolean requestReturn(ServerLevel l, UUID owner, UUID unit, UUID base){
        var s=unit(l,owner,unit);
        if(!clearOfCrew(l,s) || base==null)return false;
        if(!s.gunship()){
            var provider=com.yourname.radaraddon.logistics.SupplyBaseEndpoint.current();
            if(provider==null || provider.pad(l,owner,base)==null || !provider.canCommand(l,owner,s.shipId)
                    || com.yourname.radaraddon.campaign.AirTaxi.extending(s))return false;
            var g=SupportDrivers.supportOf(s.driver,s.shipId);
            var pos=VsPhysics.worldPos(VsPhysics.shipById(l,s.shipId));
            if(g==null || pos==null || g.returning())return false;
            s.returnBase=base;
            g.rtb(pos,l.getGameTime());
            s.state=AirSupportSortie.RTB;
            mark(s,6,l.getGameTime());
            return true;
        }
        var pilot=com.yourname.radaraddon.ai.tac.HeliDriver.pilot(s.shipId);
        return pilot!=null && pilot.supplyAt(l,s,base);
    }

    public static boolean requestReturn(ServerLevel l, UUID owner, UUID unit, Vec3 pad){
        var s=unit(l,owner,unit);
        if(!clearOfCrew(l,s) || !s.gunship())return false;
        var pilot=com.yourname.radaraddon.ai.tac.HeliDriver.pilot(s.shipId);
        return pilot!=null && pilot.parked() && pilot.parkAt(pad);
    }

    // Runs from the sortie maintenance pass, outside HeliDriver's iterator.
    private static void repair(ServerLevel l,AirSupportSortie s,Object old,Vec3 pos,long now){
        if(!clearOfCrew(l,s) || !s.gunship() || !AirSupportHulls.contains(s.shipId))return;
        var pilot=com.yourname.radaraddon.ai.tac.HeliDriver.pilot(s.shipId);
        String live=com.yourname.radaraddon.ai.AiInfoName.of(old);
        if(pilot==null || !pilot.rebuilding() || live==null ||
                !(live.equalsIgnoreCase(s.key.substring(8)) || live.equalsIgnoreCase("rsAGM") && s.key.equals("default:rseji-AGM")))return;
        if(s.logisticsUnit!=null && (!flightBound(l,s) || !AirSupportProof.matches(l,s,old)))return;
        long[] fresh=new long[1];
        if(AirSupportSpawn.spawn(l,s.key,pos,s.team,fresh)!=null)return;
        long previous=s.shipId;
        if(!TaovAiBridge.purge(l,previous)){TaovAiBridge.purge(l,fresh[0]);return;}
        SupportDrivers.end(l,s.driver,previous,"整备换机");
        AirSupportHulls.remove(previous);
        IffRegistry.setTransient(l,previous,0);
        s.shipId=fresh[0];s.replacementTick=now;s.state=AirSupportSortie.SPAWNING;
        if(s.logisticsUnit!=null){
            s.proof=null;s.previousShip=previous;
            AirSupportProof.stamp(l,s,VsPhysics.shipById(l,s.shipId));
            if(!flightBound(l,s))review(l,s);
        }
        SupportDrivers.reserve(s.driver,s.shipId);
        AirSupportHulls.add(s.shipId);
        IffRegistry.setTransient(l,s.shipId,s.iff);
    }

    public static boolean park(ServerLevel l, UUID owner, UUID unit, Vec3 pad) {
        var s = unit(l, owner, unit);
        if (pad == null || !clearOfCrew(l, s)) return false;
        if(s.gunship()){
            var pilot=com.yourname.radaraddon.ai.tac.HeliDriver.pilot(s.shipId);
            if(pilot==null || !pilot.parked())return false;
        }
        Vec3 at = VsPhysics.worldPos(VsPhysics.shipById(l,s.shipId));
        if (at == null || !(at.distanceToSqr(pad) <= 24*24)) return false;
        if(!removeOwned(l,s))return false;
        end(l.getServer(),s,"驻留入库",0);
        return true;
    }

    /** The logistics roster owns the unit identity. A retry never spawns a second aircraft. */
    public static long launch(ServerLevel l, UUID owner, UUID unit, String model, Vec3 pad, Vec3 target, int iff) {
        return launch(l, owner, unit, model, pad, target, iff, -1, null);
    }

    private static long launch(ServerLevel l, UUID owner, UUID unit, String model, Vec3 pad, Vec3 target,
                               int iff, int blueprint, UUID home) {
        boolean radio = home != null;
        if (radio && !AirSupportCatalog.model(blueprint).equals(model)) return 0;
        if (l==null || l!=l.getServer().overworld() || unit == null || owner == null || iff <= 0 || model == null || pad == null || target == null
                || !Double.isFinite(pad.lengthSqr()+target.lengthSqr()) || !VsPhysics.isLiveLevel(l)) return 0;
        var existing = unit(l, owner, unit);
        if (existing != null) return radio ? 0 : existing.launchRetry(model);
        var p = l.getServer().getPlayerList().getPlayer(owner);
        if (p == null || p.serverLevel()!=l || SORTIES.size()>=128) return 0;
        String name = radio ? BLUEPRINTS.get(blueprint) : switch (model) {
            case "attack" -> "jh17";
            case "fighter" -> "noxes-FOX2";
            case "ch53" -> "ch53-lift";
            case "rseji", "rseji-aa", "rseji-AGM", "rseji-tv", "rseji-kh38", "rseji-rk" -> model;
            default -> null;
        };
        if (name == null) return 0;
        int driver = model.equals("attack") ? GaSupport.GA : model.equals("fighter") ? GaSupport.TAC : GaSupport.HELI;
        Vec3 at = pad.add(0,driver==GaSupport.HELI?9:120,0);
        // A remote land base can be legal while its chunks are cold. Enter over the
        // already loaded mission area in that case, never force-load a distant runway.
        if (radio && !AirSupportSpawn.chunksReady(l, pad)) at = entry(l, target);
        if (!AirSupportSpawn.clear(l,at)) return 0;
        String team = TaovFactionBridge.teamKey(p);
        if (team == null || team.isBlank()) team = owner.toString();
        long[] out = new long[1];
        String key = "default:" + (name.equals("rseji-tv") || name.equals("rseji-kh38") ? "rseji" : name);
        if (AirSupportSpawn.spawn(l,key,at,team,out)!=null) return 0;
        var ledger = ledger(l.getServer());
        long id = ledger==null ? nextLocal++ : ledger.take(owner,0);
        long now = l.getGameTime();
        var s = new AirSupportSortie(id, driver, owner, p.getGameProfile().getName(), l.dimension(), iff,
                name, key, team, target, 0, now, now + (radio ? LOITER_TICKS : 72000));
        s.radioStock = radio;
        s.returnBase = home;
        s.shipId = out[0];
        s.exit = pad;
        s.logisticsUnit = unit;
        s.logisticsModel = model;
        AirSupportProof.stamp(l,s,VsPhysics.shipById(l,s.shipId));
        SORTIES.put(id,s);
        SupportDrivers.reserve(driver,s.shipId);
        AirSupportHulls.add(s.shipId);
        IffRegistry.setTransient(l,s.shipId,iff);
        mark(s,0,now);
        return id;
    }

    public static String summon(ServerPlayer player, BlockPos radio, int blueprint, Vec3 point) {
        if (player == null) return "§c召唤失败";
        if (radio == null || BlockPos.ZERO.equals(radio)) {
            RadioStationSnap near = RadioNetOps.findNear(player);
            radio = near == null ? BlockPos.ZERO : near.pos;
        }
        if (!RadioNetOps.nearRadio(player, radio)) return "§c附近 10 格需要电台或机载火控，或背上背负电台";
        RadioStationSnap self = RadioNetIndex.get(player.serverLevel(), radio);
        if (self == null || self.iff <= 0) return "§c先打开电台/火控设置 IFF";
        return summonAs(player, self.iff, blueprint, point);
    }

    /** Reuse the caller’s transport before dispatching a parked CH-53. */
    public static String shuttle(ServerPlayer player,BlockPos radio,double x,double z,String groups) {
        if(!player.isAlive() || player.isSpectator())return "§e当前无法乘机";
        if(!Double.isFinite(x) || !Double.isFinite(z) || Math.hypot(x-player.getX(),z-player.getZ())>8192
            || !player.serverLevel().getWorldBorder().isWithinBounds(BlockPos.containing(x,0,z)))return "§e目的地超出范围";
        if(!groups.isEmpty() && !groups.matches("F[0-9]{1,10}(,F[0-9]{1,10}){0,7}"))return "§e请重新选择步兵";
        AirSupportSortie s=transport(player);
        boolean fresh=s==null;
        if(fresh){
            if(player.isPassenger())return "§e请先离开当前载具";
            String result=summon(player,radio,AirSupportCatalog.SHUTTLE,player.position());
            s=transport(player);
            if(s==null)return result;
        }
        if(!"ch53-lift".equals(s.blueprint) || !s.dim.equals(player.serverLevel().dimension()))return "§e已有其他队友机在执行任务";
        if(s.state==AirSupportSortie.SPAWNING){
            s.shuttleTarget=new Vec3(x,0,z);
            s.shuttleGroups=groups;
            return "§aCH-53 正在前往指定落点"+(fresh?" · 已从基地调出":" · 已更新落点");
        }
        return com.yourname.radaraddon.campaign.AirTaxi.land(player,x,z,groups);
    }

    public static String summonAs(ServerPlayer player, int iff, int blueprint, Vec3 point) {
        String reason = refuse(player, iff, blueprint, point);
        if (reason != null) return reason;
        String model = AirSupportCatalog.model(blueprint);
        var result = RadioAircraft.dispatch(player, model, point, (unit, home, pad) ->
                launch(player.serverLevel(), player.getUUID(), unit, model, pad, point, iff, blueprint, home));
        if (result.sortie() <= 0) return result.reason();
        var s = SORTIES.get(result.sortie());
        return "§a基地已派出 " + s.label() + "，前往 (" + Math.round(point.x) + ", " + Math.round(point.z)
                + ")，油量 " + (s.untilTick - s.startTick) / 1200 + " 分钟";
    }

    private static Vec3 entry(ServerLevel l, Vec3 point) {
        double ground = SupportDrivers.groundAt(l, point.x, point.z);
        return new Vec3(point.x, Math.max(ground, l.getSeaLevel()) + SPAWN_UP, point.z);
    }

    public static void endCity(ServerLevel l,int town){
        for(var s:new ArrayList<>(SORTIES.values()))if(s.cityMission==town && s.dim.equals(l.dimension()))
            end(l.getServer(),s,"城区任务结束",0);
    }

    public static void coverCity(ServerLevel l,int town,String team,String key,int driver,Vec3 base,Vec3 aim){
        if(!AirSupportSpawn.clear(l,base))return;
        long[] out=new long[1];
        if(AirSupportSpawn.spawn(l,key,base,team,out)!=null)return;
        var book=ledger(l.getServer());
        var owner=UUID.randomUUID();
        long now=l.getGameTime(),id=book==null?nextLocal++:book.take(owner,0);
        var s=new AirSupportSortie(id,driver,owner,"城区空中支援",l.dimension(),9001,
                key.substring(key.indexOf(':')+1),key,team,aim,0,now,now+2400);
        s.shipId=out[0];s.cityMission=town;s.exit=base;
        SORTIES.put(id,s);
        SupportDrivers.reserve(driver,s.shipId);
        AirSupportHulls.add(s.shipId);
        IffRegistry.setTransient(l,s.shipId,s.iff);
        mark(s,0,now);
    }

    @Nullable
    private static AirSupportSortie probeFlight(ServerPlayer player, int iff, int blueprint, Vec3 point) {
        lastRefusal = refuse(player, iff, blueprint, point);
        if (lastRefusal != null) return null;
        ServerLevel l = player.serverLevel();
        String name = BLUEPRINTS.get(blueprint);
        String key = "default:" + name;
        int driver = AirSupportCatalog.DRIVERS.get(blueprint);
        Vec3 at = entry(l, point);
        if (!AirSupportSpawn.clear(l, at)) {
            lastRefusal = "§c召唤点上空不空，换个地方";
            return null;
        }
        AirSupportLedger ledger = ledger(l.getServer());
        long id = ledger == null ? nextLocal++ : ledger.take(player.getUUID(), 0);
        String team = TaovFactionBridge.teamKey(player);
        if (team == null || team.isBlank()) team = player.getUUID().toString();
        long[] out = new long[1];
        String err = AirSupportSpawn.spawn(l, key, at, team, out);
        if (err != null) {
            if (ledger != null) ledger.settle(id);
            lastRefusal = "§c队友机没能起飞：" + err;
            return null;
        }
        long now = l.getGameTime();
        AirSupportSortie s = new AirSupportSortie(id, driver, player.getUUID(), player.getGameProfile().getName(), l.dimension(), iff, name, key,
                team, point, 0, now, now + SELFTEST_TICKS);
        s.shipId = out[0];
        s.exit = com.yourname.radaraddon.campaign.CampaignIntel.playerPos(player);
        SORTIES.put(id, s);
        SupportDrivers.reserve(driver, s.shipId);
        AirSupportHulls.add(s.shipId);
        IffRegistry.setTransient(l, s.shipId, iff);
        mark(s, 0, now);
        return s;
    }

    @Nullable
    private static String refuse(ServerPlayer player, int iff, int blueprint, Vec3 point) {
        if (player == null || !(player.level() instanceof ServerLevel l) || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) return "§c召唤失败";
        if (iff <= 0) return "§c先设置 IFF";
        if (blueprint < 0 || blueprint >= BLUEPRINTS.size()) return "§c没有这种队友机";
        if (point == null || !NetworkGuards.isFiniteVec(point)) return "§c召唤点无效";
        if (player.position().distanceToSqr(point.x, player.position().y, point.z) > MAX_RANGE * MAX_RANGE) return "§c召唤点太远（2100 格内）";
        if (ownedBy(player.getUUID()) != null) return "§e你已有一架队友机（每人同时 " + PER_PLAYER + " 架）";
        if (activeOnNet(l.dimension(), iff) >= PER_NET) return "§e本网已有 " + PER_NET + " 架队友机";
        String key = "default:" + BLUEPRINTS.get(blueprint);
        if (!AirSupportSpawn.available(key)) return "§c服务器没有蓝图 " + key;
        if (!AirSupportSpawn.chunksReady(l, point)) return "§c召唤点区块没加载，靠近一点再召唤";
        return null;
    }

    /** 电台入口：同网站点在地图上选一个标记，呼叫队友机去打。 */
    public static String strike(ServerPlayer player, BlockPos radio, int markCode) {
        return strike(player, radio, markCode, 0);
    }

    /** RW-3：{@code hour} = 进入方向钟点（1..12，12 = 北；其它 = 不指定）。 */
    public static String strike(ServerPlayer player, BlockPos radio, int markCode, int hour) {
        return strike(player, radio, markCode, hour, "");
    }

    public static String strike(ServerPlayer player, BlockPos radio, int markCode, int hour, String loadout) {
        if (player == null) return "§c呼叫失败";
        if (radio == null || BlockPos.ZERO.equals(radio)) {
            RadioStationSnap near = RadioNetOps.findNear(player);
            radio = near == null ? BlockPos.ZERO : near.pos;
        }
        if (!RadioNetOps.nearRadio(player, radio)) return "§c附近 10 格需要电台或机载火控，或背上背负电台";
        ServerLevel l = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(l, radio);
        if (self == null || self.iff <= 0) return "§c先打开电台/火控设置 IFF";
        RadioMarkSnap mark = null;
        for (RadioMarkSnap m : RadioNetSavedData.get(l).marks) {
            if (m.iff == self.iff && m.code == markCode) {
                mark = m;
                break;
            }
        }
        if (mark == null) return "§c没有这个标记";
        return strikeAt(player, self.iff, new Vec3(mark.x, mark.y, mark.z), hour, loadout);
    }

    /** 核心：挑本网一架能接的队友机（优先呼叫者自己的，否则离打击点最近的）去打 {@code point}。 */
    public static String strikeAt(ServerPlayer player, int iff, Vec3 point) {
        return strikeAt(player, iff, point, 0);
    }

    public static String strikeAt(ServerPlayer player, int iff, Vec3 point, int hour) {
        return strikeAt(player, iff, point, hour, "");
    }

    public static String strikeAt(ServerPlayer player, int iff, Vec3 point, int hour, String loadout) {
        if (player == null || !(player.level() instanceof ServerLevel l)) return "§c呼叫失败";
        if (point == null || !NetworkGuards.isFiniteVec(point)) return "§c打击点无效";
        AirSupportSortie pick = pickFor(l, iff, player.getUUID(), point, loadout);
        if (pick == null) return lastPickWhy;
        String no = SupportDrivers.strike(l, pick.driver, pick.shipId, point, hour);
        if (no != null) return "§c" + no;
        pick.lastCaller = player.getUUID();
        String from = SupportOrbit.validHour(hour) ? "先绕到 " + AirSupportClock.hourZh(hour) + " 方向再进入，" : "";
        return "§a" + pick.label() + " 收到，" + from + (pick.driver == 0 ? "下一轮进场打 (" : "前往 (") + Math.round(point.x) + ", " + Math.round(point.z) + ")";
    }

    @Nullable
    private static AirSupportSortie pickFor(ServerLevel l, int iff, UUID caller, Vec3 point, String loadout) {
        AirSupportSortie pick = null;
        double best = Double.MAX_VALUE;
        lastPickWhy = "".equals(loadout) ? "§e本网没有盘旋中的队友机" : "§e本网没有携带所选弹种的待命飞机";
        for (AirSupportSortie s : SORTIES.values()) {
            if (!AirSupportClock.accepts(loadout, s.blueprint)) continue;
            if (!s.onRadio() || "ch53-lift".equals(s.blueprint) || s.iff != iff || s.state != AirSupportSortie.LOITER || !s.dim.equals(l.dimension())) continue;
            GaSupport g = SupportDrivers.supportOf(s.driver, s.shipId);
            if (g == null) continue;
            if (!g.canStrike()) {
                lastPickWhy = g.returning() ? "§e队友机油量见底，正在返航" : "§e队友机正在执行上一次呼叫";
                continue;
            }
            double d = s.owner.equals(caller) ? -1 : s.anchor.distanceToSqr(point);
            if (d < best) {
                best = d;
                pick = s;
            }
        }
        return pick;
    }

    /** A recall changes the roster as well as the pilot. Never discard a live stock hull. */
    public static boolean recallRadio(ServerLevel level, AirSupportSortie s) {
        var player = level.getServer().getPlayerList().getPlayer(s.owner);
        return s.radioStock && player != null && player.serverLevel() == level && flightBound(level, s)
                && RadioAircraft.recall(player, s.logisticsUnit, s.id);
    }

    public static String dismiss(ServerPlayer player) {
        AirSupportSortie s = player == null ? null : ownedBy(player.getUUID());
        if (s == null) return "§e你没有队友机";
        GaSupport support=SupportDrivers.supportOf(s.driver,s.shipId);
        if(occupied(player.getServer().getLevel(s.dim),s.shipId) || support!=null && support.passengers)return "§e机上有乘员，请先取消区域任务，待乘员下机后解散";
        if (s.radioStock) return recallRadio(player.serverLevel(), s)
                ? "§a" + s.label() + " 正在返航" : "§e暂无法召回，请检查接管、返航状态和停机坪";
        end(player.getServer(), s, "召唤者解散", 0);
        return "§a" + s.label() + " 已解散";
    }

    // ------------------------------------------------------------------ self test (probe)

    /**
     * 自检（OP，免费）：在玩家前方 60 m 召唤第 {@code type} 种队友机（油量 3 分钟），再往前 100 m 刷一个敌方靶机（对地 / 直升机：T72，
     * 制空：noxes），在靶机处标本网敌对标记；队友机到位后自动呼叫一次。结束时报告里程碑 PASS / FAIL。
     */
    public static String selftest(ServerPlayer player, int type, int iff) {
        if (player == null || !(player.level() instanceof ServerLevel l)) return "§c自检失败";
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : flat.normalize();
        Vec3 point = player.position().add(flat.scale(60)); // 召唤点与靶机都要在已加载区块里（默认视距约 160 格）
        AirSupportSortie s = probeFlight(player, iff, type, point);
        if (s == null) return "§c自检召唤失败：" + lastRefusal;
        s.selftest = true;
        boolean air = s.driver == GaSupport.TAC;
        Vec3 side = new Vec3(-flat.z, 0, flat.x);
        Vec3 at = point.add(flat.scale(100)).add(side.scale(30));
        double ground = SupportDrivers.groundAt(l, at.x, at.z);
        Vec3 enemyAt = new Vec3(at.x, air ? Math.max(ground, l.getSeaLevel()) + 250 : ground + 4, at.z);
        String enemyKey = air ? "default:noxes" : "default:T72";
        long[] out = new long[1];
        String err = !AirSupportSpawn.available(enemyKey) ? "没有蓝图 " + enemyKey
                : !AirSupportSpawn.chunksReady(l, enemyAt) ? "靶机位置区块没加载"
                : AirSupportSpawn.spawn(l, enemyKey, enemyAt, "radar_selftest_enemy", false, out);
        if (err != null) {
            end(l.getServer(), s, "自检靶机没能刷出：" + err, 0);
            return "§c自检靶机没能刷出：" + err;
        }
        s.selftestTargets.add(out[0]);
        hostileMark(l, player, iff, enemyAt);
        return "§a自检 " + s.label() + "：队友机 船" + s.shipId + "，靶机 " + enemyKey + " 船" + out[0] + "，油量 3 分钟；/radar_support probe 看进度";
    }

    private static void hostileMark(ServerLevel l, ServerPlayer player, int iff, Vec3 at) {
        RadioNetSavedData d = RadioNetSavedData.get(l);
        boolean[] used = new boolean[100];
        for (RadioMarkSnap m : d.marks) if (m.iff == iff && m.code >= 11 && m.code <= 99) used[m.code] = true;
        int code = -1;
        for (int c = 99; c >= 11; c--) if (!used[c]) { code = c; break; }
        if (code < 0) return;
        RadioMarkSnap m = new RadioMarkSnap();
        m.owner = player.getUUID();
        m.ownerName = player.getGameProfile().getName();
        m.iff = iff;
        m.code = code;
        m.x = at.x;
        m.y = at.y;
        m.z = at.z;
        m.createdTick = l.getGameTime();
        m.affiliation = RadioMarkSnap.AFF_HOSTILE;
        d.marks.add(m);
        d.setDirty();
    }

    // ------------------------------------------------------------------ lifecycle

    /** 每 {@link #MAINT_EVERY} tick：接管、刷新交战区与排除表、保持身份、回报、探针里程碑、油尽返航、飞远删船、坠毁结算。 */
    public static void tick(MinecraftServer server) {
        if (server == null || SORTIES.isEmpty()) return;
        Set<Long> hulls = new HashSet<>();
        for (AirSupportSortie s : SORTIES.values()) if (!s.purged && !s.recovering && s.shipId > 0) hulls.add(s.shipId);
        boolean pvp = RadioServerConfig.supportPvp();
        Map<UUID, List<String>> fuel = new LinkedHashMap<>();
        Set<UUID> owners = new HashSet<>();
        for (AirSupportSortie s : new ArrayList<>(SORTIES.values())) {
            ServerLevel l = server.getLevel(s.dim);
            if (l == null || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) {
                if(s.logisticsUnit==null)end(server,s,"维度不在",s.used?0:s.cost);
                continue;
            }
            long now = l.getGameTime();
            if(s.cityMission>=0 && (now>=s.untilTick ||
                    !com.yourname.radaraddon.campaign.CampaignSiegeData.get(l).activeMission(s.cityMission))){
                end(server,s,"城区支援结束",0);
                continue;
            }
            Object ship = VsPhysics.shipById(l, s.shipId);
            if(s.logisticsUnit!=null){
                if(ship!=null && !s.purged)s.lastPosition=VsPhysics.worldPos(ship);
                if(!s.suspending && !s.recovering && s.proof==null && ship!=null)AirSupportProof.stamp(l,s,ship);
                if(s.destroyed){settleLoss(l,s);continue;}
                if(s.suspending){suspend(l,s);continue;}
            }
            if (s.state == AirSupportSortie.SPAWNING) {
                String no = ship == null ? "等待 TAOV 生成" : SupportDrivers.support(l, s.driver, s.shipId, s.blueprint, s.anchor);
                if (no == null) {
                    if (s.radioStock) {
                        var support = SupportDrivers.supportOf(s.driver, s.shipId);
                        if (support == null) { suspend(l, s); continue; }
                        support.useBaseStores(s.exit);
                    }
                    s.state = AirSupportSortie.LOITER;
                    s.launchedMass=VsPhysics.mass(ship);
                    mark(s, 1, now);
                    if(s.rebuildAt!=null){
                        var pilot=com.yourname.radaraddon.ai.tac.HeliDriver.pilot(s.shipId);
                        if(pilot!=null){
                            if(s.rebuildPark)pilot.parkAt(s.rebuildAt);
                            else pilot.returnTo(s.rebuildAt,s.rebuildHold);
                        }
                        s.rebuildAt=null;
                    }else if(s.shuttleTarget!=null){
                        var caller=server.getPlayerList().getPlayer(s.owner);
                        Vec3 target=s.shuttleTarget;
                        s.shuttleTarget=null;
                        if(caller!=null && caller.serverLevel()==l)
                            tell(server,s.owner,com.yourname.radaraddon.campaign.AirTaxi.land(caller,target.x,target.z,s.shuttleGroups));
                    }else tell(server, s.owner, "§a队友机 " + s.label() + " 就位，开始盘旋");
                } else if (now - Math.max(s.startTick,s.replacementTick) > ACK_TICKS) {
                    if(s.logisticsUnit!=null)suspend(l,s);
                    else end(server, s, "没能接管：" + no, s.cost);
                }
                continue;
            }
            GaSupport g = SupportDrivers.supportOf(s.driver, s.shipId);
            Vec3 pos = ship == null ? null : VsPhysics.worldPos(ship);
            if (ship == null || g == null) {
                // Missing, unloaded and destroyed are distinct. Only an explicit loss consumes a roster unit.
                if(s.logisticsUnit!=null){review(l,s);continue;}
                end(server, s, s.state == AirSupportSortie.RTB ? "返航途中失去联系" : "队友机被击落或被收回", 0);
                continue;
            }
            if(s.rebuildAt!=null && pos!=null){repair(l,s,ship,pos,now);continue;}
            g.pvp = pvp;
            g.exclude = hulls;
            g.zones = zones(l, s.iff);
            IffRegistry.setTransient(l, s.shipId, s.iff);
            AirSupportSpawn.keepInfo(ship, s.key, s.team);
            probe(s, g, now);
            if(s.cityMission>=0){
                Vec3 objective=com.yourname.radaraddon.campaign.CampaignCitySiege.friendlySupport(s.cityMission);
                if(objective!=null){
                    g.regionAnchor=new com.yourname.radaraddon.ai.tac.TacV(objective.x,objective.y,objective.z);
                    if(g.canStrike())SupportDrivers.strike(l,s.driver,s.shipId,objective);
                }
                continue;
            }
            String report = g.takeReport();
            if (report != null) {
                tell(server, s.owner, "§b" + s.label() + "：" + report);
                if (s.lastCaller != null && !s.lastCaller.equals(s.owner)) tell(server, s.lastCaller, "§b" + s.label() + "：" + report);
            }
            if (!s.used && (g.calls() > 0 || g.shots > 0 || g.passengers)) {
                s.used = true;
                AirSupportLedger ledger = ledger(server);
                if (ledger != null) ledger.markUsed(s.id);
            }
            if (s.selftest && s.state == AirSupportSortie.LOITER && s.reached[2] >= 0 && s.lastCaller == null && !s.selftestTargets.isEmpty()) {
                Object enemy = VsPhysics.shipById(l, s.selftestTargets.get(0));
                Vec3 ep = enemy == null ? null : VsPhysics.worldPos(enemy);
                if (ep != null && SupportDrivers.strike(l, s.driver, s.shipId, ep) == null) s.lastCaller = s.owner;
            }
            boolean empty = s.radioStock && g.outOfAmmo();
            if (s.gunship() && !s.selftest) {
                if (s.radioStock && (empty || now >= s.untilTick) && now >= s.nextRecall) {
                    s.nextRecall = now + 200;
                    if (recallRadio(l, s)) tell(server, s.owner, "§e" + s.label() + " 油弹不足，返航整备");
                }
                continue;
            }
            if (s.state == AirSupportSortie.LOITER && (empty || now >= s.untilTick) &&
                !com.yourname.radaraddon.campaign.AirTaxi.extending(s) && (!g.passengers || now>=s.untilTick+800)) {
                g.rtb(pos, now);
                s.state = AirSupportSortie.RTB;
                mark(s, 6, now);
                s.fuelNoted |= 1 << AirSupportFuel.OUT;
                fuelNote(l, s, empty ? s.label() + " 弹药耗尽，返航整备" : AirSupportFuel.outLine(s.label()), now, fuel, owners);
            } else if (s.state == AirSupportSortie.RTB && g.gone(pos, now)) {
                if(s.logisticsUnit!=null && !s.gunship() && (g.passengers || occupied(l,s.shipId)))continue;
                var provider=com.yourname.radaraddon.logistics.SupplyBaseEndpoint.current();
                boolean roster=s.logisticsUnit!=null && !s.gunship() && provider!=null && pos!=null
                        && server.getPlayerList().getPlayer(s.owner)!=null && AirSupportHulls.contains(s.shipId)
                        && !TaovAiBridge.pooled(s.shipId) && VsPhysics.mass(ship)>0
                        && s.blueprint.equalsIgnoreCase(com.yourname.radaraddon.ai.AiInfoName.of(ship));
                var spent=roster?SupportDrivers.expenditure(s.driver,s.shipId):Map.<String,Integer>of();
                boolean damaged=roster && (com.yourname.radaraddon.munitions.AiCombatMass.hasDebit(s.shipId)
                        || VsPhysics.mass(ship)<s.launchedMass*.94);
                if(s.logisticsUnit!=null && (!roster || !removeOwned(l,s)))continue;
                mark(s, 7, now);
                try {
                    if(roster)provider.returned(l,s.owner,s.logisticsUnit,s.returnBase,s.shipId,s.logisticsModel,spent,damaged);
                } finally {
                    end(server,s,"返航离场",0);
                }
            } else if (s.state == AirSupportSortie.LOITER) {
                // 留空提示：50% / 2 分钟 / 1 分钟 / 30 秒各一次（一秒内跨几个节点只出一行）
                long total = s.untilTick - s.startTick, left = s.untilTick - now;
                if(left<=0)continue;
                int was = s.fuelNoted;
                s.fuelNoted = AirSupportFuel.next(was, left, total);
                if (s.fuelNoted != was) fuelNote(l, s, AirSupportFuel.line(s.label(), left, total), now, fuel, owners);
            }
        }
        deliverFuel(server, fuel, owners);
    }

    /** 留空提示一行：召唤者 + 本网订阅者（不重复召唤者）。 */
    private static void fuelNote(ServerLevel l, AirSupportSortie s, String line, long now, Map<UUID, List<String>> fuel, Set<UUID> owners) {
        fuel.computeIfAbsent(s.owner, k -> new ArrayList<>()).add(line);
        owners.add(s.owner);
        for (UUID u : RadioNetFeed.listeners(l.dimension(), s.iff, now)) {
            if (!u.equals(s.owner)) fuel.computeIfAbsent(u, k -> new ArrayList<>()).add(line);
        }
        RadarAddonMod.LOGGER.info("[R6] {} ship {} fuel note: {}", s.label(), s.shipId, line.substring(2));
    }

    /** 每个收件人这一秒只收一行（几架合并）；召唤者再听一声电台音，低于 1 分钟 / 油尽另在动作栏显示。离线跳过。 */
    private static void deliverFuel(MinecraftServer server, Map<UUID, List<String>> fuel, Set<UUID> owners) {
        for (Map.Entry<UUID, List<String>> e : fuel.entrySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) continue;
            String msg = AirSupportFuel.merge(e.getValue());
            p.displayClientMessage(Component.literal(msg), false);
            if (!owners.contains(e.getKey())) continue;
            AirSupportChime.play(p);
            for (String line : e.getValue()) {
                if (AirSupportFuel.urgent(line)) {
                    p.displayClientMessage(Component.literal(line), true);
                    break;
                }
            }
        }
    }

    /** 里程碑：到达盘旋（离盘旋中心够近）、发现目标、开火、完成呼叫。 */
    static void probe(AirSupportSortie s, GaSupport g, long now) {
        if (g.centreDist >= 0 && g.centreDist <= ORBIT_OK[Math.max(0, Math.min(2, s.driver))]) mark(s, 2, now);
        if (g.hadTarget) mark(s, 3, now);
        if (g.shots > 0) mark(s, 4, now);
        if (g.calls() > 0) mark(s, 5, now);
    }

    private static void mark(AirSupportSortie s, int milestone, long now) {
        if (s.reach(milestone, now)) {
            RadarAddonMod.LOGGER.info("[R6] {} ship {} {} at {}s", s.label(), s.shipId, AirSupportSortie.MILESTONES.get(milestone),
                    Math.round((now - s.startTick) / 20.0));
        }
    }

    /** 下线时冻结在籍飞机的油弹账。只有旧临时架次处理券退款。 */
    public static void logout(ServerPlayer player) {
        if(player==null || player.getServer()==null)return;
        for(var s:all()){
            if(!player.getUUID().equals(s.owner))continue;
            ServerLevel l=player.getServer().getLevel(s.dim);
            if(s.logisticsUnit!=null){
                if(l!=null)suspend(l,s);
                continue;
            }
            long now=l==null?s.startTick:l.getGameTime();
            int refund=s.state==AirSupportSortie.SPAWNING?s.cost:s.state==AirSupportSortie.RTB?0:s.proRata(now);
            end(player.getServer(),s,"召唤者下线",refund,player);
        }
    }

    /** Mark only. Do not release drivers from inside a driver iterator. */
    public static void destroyed(ServerLevel l,long ship){
        if(l==null || !AirSupportHulls.contains(ship))return;
        for(var s:SORTIES.values())if(s.logisticsUnit!=null && s.shipId==ship && s.dim.equals(l.dimension()) && !s.purged)
            s.destroyed=true;
    }

    private static void settleLoss(ServerLevel l,AirSupportSortie s){
        var provider=com.yourname.radaraddon.logistics.SupplyBaseEndpoint.current();
        if(provider==null || !flightBound(l,s))return;
        Vec3 at=s.lastPosition==null?s.anchor:s.lastPosition;
        provider.lost(l,s.owner,s.logisticsUnit,s.shipId,at);
        end(l.getServer(),s,"工业机战损",0);
    }

    private static boolean removeOwned(ServerLevel l,AirSupportSortie s){
        if(s.purged)return true;
        if(s.logisticsUnit==null || !s.recovering && !AirSupportHulls.contains(s.shipId) || occupied(l,s.shipId)
                || TaovAiBridge.pooled(s.shipId))return false;
        var pilot=SupportDrivers.supportOf(s.driver,s.shipId);
        if(pilot!=null && pilot.passengers)return false;
        var ship=VsPhysics.shipById(l,s.shipId);
        if(ship==null || !VS2ReflectionHelper.isShipInDimension(ship,l))return false;
        if(!flightBound(l,s) || !AirSupportProof.matches(l,s,ship) || !AirSupportProof.empty(l,s,ship))return false;
        if(s.recovering && (AirSupportHulls.contains(s.shipId) || pilot!=null))return false;
        if(!TaovAiBridge.purge(l,s.shipId))return false;
        s.purged=true;
        return true;
    }

    private static boolean flightBound(ServerLevel l,AirSupportSortie s){
        var provider=com.yourname.radaraddon.logistics.SupplyBaseEndpoint.current();
        if(provider==null)return false;
        if(s.previousShip>0){
            if(!provider.replacedHull(l,s.owner,s.logisticsUnit,s.id,s.previousShip,s.shipId,s.logisticsModel))return false;
            s.previousShip=0;
        }
        return provider.matchesFlight(l,s.owner,s.logisticsUnit,s.id,s.shipId,s.logisticsModel);
    }

    /** Called while pilot counters still exist. Never purge ships inside a pilot iterator. */
    public static void losingPilot(ServerLevel l,long id){
        if(!AirSupportHulls.contains(id))return;
        for(var s:SORTIES.values())if(s.shipId==id && s.dim.equals(l.dimension()) && s.logisticsUnit!=null
                && !s.purged && !s.destroyed && !s.recovering)review(l,s);
    }
    private static void review(ServerLevel l,AirSupportSortie s){
        s.suspending=true;
        if(s.purged || s.recovering)return;
        var g=SupportDrivers.supportOf(s.driver,s.shipId);
        boolean pending=s.state==AirSupportSortie.SPAWNING;
        var ship=VsPhysics.shipById(l,s.shipId);
        var heli=s.gunship()?com.yourname.radaraddon.ai.tac.HeliDriver.pilot(s.shipId):null;
        if(pending || g!=null && (!s.gunship() || heli!=null)){
            s.crewAtSave=occupied(l,s.shipId) || g!=null && g.passengers;
            long paid=heli!=null?heli.paidUntil(l.getGameTime()):pending && s.replacementTick>0?l.getGameTime():0;
            var spent=pending?Map.<String,Integer>of():SupportDrivers.expenditure(s.driver,s.shipId);
            boolean damaged=!pending && (ship==null?com.yourname.radaraddon.munitions.AiCombatMass.hasDebit(s.shipId)
                    :heli!=null?heli.needsRepair(ship) && !heli.repairPaid():
                    com.yourname.radaraddon.munitions.AiCombatMass.hasDebit(s.shipId) || VsPhysics.mass(ship)<s.launchedMass*.94);
            s.reviewCost=new AirSupportDebt(spent,damaged,paid);
        }
        var book=ledger(l.getServer());
        if(book==null)return;
        var tag=AirSupportDebt.review(s);
        if(!tag.equals(book.reviews.put(s.logisticsUnit,tag)))book.setDirty();
    }
    private static void suspend(ServerLevel l,AirSupportSortie s){
        if(s.destroyed){settleLoss(l,s);return;}
        review(l,s);
        var provider=com.yourname.radaraddon.logistics.SupplyBaseEndpoint.current();
        if(provider==null)return;
        // Only an already purged receipt may be replayed to an idempotent logistics backend.
        // A review must still prove the active roster and physical binding before removal.
        if(!s.receiptOnly()){
            if(s.purged || s.debt!=null || !flightBound(l,s))return;
            if(s.reviewCost==null || occupied(l,s.shipId))return;
            var ship=VsPhysics.shipById(l,s.shipId);
            if(ship==null){
                if(s.recovering || !unconfirmed(l,s.owner,s.logisticsUnit)
                        || !com.yourname.radaraddon.munitions.AiCombatMass.confirmedAbsent(s.shipId))return;
                s.purged=true;
            }
            if(!removeOwned(l,s))return;
            s.debt=s.reviewCost;
            if(!s.recovering){
                SupportDrivers.end(l,s.driver,s.shipId,"工业机封存");
                AirSupportHulls.remove(s.shipId);
                IffRegistry.setTransient(l,s.shipId,0);
            }
            var book=ledger(l.getServer());
            if(book!=null){
                book.reviews.remove(s.logisticsUnit);
                book.handoffs.put(s.logisticsUnit,s.debt.save(s));
                book.setDirty();
            }
        }
        var d=s.debt;
        if(provider.suspended(l,s.owner,s.logisticsUnit,s.shipId,s.logisticsModel,d.ammo(),d.repair(),d.paidUntil())){
            var book=ledger(l.getServer());
            if(book!=null && book.handoffs.remove(s.logisticsUnit)!=null)book.setDirty();
            SORTIES.remove(s.id);
            s.state=AirSupportSortie.GONE;
            if(book!=null)book.settle(s.id);
        }
    }

    public static void stopping(MinecraftServer server){
        for(var s:all())if(s.logisticsUnit!=null){
            var l=server.getLevel(s.dim);
            if(l!=null)suspend(l,s);
            if(s.state!=AirSupportSortie.GONE)
                RadarAddonMod.LOGGER.warn("Roster aircraft {} hull {} not acknowledged, keeping roster unresolved",s.logisticsUnit,s.shipId);
        }
    }

    /** E6：开服时上一次运行未结的账——没打完一轮的全额转待退。 */
    public static void started(MinecraftServer server) {
        SORTIES.clear();
        AirSupportHulls.clear();
        AirSupportLedger ledger = ledger(server);
        if (ledger != null) {
            ledger.restartSweep();
            for(var tag:ledger.reviews.values()){
                var review=AirSupportDebt.review(server.overworld(),tag);
                SORTIES.putIfAbsent(review.id,review);
            }
            for(var tag:ledger.handoffs.values()){
                var pending=AirSupportDebt.pending(server.overworld(),tag);
                SORTIES.put(pending.id,pending);
            }
        }
    }

    /** 登录时发还待退的券。 */
    public static void login(ServerPlayer player) {
        if (player == null) return;
        AirSupportLedger ledger = ledger(player.getServer());
        int c = ledger == null ? 0 : ledger.claim(player.getUUID());
        if (c > 0) {
            ChequeCurrency.giveChequePoints(player, c);
            player.displayClientMessage(Component.literal("§a上次服务器重启时队友机未完成任务，退回 " + c + " 券"), false);
        }
    }

    public static void stopped() {
        SORTIES.clear();
        AirSupportHulls.clear();
    }

    static void end(MinecraftServer server, AirSupportSortie s, String why, int refund) {
        end(server, s, why, refund, null);
    }

    /** 结算一架：放手、删船、清 IFF；账只结一次，退款只发一次；自检报告里程碑并清掉靶机。 */
    static void end(MinecraftServer server, AirSupportSortie s, String why, int refund, @Nullable ServerPlayer online) {
        if (s == null || s.state == AirSupportSortie.GONE) return;
        s.state = AirSupportSortie.GONE;
        s.endWhy = why;
        SORTIES.remove(s.id);
        AirSupportHulls.remove(s.shipId);
        ServerLevel l = server == null ? null : server.getLevel(s.dim);
        if (l != null && s.shipId > 0) {
            SupportDrivers.end(l, s.driver, s.shipId, why);
            if(!s.purged && s.logisticsUnit==null)TaovAiBridge.purge(l,s.shipId);
            IffRegistry.setTransient(l, s.shipId, 0);
            for (long t : s.selftestTargets) TaovAiBridge.purge(l, t);
        }
        AirSupportLedger ledger = ledger(server);
        if(ledger!=null && s.logisticsUnit!=null && ledger.reviews.remove(s.logisticsUnit)!=null)ledger.setDirty();
        boolean first = ledger == null || ledger.settle(s.id);
        ServerPlayer owner = online != null ? online : server == null ? null : server.getPlayerList().getPlayer(s.owner);
        if (first && refund > 0 && owner != null) ChequeCurrency.giveChequePoints(owner, Math.min(refund, s.cost));
        if (owner != null) {
            owner.displayClientMessage(Component.literal("§e队友机 " + s.label() + " 结束：" + why
                    + (first && refund > 0 ? "，退回 " + Math.min(refund, s.cost) + " 券" : "")), false);
            if (s.selftest) owner.displayClientMessage(Component.literal(selftestVerdict(s)), false);
        }
        RadarAddonMod.LOGGER.info("[R6] {} ship {} ended: {} | {}", s.label(), s.shipId, why, s.milestones());
    }

    /** 自检结论：生成、接管、到达盘旋、发现目标、开火、完成呼叫都到了才算通过（返航/消失看是否等到了油尽）。 */
    static String selftestVerdict(AirSupportSortie s) {
        List<String> miss = new ArrayList<>();
        for (int i = 0; i <= 5; i++) if (s.reached[i] < 0) miss.add(AirSupportSortie.MILESTONES.get(i));
        return (miss.isEmpty() ? "§a自检 PASS " : "§c自检 FAIL（缺：" + String.join("、", miss) + "）") + s.label() + " · " + s.milestones();
    }

    /** 本网新鲜（未过期）敌对标记的位置。 */
    static List<Vec3> zones(ServerLevel l, int iff) {
        List<Vec3> out = new ArrayList<>();
        for (RadioMarkSnap m : RadioNetSavedData.get(l).marks) {
            if (m.iff == iff && m.affiliation == RadioMarkSnap.AFF_HOSTILE) out.add(new Vec3(m.x, m.y, m.z));
        }
        return out;
    }

    private static void tell(MinecraftServer server, UUID who, String msg) {
        ServerPlayer p = server == null || who == null ? null : server.getPlayerList().getPlayer(who);
        if (p != null) p.displayClientMessage(Component.literal(msg), false);
    }

    @Nullable
    private static AirSupportLedger ledger(@Nullable MinecraftServer server) {
        ServerLevel ow = server == null ? null : server.overworld();
        return ow == null ? null : AirSupportLedger.get(ow);
    }

    /** {@code /radar_support status|probe}：每架一行；probe 再加里程碑与当前模式 / 目标 / 离盘旋中心距离 / 累计开火。 */
    public static String status(@Nullable MinecraftServer server, boolean probe) {
        StringBuilder b = new StringBuilder();
        for (AirSupportSortie s : SORTIES.values()) {
            GaSupport g = SupportDrivers.supportOf(s.driver, s.shipId);
            ServerLevel l = server == null ? null : server.getLevel(s.dim);
            long left = l == null ? -1 : Math.max(0, s.untilTick - l.getGameTime()) / 20;
            b.append(s.label()).append(" 船").append(s.shipId).append(" 网").append(String.format(Locale.ROOT, "%04d", s.iff))
                    .append(" 主").append(s.ownerName)
                    .append(s.state == AirSupportSortie.SPAWNING ? " 生成中" : s.state == AirSupportSortie.RTB ? " 返航" : " 盘旋")
                    .append(s.gunship() && !s.selftest ? " 手动返航" : left < 0 ? "" : " 剩油 " + left + " s")
                    .append(g == null ? "" : " 呼叫完成 " + g.calls() + (g.striking() ? "（执行中）" : ""));
            if (probe) {
                b.append("\n  ").append(s.milestones());
                if (g != null) b.append("\n  模式 ").append(g.mode).append(" 目标 ").append(g.targetLabel.isEmpty() ? "无" : g.targetLabel)
                        .append(" 离盘旋中心 ").append(Math.round(g.centreDist)).append(" m 累计开火 ").append(g.shots)
                        .append(SupportOrbit.validHour(g.ingressHour()) ? " 进入方向 " + AirSupportClock.hourZh(g.ingressHour()) + (g.settingUp() ? "（就位中）" : "") : "");
            }
            b.append('\n');
        }
        return b.length() == 0 ? "没有队友机" : b.toString().trim();
    }
}
