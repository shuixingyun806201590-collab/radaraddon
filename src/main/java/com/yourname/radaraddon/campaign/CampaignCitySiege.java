package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.SiegeCommander;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.campaign.soldier.SiegeInfantry;
import com.yourname.radaraddon.campaign.soldier.SquadTemplate;
import com.yourname.radaraddon.campaign.soldier.FriendGroup;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.siege.SiegeAirEntry;
import com.yourname.radaraddon.campaign.siege.SiegeAirState;
import com.yourname.radaraddon.campaign.siege.SiegeAirTrace;
import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import com.yourname.radaraddon.campaign.siege.SiegeCity;
import com.yourname.radaraddon.campaign.siege.SiegeDirector;
import com.yourname.radaraddon.campaign.siege.SiegeDirectorInput;
import com.yourname.radaraddon.campaign.siege.SiegeGate;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeSeeds;
import com.yourname.radaraddon.campaign.siege.SiegeTally;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import com.yourname.radaraddon.radionet.AirSupportOps;
import com.yourname.radaraddon.ai.tac.GaSupport;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * PL-016 S3 (user 11-06): town sieges in the campaign. Of the towns CITY-31 sites (up to six a zone, keyed by town slot, slot i in
 * zone i % ZONES), each zone has one main town that can be attacked (user 11-06 "每区一座主城可攻"; SiegeGate.pickMain, chosen once
 * and saved; the capital is its zone's main town); the rest are scenery. With {@code city_siege} on, a main town whose prerequisites
 * hold (SiegeGate: the node nearest it taken; the capital only after every other zone's main town) comes under siege when a player
 * comes into it; its sectors (saved seeds, cut over the town's disc) are captured by head count, holding and taking pay cheques, the
 * director sends helicopters and attack aircraft (tank orders are queued for S5), and a town taken is the players' for good.
 * Runs once a second from CampaignRuntime after CampaignFront.tick. Rules live in campaign.siege (pure, offline-checked); this class
 * counts, pays, spawns and announces; CampaignSiegeData saves. Needs CITY-31's town slots and CampaignCityBuild.planOf (feat/city7,
 * merged with S4a). Server only; top-level; static state cleared on level unload.
 */
public final class CampaignCitySiege {
    private static final org.slf4j.Logger LAYOUT_LOG = com.mojang.logging.LogUtils.getLogger();
    static final int ZONES = CampaignCityData.ZONES;
    /** Town slots this class keeps state for (CITY-31: 24). */
    static final int MAX_SLOTS = 64;
    /** Aircraft of a town's siege (by town slot): their own group range, far from the strongholds' -(1000 + site id); still siege
     *  units (CampaignFront.siegeUnit: group <= -1000), so exempt from the fighter/bomber caps like stronghold aircraft, never from
     *  the live entity budget. */
    static final int GROUP_BASE = 900000;
    /** Siege aircraft types (CampaignSiege indices): gun helicopter, anti-aircraft helicopter, attack jet, bomber. */
    static final int GUN_HELI = 2, AA_HELI = 11, JET = 8, BOMBER = 4;
    /** A start needs a player this far into the town's edge; "in town" and "near" for the rules. */
    static final int START_IN = 50, IN_TOWN = LandingRules.BUFFER, NEAR = 300;
    /** A prerequisite hint at most this often per player (ticks). */
    static final long HINT_GAP = 5 * 60 * 20;
    /** Seconds a player's recent presence in a sector is remembered for a take's reward. */
    static final int RECENT = 60;
    /** Enemies this close to a player are "in contact" for the director. */
    static final double CONTACT = 60;
    /** S5 consumes these; an order older than this (ticks) is dropped. */
    static final long ORDER_TTL = 30 * 20;

    public static final ArrayDeque<CampaignSiegeTankOrder> tankOrders = new ArrayDeque<>();
    /** PL-016 S8: infantry squads ordered by the director, taken by the soldier runtime (SOLDIER-1); dropped after ORDER_TTL. */
    public static final ArrayDeque<CampaignSiegeInfantryOrder> infantryOrders = new ArrayDeque<>();
    /** PL-016 S8: the soldier runtime, once it plugs in (null: vehicles only). */
    public static volatile com.yourname.radaraddon.campaign.siege.SiegeInfantrySource infantry;

    private static final SiegeFormation[] FORMATIONS=new SiegeFormation[MAX_SLOTS];
    private static final SiegeSectors[] SECTORS = new SiegeSectors[MAX_SLOTS];
    @SuppressWarnings("unchecked")
    private static final CompletableFuture<CityPlan>[] REPLAN = new CompletableFuture[MAX_SLOTS];
    private static final long[] WANTED = new long[MAX_SLOTS];
    private static final long[] RETRY_LAND = new long[MAX_SLOTS];
    private static final String NO_LAND="城区连通干地不足，无法安全设置三个据点和双方基地";
    static final long PLAN_WAIT = 60;
    private static final SiegeCity[] CITY = new SiegeCity[MAX_SLOTS];
    private static final Map<Integer,Double> APPROACH=new HashMap<>();
    /** Per slot: player -> seconds in town this siege; per slot and sector: player -> recent seconds (0..RECENT). */
    private static final Map<Integer, Map<UUID, Integer>> TOWN = new HashMap<>();
    private static final Map<Integer, List<Map<UUID, Integer>>> RECENT_IN = new HashMap<>();
    private static final Map<UUID, Long> HINTED = new HashMap<>();
    private static final Map<UUID, Float> HEALTH = new HashMap<>();
    private static final Set<UUID> DEAD = new HashSet<>();
    private static int deaths;
    private static double damage;
    /** Per slot: the last second's head counts per sector (the snapshot shows the player's own sector's). */
    private static final int[][] LAST_P = new int[MAX_SLOTS][], LAST_E = new int[MAX_SLOTS][];
    /** Towns an OP started with /campaign siege test: they start as soon as their sectors are cut, prerequisites skipped. */
    private static final Set<Integer> FORCED = new HashSet<>();
    /** Per slot: the director's last orders, for /campaign siege status. */
    private static final Map<Integer, ArrayDeque<String>> ORDERS = new HashMap<>();

    private CampaignCitySiege() {}

    static int group(int slot) {
        return -(GROUP_BASE + slot);
    }

    public static boolean enabled(CampaignSavedData d) {
        return d.config.get("city_siege") >= 0.5;
    }

    static int zoneOf(int slot) {
        return Math.floorMod(slot, ZONES);
    }

    static boolean capital(CampaignCityData cd, int slot) {
        return CityParams.capitalRadius(cd.radius[slot]);
    }

    /** Level unload: forget everything transient (the saved state is in CampaignSiegeData). */
    public static void clear() {
        APPROACH.clear();
        HOUSES.clear();
        java.util.Arrays.fill(SECTORS, null);
        java.util.Arrays.fill(FORMATIONS,null);
        java.util.Arrays.fill(REPLAN, null);
        java.util.Arrays.fill(WANTED, 0L);
        java.util.Arrays.fill(RETRY_LAND,0L);
        CampaignBridgehead.clear();
        java.util.Arrays.fill(CITY, null);
        java.util.Arrays.fill(LAST_P, null);
        java.util.Arrays.fill(LAST_E, null);
        TOWN.clear();
        RECENT_IN.clear();
        IDLE.clear();
        AIR_CONTACTS.clear();
        AIR.clear();
        CityAirlift.reset();
        FORCED.clear();
        ORDERS.clear();
        HINTED.clear();
        HEALTH.clear();
        DEAD.clear();
        tankOrders.clear();
        infantryOrders.clear();
        deaths = 0;
        damage = 0;
    }

    static String launch(ServerLevel l,CampaignSavedData d,OperationBoard board,int slot) {
        CampaignSiegeData sd=CampaignSiegeData.get(l);
        if(!sd.siege.isEmpty()||board.active()>=0)return "已有攻城进行中";
        if(sd.taken.contains(slot))return "该城已占领";
        var cities=CampaignCityData.get(l);
        if(!board.matches(cities,slot)||CampaignCityBuild.undoing(slot)||cities.radius[slot]<=0
                ||d.regions.stream().noneMatch(r->r.id==zoneOf(slot)))return "目标不可进攻";
        sd.territory.prepare(l,d,sd);
        if(!CampaignCityBuild.operational(cities,slot)&&!sd.territory.canLaunch(slot,l.getGameTime()))return "正在核对行省地形，请稍后再施行";
        if(!enabled(d)){d.config.values.put("city_siege",1d);d.setDirty();}
        RETRY_LAND[slot]=0;
        board.start(l);
        all(l,"§6[攻城] "+townName(CampaignCityData.get(l),slot)+" · 部队抵达城郊后开始 30 分钟据点计分");
        if(board.landing(slot)){
            CampaignCityData cd=CampaignCityData.get(l);
            all(l,"§b[登陆战] "+board.destination()+" · 城心 "+cd.x[slot]+", "+cd.z[slot]+"。航母靠岸 300 格内自动投放驻军。无航母参与时，下船站稳输入 /campaign squad land 集合步兵。");
        }
        startPlanned(l,d,cities,sd,board,slot,true);
        return board.active()==slot?"计划已施行":NO_LAND;
    }

    public static String land(ServerPlayer p){
        ServerLevel l=p.serverLevel();
        if(l!=l.getServer().overworld())return "§c请在主世界登陆";
        if(!participant(p))return "§c请在存活且未处于旁观或摄制状态时登陆";
        OperationBoard b=OperationBoard.get(l);
        int slot=b.active();
        if(!b.landing(slot))return "§c当前没有施行中的登陆战";
        CampaignSavedData d=CampaignSavedData.get(l);
        CampaignCityData cd=CampaignCityData.get(l);
        if(!d.enabled||!d.initialized||d.paused||!enabled(d)||!b.matches(cd,slot)||!CampaignCityBuild.operational(cd,slot))return "§c战役暂停或城市尚未建成";
        if(CampaignSiegeData.get(l).taken.contains(slot))return "§c该城已占领";
        if(b.carrier(l,cd,slot,false))return OperationBoard.CARRIER_NOTICE;
        if(!LandingRules.near(p.getX()-cd.x[slot],p.getZ()-cd.z[slot],cd.radius[slot]))
            return "§c请靠近 "+townName(cd,slot)+"（城心 "+cd.x[slot]+", "+cd.z[slot]+"），"+b.destination();
        if(!FriendGroup.canLand(p))return "§c请下船，在岸上或浅滩站稳后再登陆";
        int left=b.remaining(p.getUUID());
        if(left==0)return "§c本次登陆的步兵已全部派出";
        int made=FriendGroup.land(p,left);
        if(made==0)return "§c前方 4–14 格及身旁没有安全落点，或友军已达上限。未扣名额";
        b.deployed(p.getUUID(),made);
        return "§b[登陆战] "+made+" 人已上岸，剩余 "+(left-made)+" 人。步兵自主攻守。/campaign squad follow 跟随，auto 恢复自主";
    }

    /** Once a second (CampaignRuntime, after CampaignFront.tick). */
    public static void tick(ServerLevel l, CampaignSavedData d) {
        CityAirlift.tick(l,enabled(d));
        if (!enabled(d)) { CampaignBridgehead.clear(); return; }
        CampaignCityData cd = CampaignCityData.get(l);
        CampaignSiegeData sd = CampaignSiegeData.get(l);
        int slots = Math.min(MAX_SLOTS, cd.state.length);
        while (!tankOrders.isEmpty() && d.clock - tankOrders.peekFirst().at > ORDER_TTL) {
            CampaignSiegeTankOrder o = tankOrders.pollFirst();
            RadarAddonMod.LOGGER.info("[Siege] town {} tank order x{} -> sector {} dropped (not taken in 30 s)", o.town, o.count, o.sector);
        }
        while (!infantryOrders.isEmpty() && d.clock - infantryOrders.peekFirst().at > ORDER_TTL) {
            CampaignSiegeInfantryOrder o = infantryOrders.pollFirst();
            RadarAddonMod.LOGGER.info("[Siege] town {} infantry order x{} -> sector {} dropped (not taken in 30 s)", o.town, o.count, o.sector);
        }
        // Observe all groups, including virtual units and towns with no current observer.
        // Leaving the capture radius must not pause or reset the replacement timer.
        java.util.BitSet present=new java.util.BitSet();
        for(CampaignUnit u:d.units.values()){
            if(u.kind!=CampaignKind.HELI || !u.alive())continue;
            int slot=-u.group-GROUP_BASE;
            if(slot>=0 && slot<slots)present.set(slot);
        }
        for(int slot=0;slot<slots;slot++)
            if(sd.helicopter[slot]!=0 || present.get(slot) && airborne(l,slot))
                sd.observeHelicopter(slot,present.get(slot),l.getGameTime());
        forgetGone(l, d, cd, sd, slots);
        chooseMains(cd, sd, slots);
        sd.raid.tick(l,d,cd,sd);
        if(sd.raid.defending(sd.raid.target) && sd.taken.contains(sd.raid.target)){
            int defend=sd.raid.target;
            if(begin(l,d,cd,sd,defend)){sd.taken.remove(defend);sd.fronts.forget(defend);sd.setDirty();}
        }
        watchHealth(l);
        OperationBoard board=OperationBoard.get(l);
        int target=board.active();
        if(target>=0){
            boolean invalid=target>=slots||!board.matches(cd,target)||sd.taken.contains(target);
            if(invalid || !sd.siege.containsKey(target) && board.expired()){
                if(target<slots)finish(l,d,sd,target,false);
                else board.end(target);
                all(l,invalid?"§e[攻城] 目标已变更，计划取消":"§e[攻城] 两小时未占领新区域，计划失败");
                return;
            }
        }
        for (int slot=0;slot<slots;slot++) {
            boolean planned=target==slot;
            if(!planned&&!sd.siege.containsKey(slot)&&!FORCED.contains(slot))continue;
            if(planned && !sd.siege.containsKey(slot)){
                startPlanned(l,d,cd,sd,board,slot,false);
                continue;
            }
            if(!CampaignCityBuild.operational(cd,slot)){
                if(planned)waiting(l,board,slot,"等待建成",CampaignCityBuild.mapStage(cd,slot,l.getGameTime()));
                continue;
            }
            SiegeCity city = city(l,cd, sd, slot);
            if (city == null) {
                if(planned && RETRY_LAND[slot]>0)waiting(l,board,slot,"核对战场","暂时无法恢复安全布局，已保留战况，每 30 秒复核");
                if (FORCED.contains(slot) && begin(l,d,cd,sd,slot)) FORCED.remove(slot);
                continue;
            }
            run(l, d, cd, sd, slot, city);
            if(planned&&!city.won()&&!city.lost)board.phase("争夺中",city.held(),city.sectors);
        }
    }

    private static void startPlanned(ServerLevel l, CampaignSavedData d, CampaignCityData cd,
                                     CampaignSiegeData sd, OperationBoard board, int slot, boolean immediate) {
        if(!CampaignCityBuild.operational(cd,slot)){
            waiting(l,board,slot,"等待建成",CampaignCityBuild.mapStage(cd,slot,l.getGameTime()));
        }else if(begin(l,d,cd,sd,slot,immediate)){
            FORCED.remove(slot);
            board.phase("争夺中",0,CITY[slot].sectors);
        }else if(RETRY_LAND[slot]>0){
            waiting(l,board,slot,"计划取消",NO_LAND);
            board.end(slot);
            RETRY_LAND[slot]=0;
            APPROACH.remove(slot);
        }else if(APPROACH.containsKey(slot)){
            waiting(l,board,slot,"划分城区","正在匹配街道，最多等待 3 秒");
        }else{
            waiting(l,board,slot,"等待部队抵达","你或友军需进入城心 "+cd.x[slot]+", "+cd.z[slot]
                    +" 周围 "+(cd.radius[slot]+IN_TOWN)+" 格内");
        }
    }

    private static void waiting(ServerLevel l,OperationBoard board,int slot,String phase,String detail){
        if(!board.phase(phase,0,0))return;
        RadarAddonMod.LOGGER.info("[Siege] town {} {} · {}",slot,phase,detail);
        UUID owner=board.sponsor();
        ServerPlayer p=owner==null?null:l.getServer().getPlayerList().getPlayer(owner);
        if(p!=null)p.sendSystemMessage(Component.literal("§e[攻城] "+phase+" · "+detail));
    }

    // ---------------- main towns ----------------

    /** A town undone or sited anew loses its siege state and its main-town role. */
    private static void forgetGone(ServerLevel l, CampaignSavedData d, CampaignCityData cd, CampaignSiegeData sd, int slots) {
        for (int s = 0; s < slots; s++) {
            int st = cd.state[s];
            if (st == CampaignCityData.BUILT || st == CampaignCityData.BUILDING) continue;
            boolean known = sd.seeds.containsKey(s) || sd.siege.containsKey(s) || sd.taken.contains(s);
            for (int m : sd.main) known |= m == s;
            if (!known) continue;
            d.air.finish(l,d,s);
            CityAirlift.end(l,s);
            sd.forget(s);
            OperationBoard.get(l).endRewards(s);
            TOWN.remove(s);RECENT_IN.remove(s);
            if (infantry != null) infantry.end(l, s);
            HOUSES.remove(s);
            APPROACH.remove(s);
            SECTORS[s] = null;
            FORMATIONS[s]=null;
            REPLAN[s] = null;
            WANTED[s] = RETRY_LAND[s] = 0;
            CampaignBridgehead.end(s);
            CITY[s] = null;
            RadarAddonMod.LOGGER.info("[Siege] town {} gone (state {}): its siege is forgotten", s, st);
        }
    }

    /** Each zone without a main town gets one as soon as one of its towns stands (then it never changes), except that the capital
     *  takes over its zone's role from a town that is not under siege and not taken. */
    private static void chooseMains(CampaignCityData cd, CampaignSiegeData sd, int slots) {
        boolean[] built = new boolean[slots], cap = new boolean[slots];
        int[] radius = new int[slots];
        for (int s = 0; s < slots; s++) { built[s] = CampaignCityBuild.operational(cd,s); cap[s] = capital(cd, s); radius[s] = cd.radius[s]; }
        for (int zone = 0; zone < ZONES; zone++) {
            List<Integer> mine = new ArrayList<>();
            for (int s = 0; s < slots; s++) if (zoneOf(s) == zone) mine.add(s);
            int[] list = new int[mine.size()];
            for (int i = 0; i < list.length; i++) list[i] = mine.get(i);
            int now = sd.main[zone];
            if (now >= 0 && now < slots) {
                if (cap[now]) continue;
                int c = -1;
                for (int s : list) if (built[s] && cap[s]) c = s;
                if (c < 0 || sd.siege.containsKey(now) || sd.taken.contains(now)) continue;
                sd.main[zone] = c;
                sd.setDirty();
                RadarAddonMod.LOGGER.info("[Siege] zone {} main town is now the capital (town {}), was town {}", zone, c, now);
                continue;
            }
            int pick = SiegeGate.pickMain(list, built, cap, radius);
            if (pick < 0) continue;
            sd.main[zone] = pick;
            sd.setDirty();
            RadarAddonMod.LOGGER.info("[Siege] zone {} main town: town {} (radius {}{})", zone, pick, radius[pick], cap[pick] ? ", capital" : "");
        }
    }

    // ---------------- start ----------------

    private static void maybeStart(ServerLevel l, CampaignSavedData d, CampaignCityData cd, CampaignSiegeData sd, int slot) {
        Vec3 c = centre(cd, slot);
        List<ServerPlayer> in = players(l, d, c, cd.radius[slot] + START_IN);
        if (in.isEmpty()) return;
        int zone = zoneOf(slot);
        boolean capital = capital(cd, slot);
        boolean[] takenZone = new boolean[ZONES];
        for (int z = 0; z < ZONES; z++) takenZone[z] = sd.main[z] >= 0 && sd.taken.contains(sd.main[z]);
        boolean busy = anotherSiege(sd, slot);
        int why = SiegeGate.check(true, capital, takenZone, zone, nearestNodeTaken(d, zone, c), busy);
        if (why != SiegeGate.OK) {
            String words = SiegeGate.words(why);
            if (!words.isEmpty()) for (ServerPlayer p : in) {
                Long last = HINTED.get(p.getUUID());
                if (last != null && d.clock - last < HINT_GAP) continue;
                HINTED.put(p.getUUID(), d.clock);
                p.sendSystemMessage(Component.literal("§e[攻城] " + words));
            }
            return;
        }
        begin(l, d, cd, sd, slot);
    }

    /** Latch the first arrivals before submitting any asynchronous street search. */
    private static double approach(ServerLevel l,CampaignSavedData d,CampaignCityData cd,int slot){
        Vec3 c=centre(cd,slot);
        double[] pick={cd.radius[slot]+IN_TOWN,Double.NaN};
        java.util.function.BiConsumer<Double,Double> candidate=(x,z)->{
            double dist=Math.hypot(x-c.x,z-c.z);
            if(dist<=pick[0]){
                pick[0]=dist;
                pick[1]=Math.atan2(z-c.z,x-c.x);
            }
        };
        for(ServerPlayer p:players(l,d,c,pick[0])){
            Vec3 at=CampaignIntel.playerPos(p);
            candidate.accept(at.x,at.z);
        }
        java.util.function.Consumer<com.yourname.radaraddon.ai.coordination.Participant> ally=p->{
            if(p.owner()!=null)candidate.accept((double)p.x(),(double)p.z());
        };
        // Arrival is independent of squad assignment, footing and the capture tally.
        for(var s:FriendGroup.all(l))if(s.isAlive() && s.level()==l)candidate.accept(s.getX(),s.getZ());
        RegionOrders.remoteGroups(l).ground(ally);
        FriendlyArmor.remoteTanks(l,t->{
            Object hull=VsPhysics.loadedShipById(l,t.ship);
            if(hull==null)return;
            Vec3 at=VsPhysics.worldPos(hull);
            if(CampaignIntel.inWorld(at))candidate.accept(at.x,at.z);
        });
        return pick[1];
    }

    private static boolean begin(ServerLevel l, CampaignSavedData d, CampaignCityData cd, CampaignSiegeData sd, int slot) {
        return begin(l,d,cd,sd,slot,false);
    }

    private static boolean begin(ServerLevel l, CampaignSavedData d, CampaignCityData cd, CampaignSiegeData sd,
                                 int slot, boolean immediate) {
        if(!APPROACH.containsKey(slot)){
            double angle=sd.raid.defending(slot)?0:approach(l,d,cd,slot);
            if(!Double.isFinite(angle))return false;
            startLayout(sd,slot,angle);
        }
        if(l.getGameTime()<RETRY_LAND[slot])return false;
        SiegeSectors sec = sectors(l,d,cd,sd,slot,immediate);
        if (sec == null) return false;
        SiegeCity city = SiegeCity.of(slot, capital(cd, slot), sec, cd.x[slot], cd.z[slot], cd.seed[slot]);
        city.conquest=!sd.raid.defending(slot);
        APPROACH.remove(slot);
        CITY[slot] = city;
        OperationBoard.get(l).beginRewards(slot);
        TOWN.remove(slot);RECENT_IN.remove(slot);
        sd.siege.put(slot, city.pack());
        sd.setDirty();
        if(sd.raid.defending(slot)){
            for(var cap:city.cap){cap.holder=SiegeCapture.OURS;cap.v=1;}
            sd.siege.put(slot,city.pack());
            all(l,"§c[守城] "+townName(cd,slot)+" 遭到反攻，守住至少一个街区 30 分钟");
            return true;
        }
        all(l,"§c[攻城] "+townName(cd,slot)+" · "+city.sectors+" 个中立据点，每 5 秒每点计 1 分，30 分钟决胜");
        RadarAddonMod.LOGGER.info("[Siege] town {} (zone {}) siege begins: {} sectors {}", slot, zoneOf(slot), sec.zones.size(), sec.zones);
        return true;
    }

    static void startLayout(CampaignSiegeData sd,int slot,double angle){
        APPROACH.put(slot,angle);
        FORMATIONS[slot]=null;SECTORS[slot]=null;WANTED[slot]=RETRY_LAND[slot]=0;
        REPLAN[slot]=null;
        sd.seeds.remove(slot);
    }

    public static boolean posts(ServerLevel l,int slot){
        var b=OperationBoard.get(l);return b.active()!=slot||"地面战".equals(b.mode());
    }
    public static UUID remoteSponsor(ServerLevel l,int slot){
        var b=OperationBoard.get(l);return b.active()==slot?b.sponsor():null;
    }
    public static CityDefense defense(ServerLevel l,int slot){
        if(slot<0)return null;
        CityDefense pair=OperationBoard.get(l).defense(slot);
        return pair==null && battle(slot)!=null?CityDefense.forSite(slot,CampaignCityData.get(l).seed[slot]):pair;
    }
    private static boolean includes(ServerLevel l,int slot,CityCorps corps){
        CityDefense pair=defense(l,slot);
        return pair!=null && pair.has(corps);
    }
    public static boolean motorized(ServerLevel l,int slot){return includes(l,slot,CityCorps.MOTORIZED);}
    public static boolean mechanized(ServerLevel l,int slot){return includes(l,slot,CityCorps.MECHANIZED);}
    public static boolean airborne(ServerLevel l,int slot){return includes(l,slot,CityCorps.AIR_ASSAULT);}
    public static boolean bionic(ServerLevel l,int slot){return includes(l,slot,CityCorps.BIONIC);}

    public static int limit(ServerLevel l,int town){
        if(CampaignNuke.phase(l,town)==1)return 0;
        CityDefense pair=defense(l,town);
        int raw=infantryLimit(town);
        return pair==null?raw:pair.total(raw);
    }
    public static int room(ServerLevel l,int town,CityCorps corps){
        CityDefense pair=defense(l,town);
        if(pair==null)return 0;
        var remote=RegionOrders.remoteGroups(l);
        int offscreen=remote.corps(town,corps.template().order);
        if(corps==CityCorps.BIONIC)offscreen+=remote.corps(town,SquadTemplate.ASH_FOG_WALKER.order);
        return pair.quota(infantryLimit(town),corps)-SiegeInfantry.alive(town,corps)-offscreen;
    }
    /** Count both representations at queue time and when a delayed order finally reaches a free cell. */
    public static int room(ServerLevel l,int town,CityCorps corps,SquadTemplate t){
        int free=room(l,town,corps);
        if(corps!=CityCorps.BIONIC || free<=0)return free;
        int quota=defense(l,town).subquota(infantryLimit(town),t);
        return Math.min(free,quota-SiegeInfantry.aliveOrder(town,t.order)-RegionOrders.remoteGroups(l).corps(town,t.order));
    }
    private static void squad(int slot,SiegeSectors sec,int sector,SquadTemplate t,long clock){
        SiegeZone z=sec.zones.get(sector);
        infantryOrders.addLast(new CampaignSiegeInfantryOrder(slot,t.order,t.size(),sector,z.x+.5,z.z+.5,clock));
    }
    public static boolean jointGarrison(ServerLevel l,int slot,SiegeSectors sec,Iterable<int[]> groups,long clock){
        CityDefense pair=defense(l,slot);
        if(pair==null)return false;
        List<Integer> sectors=new java.util.ArrayList<>();
        for(int[] group:groups)if(group[0]>=0 && group[0]<sec.zones.size())sectors.add(group[0]);
        if(sectors.isEmpty())return true;
        int raw=infantryLimit(slot),next=0;
        // Interleave complete squads so one corps cannot consume all the opening spawn slots.
        for(int i=0;i<6;i++){
            boolean added=false;
            for(CityCorps corps:List.of(pair.first,pair.second)){
                if((i+1)*corps.strength()>pair.quota(raw,corps))continue;
                int sector=sectors.get(next++%sectors.size());
                squad(slot,sec,sector,corps.template(),clock);
                if(corps==CityCorps.BIONIC)squad(slot,sec,sector,SquadTemplate.ASH_FOG_WALKER,clock);
                added=true;
            }
            if(!added)break;
        }
        return true;
    }

    public static void supportNotice(ServerLevel l,int slot){
        if(!motorized(l,slot)||!besieged(slot))return;
        CampaignCityData cd=CampaignCityData.get(l);
        for(ServerPlayer p:players(l,CampaignSavedData.get(l),centre(cd,slot),cd.radius[slot]+IN_TOWN))
            p.sendSystemMessage(Component.literal("§6[攻城] "+townName(cd,slot)+" · 敌方摩托化部队已呼叫火炮支援"));
    }

    private static void requestVehicle(ServerLevel l,CampaignSavedData d,int slot,SiegeCity city,SiegeSectors sec){
        OperationBoard board=OperationBoard.get(l);
        CityDefense pair=defense(l,slot);
        if(pair==null)return;
        int live=CampaignSiegeTanks.BOARD.liveTanks(slot);
        if(pair.has(CityCorps.MECHANIZED) && live>=pair.vehicleCap()-1 && !city.foe.heavy(city))return;
        int open=(pair.has(CityCorps.MECHANIZED)?
                (board.guardReady(0,d.clock) && d.clock>=d.heavy.due(slot,"n1000")?1:0)+(board.guardReady(1,d.clock)?1:0):0)
                +(pair.has(CityCorps.BIONIC) && board.guardReady(0,d.clock) && d.heavy.free(l,d,slot,"s50")?1:0)
                +(pair.has(CityCorps.MOTORIZED)?
                  (board.motorWait(d.clock,0)==0?1:0)+(board.motorWait(d.clock,1)==0?1:0):0);
        if(open==0 || live>=pair.vehicleCap()
                ||tankOrders.stream().anyMatch(o->o.town==slot)
                ||CampaignSiegeTanks.BOARD.pending().stream().anyMatch(o->o.zone==slot))return;
        int sector=city.foe.focus;
        if(sector<0 || city.foe.escortCount()==0 || city.clock<city.foe.nextArmor)return;
        SiegeZone t=sec.zones.get(sector);
        tankOrders.addLast(new CampaignSiegeTankOrder(slot,1,sector,t.x+.5,t.z+.5,d.clock));
        city.foe.nextArmor=city.clock+Math.max(1,CampaignSiegeData.frontInterval(l,slot,false,360)/20.0);
    }

    /** Cancel hostile activity without ending the siege, changing sector ownership or removing friendly posts. */
    static void fallout(ServerLevel l,CampaignSavedData d,int slot){
        CityAirlift.end(l,slot);
        d.air.suspend(l,d,slot);
        for(CampaignUnit u:d.units.values())if(u.group==group(slot)&&u.alive()&&u.kind.mobile()){
            u.task="RETURN";u.hostile=null;
        }
        tankOrders.removeIf(o->o.town==slot);
        SiegeInfantry.suppress(l,slot);
    }

    /** Restore the layout and the score together before the first tick after a reload. */
    private static SiegeCity city(ServerLevel l,CampaignCityData cd, CampaignSiegeData sd, int slot) {
        if (CITY[slot] != null) return CITY[slot];
        int[] saved = sd.siege.get(slot);
        if (saved == null || l.getGameTime()<RETRY_LAND[slot]) return null;
        SiegeSectors sec = cutFromSeeds(l,sd,cd,slot);
        if(sec==null){
            RETRY_LAND[slot]=l.getGameTime()+600;
            LAYOUT_LOG.warn("[Siege] town {} cannot restore on dry land, retaining saved battle",slot);
            return null;
        }
        RETRY_LAND[slot]=0;
        SiegeCity city = SiegeCity.of(slot, capital(cd, slot), sec, cd.x[slot], cd.z[slot], cd.seed[slot]);
        city.conquest=!sd.raid.defending(slot);
        if(!city.restore(saved,sec.layout)){
            LAYOUT_LOG.warn("[Siege] town {} incompatible battle data, preserving saved state",slot);
            RETRY_LAND[slot]=l.getGameTime()+600;
            SECTORS[slot]=null;
            FORMATIONS[slot]=null;
            return null;
        }
        sd.siege.put(slot,city.pack());
        saveLayout(sd,slot,sec);
        if(!city.conquest)CampaignBridgehead.restored(slot,cd.seed[slot],city);
        CITY[slot] = city;
        if (!HOUSES.containsKey(slot)) {
            CityPlan plan = CampaignCityBuild.planOf(slot);
            indexHouses(slot, plan == null ? requestPlan(cd,slot) : CompletableFuture.completedFuture(plan));
        }
        return city;
    }

    // A late street map can still populate the house index, never move live objectives.
    static SiegeSectors sectors(ServerLevel level,CampaignSavedData d, CampaignCityData cd, CampaignSiegeData sd,
                                int slot, boolean immediate) {
        if (SECTORS[slot] != null || sd.seeds.containsKey(slot)) return cutFromSeeds(level,sd,cd,slot);
        CityPlan plan = CampaignCityBuild.planOf(slot);
        if (plan == null && REPLAN[slot] == null) {
            WANTED[slot] = d.clock;
            REPLAN[slot] = requestPlan(cd,slot);
        }
        CompletableFuture<CityPlan> pending = REPLAN[slot];
        if (plan == null && pending != null) {
            if (!immediate && !pending.isDone() && d.clock - WANTED[slot] < PLAN_WAIT) return null;
            if (pending.isDone()) {
                try {
                    plan = pending.join();
                    if(plan==null)pending=null;
                }
                catch (RuntimeException e) {
                    LAYOUT_LOG.warn("[Siege] town {} street plan failed, using terrain survey",slot,e);
                    pending = null;
                }
            } else if (!immediate) {
                LAYOUT_LOG.warn("[Siege] town {} street plan pending for {} ticks, using terrain survey",slot,d.clock-WANTED[slot]);
            }
        }
        SiegeSectors sec=survey(level,cd,sd,slot,plan);
        if(sec==null && pending!=null && !pending.isDone() && d.clock-WANTED[slot]<PLAN_WAIT)return null;
        REPLAN[slot]=null;
        if(sec==null){
            LAYOUT_LOG.warn("[Siege] town {} lacks safe connected land for objectives and bases",slot);
            if(level!=null){
                RETRY_LAND[slot]=level.getGameTime()+600;
                if(FORCED.remove(slot))all(level,"§e[攻城] "+NO_LAND);
            }
            return null;
        }
        RETRY_LAND[slot]=0;
        saveLayout(sd,slot,sec);
        indexHouses(slot,plan == null ? pending : CompletableFuture.completedFuture(plan));
        return sec;
    }

    private static CompletableFuture<CityPlan> requestPlan(CampaignCityData cd, int slot) {
        try { return CampaignCityBuild.replan(cd,slot); }
        catch (RuntimeException e) {
            LAYOUT_LOG.warn("[Siege] town {} cannot request street map, using terrain survey",slot,e);
            return null;
        }
    }

    private static void saveLayout(CampaignSiegeData sd,int slot,SiegeSectors sec) {
        SECTORS[slot]=sec;
        sd.seeds.put(slot,SiegeSeeds.pack(sec.zones));
        sd.setDirty();
    }

    private static SiegeSectors survey(ServerLevel level,CampaignCityData cd,CampaignSiegeData sd,int slot,CityPlan plan){
        int cx=cd.x[slot],cz=cd.z[slot],r=cd.radius[slot];
        int[] state=sd.siege.get(slot);
        var blue=SiegeCity.savedBase(state,true);
        var red=SiegeCity.savedBase(state,false);
        double angle=APPROACH.getOrDefault(slot,0d),range=r;
        if(blue!=null){
            angle=Math.atan2((double)blue.z-cz,(double)blue.x-cx);
        }else if(level!=null){
            OperationBoard board=OperationBoard.get(level);
            if(board.landing(slot)){
                var shore=board.shore(cd,slot);
                if(shore!=null){
                    double dx=shore.getInt("shoreX")-cx,dz=shore.getInt("shoreZ")-cz;
                    if(dx!=0 || dz!=0){angle=Math.atan2(dz,dx);range=Math.hypot(dx,dz);}
                }
            }
        }
        var ground=new SiegeGround(level,cd,slot,plan);
        var saved=SiegeSeeds.unpack(sd.seeds.get(slot));
        var layout=SiegeSeeds.layout(ground,cx,cz,r,angle,range,saved,blue,red,SiegeCity.savedCount(state));
        if(layout==null)return null;
        var sectors=SiegeSectors.circles(layout);
        FORMATIONS[slot]=new SiegeFormation(sectors,ground);
        return sectors;
    }

    static SiegeSectors cutFromSeeds(ServerLevel level,CampaignSiegeData sd,CampaignCityData cd,int slot) {
        if(SECTORS[slot]!=null)return SECTORS[slot];
        return SECTORS[slot]=survey(level,cd,sd,slot,CampaignCityBuild.planOf(slot));
    }

    private static boolean anotherSiege(CampaignSiegeData sd, int slot) {
        for (int s : sd.siege.keySet()) if (s != slot && !sd.taken.contains(s)) return true;
        return false;
    }

    /** The node nearest the town is taken: its stronghold captured (or the nearest point is a captured stronghold); a zone with no
     *  node at all counts as taken. */
    static boolean nearestNodeTaken(CampaignSavedData d, int zone, Vec3 c) {
        double best = Double.MAX_VALUE;
        boolean taken = true;
        for (CampaignNode n : d.nodes.values()) {
            if (n.zone != zone || n.nuked || !Double.isFinite(n.pos.lengthSqr())) continue;
            double dist = CampaignFront.flat(n.pos, c);
            if (dist < best) {
                best = dist;
                CampaignSite s = CampaignFront.siteOfNode(d, n.id);
                taken = s != null && s.state == CampaignSite.CAPTURED;
            }
        }
        for (CampaignSite s : d.sites) {
            if (s.zone != zone || s.state != CampaignSite.CAPTURED || s.pos == null) continue;
            double dist = CampaignFront.flat(s.pos, c);
            if (dist < best) { best = dist; taken = true; }
        }
        return taken;
    }

    // ---------------- the running siege ----------------

    private static void defenseStep(ServerLevel l,CampaignSavedData d,CampaignSiegeData sd,int slot,SiegeCity city,SiegeSectors sec,SiegeTally tally,int live){
        var raid=sd.raid;
        int left=raid.remaining--;
        int phase=CampaignNuke.phase(l,slot);
        city.clock++;
        int lost=0;
        for(int k=0;k<city.sectors;k++){
            var cap=city.cap[k];
            int old=cap.holder;
            cap.step(tally.players[k],tally.enemies[k],SiegeCapture.BASE,1);
            if(cap.holder==SiegeCapture.FOE){
                lost++;
                if(phase==0 && old!=cap.holder && live<3 && tankOrders.size()<4){
                    var z=sec.zones.get(k);
                    tankOrders.addLast(new CampaignSiegeTankOrder(slot,1,k,z.x+.5,z.z+.5,d.clock));live++;
                }
            }
        }
        if(lost==city.sectors || left<=1){
            boolean won=lost<city.sectors;
            raid.end(sd,won,d.clock);
            finish(l,d,sd,slot,won);
            if(!won) DispatchWire.town(l,slot,"lost","敌军反攻部队","占领全部街区，城市失守");
            all(l,won?"§a[守城] 反攻结束，防守成功":"§c[守城] 城市失守");
            return;
        }
        if(phase!=1 && left%(phase==2?180:90)==0 && infantry!=null){
            int available=Math.max(0,city.infantryCap-com.yourname.radaraddon.campaign.soldier.SiegeInfantry.alive(slot)-RegionOrders.remote(l,null,slot));
            for(var q:infantryOrders)if(q.town==slot)available-=q.count;
            for(int j=0;j<6 && available>=5;j++){
                int k=(left/90+j*city.sectors/6)%city.sectors;
                var z=sec.zones.get(k);
                var template=SquadTemplate.common(left/90+j);
                int count=template.roster(0).length;
                if(count>available)continue;
                var cd=CampaignCityData.get(l);
                double angle=(j+(left/90)*.19)*Math.PI/3;
                double radius=cd.radius[slot]+60;
                Vec3 approach=new Vec3(cd.x[slot]+radius*Math.cos(angle),z.level,cd.z[slot]+radius*Math.sin(angle));
                RegionOrders.remoteGroups(l).wave(l,slot,approach,new Vec3(z.x+.5,z.level,z.z+.5),template);
                available-=count;
            }
            if(phase==0 && left%450==0)for(int k=0;k<city.sectors;k++)if(city.cap[k].holder==SiegeCapture.OURS){
                d.air.take(l,d,slot,k,sec.zones.get(k));break;
            }
        }
        com.yourname.radaraddon.campaign.soldier.SiegePosts.step(l,slot,sec,city,players(l,d,centre(CampaignCityData.get(l),slot),CampaignCityData.get(l).radius[slot]+NEAR),d.clock);
        sd.siege.put(slot,city.pack());sd.setDirty();
    }

    private static void run(ServerLevel l, CampaignSavedData d, CampaignCityData cd, CampaignSiegeData sd, int slot, SiegeCity city) {
        SiegeSectors sec = SECTORS[slot];
        Vec3 c = centre(cd, slot);
        int r = cd.radius[slot];
        Map<UUID, Integer> town = TOWN.computeIfAbsent(slot, k -> new HashMap<>());
        List<Map<UUID, Integer>> recent = RECENT_IN.get(slot);
        var board=OperationBoard.get(l);
        if (recent == null || recent.size() != city.sectors) {
            recent = new ArrayList<>();
            for (int i = 0; i < city.sectors; i++) recent.add(new HashMap<>());
            RECENT_IN.put(slot, recent);
            board.credits(slot,town,recent,false);
        }

        SiegeTally tally = new SiegeTally(city.sectors);
        List<ServerPlayer> near = players(l, d, c, r + NEAR), inTown = new ArrayList<>();
        List<Map<UUID,Integer>> where=new ArrayList<>();
        for(int k=0;k<city.sectors;k++)where.add(new HashMap<>());
        Map<UUID,Integer> here=new HashMap<>();
        java.util.function.Consumer<com.yourname.radaraddon.ai.coordination.Participant> credit=p->{
            if(p.owner()==null || com.yourname.radaraddon.campaign.soldier.SiegePosts.fieldOwner(slot,p.owner()))return;
            int k=sec.at((int)Math.floor(p.x()),(int)Math.floor(p.z()));
            if(k<0||k>=city.sectors)return;
            where.get(k).merge(p.owner(),p.size(),Integer::sum);
            here.merge(p.owner(),p.size(),Integer::sum);
        };
        com.yourname.radaraddon.campaign.soldier.RegionSquads.ground(l,credit);
        RegionOrders.remoteGroups(l).ground(credit);
        for (ServerPlayer p : near) {
            Vec3 at = CampaignIntel.playerPos(p);
            if (CampaignFront.flat(at, c) <= r + IN_TOWN) { inTown.add(p); here.merge(p.getUUID(),1,Integer::sum); }
            int s = SiegeTally.sectorOf(sec, at.x, at.y, at.z, ground(l, at), CampaignIntel.airborne(l, p));
            if (s >= 0) { tally.players[s]++; where.get(s).merge(p.getUUID(),1,Integer::sum); }
        }
        for (int i = 0; i < city.sectors; i++) {
            final int sector = i;
            Map<UUID, Integer> m = recent.get(sector);
            var present=where.get(sector);
            present.forEach((id,n)->m.merge(id,n,(a,b)->Math.min(RECENT*32,a+b)));
            m.replaceAll((u,v)->present.containsKey(u)?v:v-Math.max(1,(v+RECENT-1)/RECENT));
            m.values().removeIf(v -> v <= 0);
        }
        here.forEach((id,n)->town.merge(id,n,Integer::sum));
        board.credits(slot,town,recent,true);
        int liveTanks=0,contact=0;
        int[] ourArmor=new int[city.sectors],theirArmor=new int[city.sectors];
        Set<Long> counted=new HashSet<>();
        FriendlyArmor.remoteTanks(l,t->{
            if(!counted.add(t.ship))return;
            Object hull=VsPhysics.loadedShipById(l,t.ship);
            if(hull!=null)armor(l,sec,VsPhysics.worldPos(hull),t.model,tally.players,ourArmor);
        });
        FriendlyArmor.remoteFront(l,t->{
            if(!counted.add(t.id))return;
            Object hull=VsPhysics.loadedShipById(l,t.id);
            if(hull!=null)armor(l,sec,VsPhysics.worldPos(hull),t.model,tally.enemies,theirArmor);
        });
        for (CampaignUnit u : d.units.values()) {
            if (!u.alive()) continue;
            if (u.kind == CampaignKind.ARMOR && CampaignFront.flat(u.pos, c) <= r + NEAR) {
                liveTanks++;
                if(!u.awaitingLift && !u.shell && (u.live() && counted.add(u.shipId)
                        || u.shipId==0 && "VIRTUAL".equals(u.representation)))
                    armor(l,sec,u.pos,u.blueprint,tally.enemies,theirArmor);
            }
            if ((u.kind == CampaignKind.ARMOR && u.live() || u.group == group(slot)) && touches(u.pos, near)) contact++;
        }
        city.infantryCap = SiegeDirector.scaled((int)d.config.get("siege_infantry_cap"), inTown.size());
        if (infantry != null) { infantry.count(l, slot, sec, tally); contact += infantry.contact(l, slot, CONTACT); }   // S8 soldiers count as enemies in their sectors and as contact

        RegionOrders.remoteGroups(l).tally(l,slot,sec,tally);
        if(OperationBoard.get(l).landing(slot) && d.clock%100==0){
            boolean carrier=!inTown.isEmpty() && board.carrier(l,cd,slot,false);
            for(ServerPlayer p:inTown){
                Vec3 pos=CampaignIntel.playerPos(p);
                SiegeZone next=null;
                double best=Double.POSITIVE_INFINITY;
                for(int i=0;i<city.sectors;i++){
                    if(city.cap[i].holder==SiegeCapture.OURS)continue;
                    SiegeZone z=sec.zones.get(i);
                    double distance=Math.hypot(pos.x-z.x,pos.z-z.z);
                    if(distance<best){best=distance;next=z;}
                }
                if(next!=null){
                    String hint="§b[登陆] "+city.held()+"/"+city.sectors+"  §f"+next.name()+"  "+(int)best+" m  X "+next.x+" Z "+next.z;
                    if(carrier)hint+="  §e航母驻军投放中";
                    else if(board.remaining(p.getUUID())==LandingRules.PARTY)hint+="  §e/campaign squad land";
                    p.displayClientMessage(Component.literal(hint),true);
                }
            }
        }
        LAST_P[slot] = tally.players;
        LAST_E[slot] = tally.enemies;
        if(sd.raid.defending(slot)){
            CampaignBridgehead.end(slot);
            defenseStep(l,d,sd,slot,city,sec,tally,liveTanks);
            return;
        }
        boolean fighting=java.util.Arrays.stream(tally.players).sum()>0;
        city.step(tally.players,tally.enemies,fighting||!inTown.isEmpty(),fighting||!near.isEmpty(),1);
        if(city.lost){
            events(l,d,cd,slot,city,sec,recent,here,town);
            all(l,"§c[攻城] "+townName(cd,slot)+" · "+city.scoreOurs+" : "+city.scoreFoe+"，进攻失利");
            finish(l,d,sd,slot,false);
            return;
        }
        com.yourname.radaraddon.campaign.soldier.SiegeAtmosphere.observe(l,slot,city,sec,tally,contact);
        if(!city.won()&&board.active()==slot){
            board.carrier(l,cd,slot,true);
            if(board.sponsor()!=null&&"空降作战".equals(board.mode())){
                int wave=l.random.nextInt(city.sectors);
                SiegeZone zone=sec.zones.get(wave);
                int room=com.yourname.radaraddon.campaign.soldier.RegionSquads.room(l,board.sponsor());
                if(room>0)CampaignLift.reinforce(l,slot,board.sponsor(),new Vec3(zone.x+.5,zone.level,zone.z+.5),
                        Math.min(room,10),CampaignSiegeData.frontInterval(l,slot,true,6000));
            }
        }
        if (events(l, d, cd, slot, city, sec, recent, here, town)) {
            String victors=DispatchWire.unit(l,town,"我方攻城部队");
            finish(l, d, sd, slot, true);
            DispatchWire.town(l,slot,"city",victors,"解放城区，接管机场");
            return;
        }
        direct(l,d,cd,city,sec,tally,ourArmor,theirArmor,inTown,contact);
        steer(l,d,slot,c,inTown);
        airTrace(l,d,slot);
        sd.siege.put(slot, city.pack());
        sd.setDirty();
    }

    /** Pays and announces the town's events of the last step (or forced take); true when the town was won. recent: per sector, who
     *  was there lately (take rewards); here: who is in town (holding); town: seconds in town this siege (the win's pool). */
    private static boolean events(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int slot, SiegeCity city, SiegeSectors sec,
                                  List<Map<UUID, Integer>> recent, Map<UUID, Integer> here, Map<UUID, Integer> town) {
        boolean won = false;
        for (int[] ev : city.events) {
            switch (ev[0]) {
                case SiegeCity.EV_TAKE: {
                    int s = ev[1];
                    OperationBoard.get(l).firstTake(slot,s);
                    DispatchWire.town(l,slot,"advance",DispatchWire.unit(l,recent.get(s),"我方突击队"),
                            "推进至"+sec.zones.get(s).name());
                    if(CampaignNuke.phase(l,slot)==0)d.air.take(l,d,slot,s,sec.zones.get(s));
                    pay(l,d,slot,"take:"+s,Math.round(city.clock),recent.get(s),ev[2]);
                    all(l, "§9[攻城] " + townName(cd, slot) + "：拿下" + sec.zones.get(s).name() + (ev[2] > 0 ? "（+" + ev[2] + " 券）" : ""));
                    RadarAddonMod.LOGGER.info("[Siege] town {} sector {} taken ({} cheques)", slot, s, ev[2]);
                    break;
                }
                case SiegeCity.EV_LOST:
                    DispatchWire.town(l,slot,"retreat","敌军","反夺"+sec.zones.get(ev[1]).name());
                    all(l, "§c[攻城] " + townName(cd, slot) + "：" + sec.zones.get(ev[1]).name() + " 失守");
                    RadarAddonMod.LOGGER.info("[Siege] town {} sector {} lost", slot, ev[1]);
                    break;
                case SiegeCity.EV_HOLD:
                    pay(l,d,slot,"hold",Math.round(city.clock),here,ev[2]);
                    break;
                case SiegeCity.EV_WIN:
                    pay(l,d,slot,"win",Math.round(city.clock),town,ev[2]);
                    won = true;
                all(l,"§9[攻城] "+townName(cd,slot)+" · "+city.scoreOurs+" : "+city.scoreFoe+"，城区与机场易主（+"+ev[2]+" 券）");
                    RadarAddonMod.LOGGER.info("[Siege] town {} taken for good ({} cheques)", slot, ev[2]);
                    break;
                default:
            }
        }
        return won;
    }

    /** The siege of a town ends: won (the town is the players' for good) or stopped (/campaign siege end: the town stays the
     *  enemy's and can be attacked again). Its aircraft go home, its soldiers and pending orders go, its guns' wear is forgotten. */
    private static void finish(ServerLevel l, CampaignSavedData d, CampaignSiegeData sd, int slot, boolean won) {
        d.air.finish(l,d,slot);
        CityAirlift.end(l,slot);
        CampaignLift.endTown(l,slot);
        OperationBoard.get(l).end(slot);
        APPROACH.remove(slot);
        REPLAN[slot]=null;
        WANTED[slot]=RETRY_LAND[slot]=0;
        if (won && sd.taken.add(slot)) sd.fronts.capture(slot);
        sd.territory.sync(sd);
        sd.interceptor[slot]=0;
        for(var u:d.units.values())if(u.group==group(slot))AIR_CONTACTS.remove(u.id);
        sd.siege.remove(slot);
        sd.setDirty();
        com.yourname.radaraddon.campaign.soldier.FieldWorks.finish(l,slot);
        HOUSES.remove(slot);
        CampaignBridgehead.end(slot);
        CITY[slot] = null;
        SECTORS[slot]=null;
        FORMATIONS[slot]=null;
        TOWN.remove(slot);
        RECENT_IN.remove(slot);
        FORCED.remove(slot);
        ORDERS.remove(slot);
        LAST_P[slot] = null;
        LAST_E[slot] = null;
        tankOrders.removeIf(o -> o.town == slot);
        infantryOrders.removeIf(o -> o.town == slot);
        for (CampaignUnit u : d.units.values()) if (u.group == group(slot) && u.alive()) { u.task = "RETURN"; u.hostile = null; }
        if(infantry!=null)infantry.end(l,slot);
        SiegeInfantry.suppress(l,slot);
        SiegeInfantry.clear(slot);
        AirSupportOps.endCity(l,slot);
        CampaignSiegeTanks.escort(l,d,slot,null,null);
        CampaignCityFlak.forget(slot);
    }

    /** Per siege aircraft: seconds it has had no player to go for (it goes home after IDLE_HOME). */
    private static final Map<UUID, Integer> IDLE = new HashMap<>();
    static final int IDLE_HOME = 180;

    /** The assigned point remains a valid destination with no player in the pilot's sights. */
    private static void steer(ServerLevel l,CampaignSavedData d,int slot,Vec3 c,List<ServerPlayer> inTown){
        SiegeCity city=battle(slot);
        if(city==null || city.foe.focus<0)return;
        Vec3 aim=point(slot,city.foe.focus);
        for(CampaignUnit u:d.units.values()){
            if(u.group!=group(slot) || !u.alive() || !u.kind.mobile())continue;
            if(interceptor(u))continue;
            if(!"REINFORCE".equals(u.task) && !"ENGAGE".equals(u.task) && !"INVESTIGATE".equals(u.task))continue;
            boolean air=AirCorps.AA.equals(u.blueprint);
            ServerPlayer pick=null;
            double best=air?city.cityRadius+NEAR:75;
            for(ServerPlayer p:inTown){
                if(CampaignIntel.airborne(l,p)!=air)continue;
                double gap=CampaignFront.flat(CampaignIntel.playerPos(p),air?c:aim);
                if(gap<best){pick=p;best=gap;}
            }
            Vec3 target=pick==null?aim:CampaignIntel.playerPos(pick);
            if(pick==null && !air && city.foe.armorTarget!=0){
                target=new Vec3(city.foe.armorX,city.foe.armorY,city.foe.armorZ);
                pick=null;
            }
            u.hostile=pick==null?null:pick.getUUID();
            u.lastKnown=target;
            u.lastSeen=d.clock;
            if(u.pos.distanceTo(target)>250)u.task="REINFORCE";
            CampaignAiPilots.direct(u,target,air || pick!=null?0:city.foe.armorTarget);
        }
    }

    private static boolean touches(Vec3 at, List<ServerPlayer> players) {
        for (ServerPlayer p : players) if (CampaignIntel.playerPos(p).distanceTo(at) <= CONTACT) return true;
        return false;
    }

    /** A town the players took for good (S4b: its anti-aircraft guns stay silent). */
    public static boolean taken(ServerLevel l, int slot) {
        return CampaignSiegeData.get(l).taken.contains(slot);
    }

    /** The zone's main town slot, -1 none yet (S4b: only main towns' and the capital's guns fire). */
    public static int mainOf(ServerLevel l, int zone) {
        return zone >= 0 && zone < ZONES ? CampaignSiegeData.get(l).main[zone] : -1;
    }

    /** A town siege is running (city_siege on, a siege saved and not won): a queued stronghold waits (CampaignFront.free). */
    public static boolean anyActive(ServerLevel l, CampaignSavedData d) {
        if (!enabled(d)) return false;
        CampaignSiegeData sd = CampaignSiegeData.get(l);
        if(OperationBoard.get(l).active()>=0)return true;
        for (int s : sd.siege.keySet()) if (!sd.taken.contains(s)) return true;
        return false;
    }

    /** Who holds sector {@code sector} of the town under siege (SiegeCapture.FOE / NEUTRAL / OURS), or {@link #NO_SIEGE} when the town
     *  is not under siege or the sector does not exist. Read-only (S8 spawns soldiers on enemy-held ground first). */
    public static int holder(int slot, int sector) {
        SiegeCity c = slot >= 0 && slot < MAX_SLOTS ? CITY[slot] : null;
        return c == null || c.won() || sector < 0 || sector >= c.sectors ? NO_SIEGE : c.cap[sector].holder;
    }

    public static final int NO_SIEGE = -2;

    public static int infantryLimit(int slot) {
        if (!besieged(slot)) return 0;
        if(CITY[slot].conquest)return CITY[slot].infantryCap;
        int enemy = 0;
        for (SiegeCapture cap : CITY[slot].cap) if (cap.holder == SiegeCapture.FOE) enemy++;
        return enemy <= 1 ? 0 : CITY[slot].infantryCap;
    }

    public static boolean quietSector(int slot, int sector) {
        if (holder(slot,sector) == NO_SIEGE) return false;
        int[] occupants = LAST_P[slot];
        return CITY[slot].cap[sector].status == SiegeCapture.IDLE
                && (occupants == null || sector >= occupants.length || occupants[sector] == 0);
    }

    /** Read the public objective state, never enemy positions. This does not award a capture or load chunks. */
    public static Vec3 friendlyPoint(ServerLevel level, Vec3 from, Vec3 previous, boolean reserve,
                                     java.util.Set<Long> assigned, int homeTown) {
        if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return null;
        double best = Double.POSITIVE_INFINITY;
        Vec3 choice = null;
        for (int slot = 0; slot < MAX_SLOTS; slot++) {
            if (homeTown >= 0 && homeTown != slot) continue;
            SiegeSectors sectors = sectorsOf(slot);
            if (sectors == null) continue;
            SiegeCity city = CITY[slot];
            for (int i = 0; i < Math.min(city.sectors, sectors.zones.size()); i++) {
                SiegeZone zone = sectors.zones.get(i);
                SiegeCapture cap = city.cap[i];
                boolean threatened = cap.v < 1 || cap.status == SiegeCapture.CONTESTED || cap.status == SiegeCapture.BLOCKED;
                double x = zone.x + .5, z = zone.z + .5;
                double cost = com.yourname.radaraddon.campaign.soldier.FriendRules.objectiveCost(
                        Math.hypot(x-from.x,z-from.z), cap.holder == SiegeCapture.OURS, threatened, reserve,
                        assigned.contains(net.minecraft.core.BlockPos.asLong(zone.x,0,zone.z)),
                        previous != null && previous.x == x && previous.z == z);
                if (cost >= best || level.getChunkSource().getChunkNow(zone.x >> 4, zone.z >> 4) == null
                        || !level.getWorldBorder().isWithinBounds(new net.minecraft.core.BlockPos(zone.x,0,zone.z))) continue;
                best = cost;
                choice = new Vec3(x, zone.level, z);
            }
        }
        return choice;
    }

    /** PL-016 S5: the sectors of the town under siege (null when not under siege or not cut yet). Read-only. */
    public static SiegeSectors sectorsOf(int slot) {
        return besieged(slot) ? SECTORS[slot] : null;
    }

    /**
     * PL-016 S5: the town's siege is running by the save - city_siege on, a siege saved for the town and the town not taken. Unlike
     * {@link #besieged} it also holds before the first tick after a reload.
     */
    public static boolean running(ServerLevel l, CampaignSavedData d, int slot) {
        if (!enabled(d) || slot < 0 || slot >= MAX_SLOTS) return false;
        CampaignSiegeData sd = CampaignSiegeData.get(l);
        return sd.siege.containsKey(slot);
    }

    private static final java.util.Map<Integer,CompletableFuture<SiegeHouses>> HOUSES = new java.util.HashMap<>();

    static CompletableFuture<SiegeHouses> buildingIndex(int slot){return HOUSES.get(slot);}

    private static void indexHouses(int slot, CompletableFuture<CityPlan> plan) {
        if (plan == null || HOUSES.containsKey(slot)) return;
        HOUSES.put(slot, plan.thenApplyAsync(SiegeHouses::new, CampaignCityBuild.pool()).exceptionally(e -> {
            LAYOUT_LOG.warn("[Siege] no house map for {}", slot, e);
            return null;
        }));
    }

    static SiegeHouses houses(int x, int z) {
        for (var entry : HOUSES.entrySet()) {
            SiegeCity city=CITY[entry.getKey()];
            if(city==null)continue;
            var layout=SECTORS[city.zone].layout;
            if(Math.hypot(x-layout.cx,z-layout.cz)<=city.cityRadius+city.hqRadius)
                return entry.getValue().getNow(null);
        }
        return null;
    }

    /** Read the finished pavement index without waiting for the planner. Old lot seeds can have level zero. */
    public static int infantryStreet(ServerLevel l,int slot,int x,int z,int seedLevel) {
        var index=buildingIndex(slot);
        var map=index==null?null:index.getNow(null);
        Integer street=map==null?null:map.street(x,z);
        if(street!=null)return street;
        if(seedLevel>0 || slot<0 || slot>=MAX_SLOTS)return seedLevel;
        return CampaignCityData.get(l).ey[slot];
    }

    public static CityPlan.House houseAt(int x,int z) {
        SiegeHouses map = houses(x,z);
        return map == null ? null : map.at(x,z);
    }

    public static boolean plannedWindow(net.minecraft.core.BlockPos pos, boolean pane) {
        SiegeHouses map = houses(pos.getX(),pos.getZ());
        return map != null && map.window(pos.getX(),pos.getY(),pos.getZ(),pane);
    }

    static boolean directedFlight(CampaignUnit u){
        return battle(siegeSlot(u))!=null && ("ENGAGE".equals(u.task) || "REINFORCE".equals(u.task) || "INVESTIGATE".equals(u.task));
    }

    static boolean commanded(CampaignUnit u){
        return CampaignSiegeTanks.siege(u) && battle(com.yourname.radaraddon.campaign.siege.SiegeTankPlan.zoneOf(u.group))!=null;
    }

    static boolean legalAssembly(CampaignUnit u,int x,int z){
        var city=battle(com.yourname.radaraddon.campaign.siege.SiegeTankPlan.zoneOf(u.group));
        if(city==null || Math.hypot(u.pos.x-x-.5,u.pos.z-z-.5)>32)return false;
        return !city.inBase((int)Math.floor(u.pos.x),(int)Math.floor(u.pos.z),false) || city.inBase(x,z,false);
    }

    public static SiegeCity battle(int slot){
        return besieged(slot) && CITY[slot].conquest?CITY[slot]:null;
    }

    private static Vec3 point(int slot,int id){
        var z=SECTORS[slot].zones.get(id);
        return new Vec3(z.x+.5,z.level,z.z+.5);
    }

    public static Vec3 squadGoal(int slot,boolean ally,int id){
        var city=battle(slot);
        if(city==null)return null;
        var cmd=ally?city.ours:city.foe;
        int target=cmd.target(id);
        int lane=target<0?cmd.stagingSlot(id):cmd.frontageSlot(id);
        return FORMATIONS[slot].goal(ally,target,lane<0?id:lane);
    }

    public static Vec3 remoteGoal(int slot,boolean ally,int id,Vec3 pos){
        SiegeCity city=battle(slot);
        if(city==null)return null;
        var cmd=ally?city.ours:city.foe;
        int target=cmd.target(id);
        if(target>=0 && city.cap[target].holder==(ally?SiegeCapture.OURS:SiegeCapture.FOE)
                && SECTORS[slot].withinWatch(target,pos.x,pos.z)){
            int phase=Math.floorDiv((int)city.clock+Math.floorMod(id*17,33),11);
            return FORMATIONS[slot].watch(ally,target,cmd.frontageSlot(id),phase);
        }
        return squadGoal(slot,ally,id);
    }

    public static List<double[]> watchRoute(int slot,boolean ally,int id,int target){
        var city=battle(slot);
        if(city==null || target<0 || target>=city.sectors)return null;
        int lane=(ally?city.ours:city.foe).frontageSlot(id);
        return FORMATIONS[slot].patrol(ally,target,lane<0?id:lane);
    }

    public static Vec3 friendlySupport(int slot){
        var city=battle(slot);
        if(city==null || city.ours.escortCount()==0)return null;
        return point(slot,city.ours.focus);
    }

    public static String airTemplate(String model){
        return switch(model){
            case "heli_gun" -> AirCorps.HELIS.get(0);
            case "heli_aa" -> AirCorps.AA;
            case "jet" -> "default:"+AirSupportOps.BLUEPRINTS.get(1);
            default -> null;
        };
    }

    private static void alliedSupport(ServerLevel l,CampaignSavedData d,SiegeCity city,List<ServerPlayer> here,boolean incoming){
        int slot=city.zone;
        ServerPlayer observer=here.isEmpty()?null:here.get(0);
        if(observer==null)for(ServerPlayer p:l.players())if(!p.isSpectator() && p.isAlive()
                && !(p instanceof net.minecraftforge.common.util.FakePlayer)){observer=p;break;}
        CampaignSiegeTanks.escort(l,d,slot,city,observer);
        var cmd=city.ours;
        if(observer==null || cmd.nextAir>city.clock)return;
        boolean heli=false,jet=false;
        for(var s:AirSupportOps.all())if(s.cityMission==slot){
            if(s.driver==GaSupport.HELI)heli=true;else jet=true;
        }
        int kind=SiegeDirector.support(cmd,city.clock,incoming,heli,jet);
        if(kind<0)return;
        String team=com.yourname.radaraddon.compat.taov.TaovFactionBridge.teamKey(observer);
        if(team==null || team.isBlank())return;
        String key=kind==SiegeDirector.JET?AirCorps.JETS.get(0):kind==SiegeDirector.AA_HELI?AirCorps.AA:AirCorps.HELIS.get(0);
        Vec3 aim=point(slot,cmd.focus);
        Vec3 from=new Vec3(city.friendlyHqX+.5,aim.y+(kind==SiegeDirector.JET?120:45),city.friendlyHqZ+.5);
        if(!l.hasChunkAt(BlockPos.containing(from)))from=CampaignIntel.playerPos(observer).add(0,kind==SiegeDirector.JET?120:45,0);
        AirSupportOps.coverCity(l,slot,team,key,kind==SiegeDirector.JET?GaSupport.GA:GaSupport.HELI,from,aim);
        cmd.nextAir=city.clock+Math.max(18,CampaignSiegeData.frontInterval(l,slot,true,1500)/20.);
    }

    /** The town is under siege right now. */
    public static boolean besieged(int slot) {
        return slot>=0 && slot<MAX_SLOTS && CITY[slot]!=null && !CITY[slot].won() && !CITY[slot].lost;
    }

    // ---------------- OP test commands (/campaign siege, CampaignSiegeCommands) ----------------

    /** Read only. SiegeCity.fill consumes the main director's capture events. */
    static int regionalSector(int slot) {
        if(!besieged(slot) || CITY[slot].conquest)return -1;
        int sector = CITY[slot].frontTarget();
        return sector >= 0 ? sector : SiegeCity.busiest(LAST_P[slot]);
    }

    /** The town under siege now, -1 none. */
    static int activeSlot() {
        for (int s = 0; s < MAX_SLOTS; s++) if (CITY[s] != null && !CITY[s].won()) return s;
        return -1;
    }

    /**
     * /campaign siege test: the main town of the player's zone (else the nearest main town not yet taken) comes under siege at
     * once, prerequisites skipped (nearest node, other main towns); it starts through the normal path (begin) as soon as its
     * sectors are cut. city_siege is switched on if it was off. A running stronghold contest or another siege is refused.
     */
    static String test(ServerLevel l, ServerPlayer p) {
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!d.enabled || !d.initialized) return "§c战役未启用：先 /campaign enable";
        if(OperationBoard.get(l).active()>=0)return "已有全服攻城计划";
        String note = "";
        if (!enabled(d)) { d.config.values.put("city_siege", 1d); d.setDirty(); note = "（city_siege 原为 0，已设为 1）"; }
        CampaignCityData cd = CampaignCityData.get(l);
        CampaignSiegeData sd = CampaignSiegeData.get(l);
        int slots = Math.min(MAX_SLOTS, cd.state.length);
        chooseMains(cd, sd, slots);
        Vec3 at = CampaignIntel.playerPos(p);
        int zone = -1;
        for (CampaignRegion r : d.regions) if (r.contains(at.x, at.z)) zone = r.id;
        int pick = zone >= 0 && zone < ZONES ? sd.main[zone] : -1;
        if (pick < 0 || pick >= slots || !CampaignCityBuild.operational(cd,pick) || sd.taken.contains(pick)) {
            pick = -1;
            double best = Double.MAX_VALUE;
            for (int z = 0; z < ZONES; z++) {
                int s = sd.main[z];
                if (s < 0 || s >= slots || !CampaignCityBuild.operational(cd,s) || sd.taken.contains(s)) continue;
                double dist = CampaignFront.flat(at, centre(cd, s));
                if (dist < best) { best = dist; pick = s; }
            }
        }
        if (pick < 0) return "§c没有可攻的主城（还没有建成的城，或全部已攻下）" + note;
        if (CITY[pick] != null) return "§e" + townName(cd, pick) + "（城位 " + pick + "）已在攻城中" + note;
        if(OperationBoard.get(l).active()>=0)return "§c已有攻城计划正在施行";
        int other = activeSlot();
        if (other >= 0) return "§c" + townName(cd, other) + "（城位 " + other + "）正在攻城，先 /campaign siege end" + note;
        FORCED.add(pick);
        startLayout(sd,pick,Math.atan2(at.z-cd.z[pick],at.x-cd.x[pick]));
        boolean now = begin(l, d, cd, sd, pick);
        if (now) FORCED.remove(pick);
        else if(RETRY_LAND[pick]>0)return "§c"+NO_LAND;
        int x = cd.x[pick], z = cd.z[pick], y = cd.ey[pick] + 40;
        return (now ? "§a" + townName(cd, pick) + "（城位 " + pick + "）攻城开始" : "§e" + townName(cd, pick) + "（城位 " + pick + "）划分城区中，最多约 3 秒后自动开打")
                + "，城心 " + x + ", " + z + "，传送：/tp @s " + x + " " + y + " " + z + note;
    }

    /** /campaign siege status: the town under siege, each sector's holder, progress and heads, and the director's last orders. */
    static String status(ServerLevel l) {
        int slot = activeSlot();
        CampaignCityData cd = CampaignCityData.get(l);
        OperationBoard board=OperationBoard.get(l);
        if(slot<0&&board.active()>=0)return townName(cd,board.active())+" "+board.status();
        if (slot < 0) return FORCED.isEmpty() ? "当前没有攻城" : "等待区块切分后开打：城位 " + FORCED;
        SiegeCity city = CITY[slot];
        SiegeSectors sec = SECTORS[slot];
        StringBuilder b = new StringBuilder();
        CityDefense pair=board.defense(slot);
        if(pair!=null){
            b.append("联合守备 · ").append(pair.first.title).append(" + ").append(pair.second.title).append("\n");
            for(CityCorps corps:List.of(pair.first,pair.second)){
                b.append(corps.title).append(" · ").append(corps==CityCorps.BIONIC?"牧蜘者 5 + 灰雾行者 6":corps.template().size()+" 人班").append(" · 在场 ")
                    .append(SiegeInfantry.alive(slot,corps)).append("/").append(pair.quota(infantryLimit(slot),corps));
                if(corps==CityCorps.AIR_ASSAULT)b.append(" · 攻击机 / 武直 · ").append(CityAirlift.status(slot));
                b.append("\n");
            }
            b.append("联合装甲 ").append(CampaignSiegeTanks.BOARD.liveTanks(slot)).append("/").append(pair.vehicleCap()).append("\n");
        }
        if(pair!=null){
            var data=CampaignSavedData.get(l);
            for(String key:List.of(CityDefense.N90,CityDefense.Z90,CityDefense.N1000,CityDefense.N54,CityDefense.IFV,CityDefense.S50)){
                boolean guards=key.equals(CityDefense.N90) || key.equals(CityDefense.Z90) || key.equals(CityDefense.N1000);
                boolean spider=key.equals(CityDefense.S50);
                if(!pair.has(spider?CityCorps.BIONIC:guards?CityCorps.MECHANIZED:CityCorps.MOTORIZED))continue;
                int count=0,real=0;
                for(CampaignUnit u:data.units.values())if(u.alive() && CampaignSiegeTanks.siege(u) && key.equals(u.blueprint)
                        && com.yourname.radaraddon.campaign.siege.SiegeTankPlan.zoneOf(u.group)==slot){
                    count++;if(u.live())real++;
                }
                long wait=guards || spider?board.guardWait(key.equals(CityDefense.Z90)?1:0,data.clock)
                        :board.motorWait(data.clock,key.equals(CityDefense.N54)?0:1);
                if(count==0 && wait==Long.MAX_VALUE)continue;
                String heavy=CityHeavy.name(key);
                if(!heavy.isEmpty())wait=Math.max(wait,data.heavy.due(slot,heavy)-data.clock);
                b.append(key.equals(CityDefense.N54)?"N-54":key.substring(11).toUpperCase(java.util.Locale.ROOT))
                 .append(" · 实体 ").append(real).append(" · 虚拟/构建 ").append(count-real);
                if(count==0)b.append(wait==0?" · 等待入场":" · 下次补充 "+((wait+19)/20)+" 秒");
                b.append("\n");
            }
        }
        if(board.active()==slot)b.append(board.status()).append("\n");
        b.append("§e").append(townName(cd, slot)).append("（城位 ").append(slot).append("）攻城 ").append(Math.round(city.clock) / 60).append(" 分钟")
                .append("  比分 ").append(city.scoreOurs).append(" : ").append(city.scoreFoe)
                .append("  剩余 ").append((int)Math.ceil(city.remainingSec)).append(" 秒")
                .append(city.paused() ? "（暂停）" : "").append("，已占 ").append(city.held()).append("/").append(city.sectors)
                .append("，持续收益 ").append(city.income.holdPaid).append("/").append(city.income.holdCap())
                .append("，导演阶段 ").append(city.director.phase).append(" 难度 ").append(String.format("%.2f", city.director.m));
        b.append("\n战线补员间隔 我/敌 ").append(CampaignSiegeData.frontInterval(l,slot,true,6000)/20)
            .append("/").append(CampaignSiegeData.frontInterval(l,slot,false,CampaignFronts.enemyBase(l,slot))/20).append(" 秒");
        if (infantry != null) b.append("\n敌军步兵 ").append(infantry.alive(l,slot))
                .append(" · 补员上限 ").append(limit(l,slot));
        String[] holder = {"敌", "中", "我"};
        for (int i = 0; i < city.sectors; i++) {
            int p = LAST_P[slot] != null && i < LAST_P[slot].length ? LAST_P[slot][i] : 0, e = LAST_E[slot] != null && i < LAST_E[slot].length ? LAST_E[slot][i] : 0;
            b.append("\n #").append(i).append(" ").append(sec.zones.get(i).name()).append("  ").append(holder[city.cap[i].holder + 1])
                     .append(city.cap[i].holder == SiegeCapture.OURS ? "  编制 " +
                            com.yourname.radaraddon.campaign.soldier.SiegePosts.alive(l,slot,i) + "/15" : "")
                    .append("  ").append(Math.round(city.cap[i].v * 100)).append("%  我方 ").append(p).append(" / 敌方 ").append(e)
                    .append(statusWords(city.cap[i].status).isEmpty() ? "" : "  " + statusWords(city.cap[i].status));
        }
        ArrayDeque<String> log = ORDERS.get(slot);
        b.append("\n导演最近派出：").append(log == null || log.isEmpty() ? "（无）" : "");
        if (log != null) for (String o : log) b.append("\n  ").append(o);
        b.append("\n待接单：坦克 ").append(tankOrders.size()).append("，步兵 ").append(infantryOrders.size());
        return b.toString();
    }

    /** /campaign siege take <sector|all>: sectors handed to the players (takes, rewards, banner, and the win when all are held). */
    static String take(ServerLevel l, ServerPlayer p, String which) {
        int slot = activeSlot();
        if (slot < 0) return "§c当前没有攻城";
        CampaignSavedData d = CampaignSavedData.get(l);
        CampaignCityData cd = CampaignCityData.get(l);
        CampaignSiegeData sd = CampaignSiegeData.get(l);
        SiegeCity city = CITY[slot];
        SiegeSectors sec = SECTORS[slot];
        List<Integer> todo = new ArrayList<>();
        if (which.equals("all")) { for (int i = 0; i < city.sectors; i++) todo.add(i); }
        else {
            try { todo.add(Integer.parseInt(which)); } catch (NumberFormatException e) { return "§c区块写序号（见 /campaign siege status）或 all"; }
            if (todo.get(0) < 0 || todo.get(0) >= city.sectors) return "§c区块序号 0.." + (city.sectors - 1);
        }
        Map<UUID, Integer> me = new HashMap<>();
        if (p != null) me.put(p.getUUID(), 1);
        List<Map<UUID, Integer>> recent = new ArrayList<>();
        for (int i = 0; i < city.sectors; i++) recent.add(me);
        Map<UUID, Integer> town = TOWN.getOrDefault(slot, new HashMap<>());
        if (town.isEmpty()) town = me;
        int done = 0;
        for (int i : todo) {
            city.force(i);
            if (city.events.isEmpty()) continue;
            done++;
            if (events(l, d, cd, slot, city, sec, recent, me, town)) { finish(l, d, sd, slot, true); return "§a已判给玩家 " + done + " 个区块，城已攻下"; }
        }
        sd.siege.put(slot, city.pack());
        sd.setDirty();
        return done == 0 ? "§e这些区块已经是玩家的" : "§a已判给玩家 " + done + " 个区块（已占 " + city.held() + "/" + city.sectors + "）";
    }

    static String here(ServerPlayer p){
        var l=p.serverLevel();
        if(l!=l.getServer().overworld())return "§c请在主世界执行";
        var d=CampaignSavedData.get(l);
        if(!d.enabled || !d.initialized || d.paused)return "§c请先启用并恢复战役";
        var sd=CampaignSiegeData.get(l);
        if(!FORCED.isEmpty() || !sd.siege.isEmpty() || OperationBoard.get(l).active()>=0)
            return "§e已有攻城计划，可先取消";
        var cd=CampaignCityData.get(l);
        Vec3 at=CampaignIntel.playerPos(p);
        double best=Double.POSITIVE_INFINITY;
        int slot=-1;
        boolean inside=false;
        for(int i=0;i<Math.min(MAX_SLOTS,cd.state.length);i++){
            if(!CampaignCityBuild.operational(cd,i))continue;
            double gap=CampaignFront.flat(at,centre(cd,i));
            boolean contains=gap<=cd.radius[i];
            if(contains && !inside || contains==inside && gap<best){
                slot=i;inside=contains;best=gap;
            }
        }
        if(slot<0)return "§c附近没有已建成城市";
        if(!enabled(d)){d.config.values.put("city_siege",1d);d.setDirty();}
        double angle=best<.01 ? Math.toRadians(p.getYRot()+90) : Math.atan2(at.z-cd.z[slot],at.x-cd.x[slot]);
        startLayout(sd,slot,angle);
        if(!begin(l,d,cd,sd,slot,true))return RETRY_LAND[slot]>0?"§c"+NO_LAND:"§c城区布局尚未就绪";
        return "§a已开启 "+townName(cd,slot)+" · 城位 "+slot;
    }

    static String settle(ServerLevel l){
        int slot=activeSlot();
        if(slot<0)return "§e当前没有进行中的城市战";
        var city=CITY[slot];
        var d=CampaignSavedData.get(l);
        var sd=CampaignSiegeData.get(l);
        var cd=CampaignCityData.get(l);
        city.settle();
        boolean win=city.won();
        if(sd.raid.defending(slot))sd.raid.end(sd,win,d.clock);
        else if(win){
            Map<UUID,Integer> weights=TOWN.getOrDefault(slot,Map.of());
            events(l,d,cd,slot,city,SECTORS[slot],List.of(),weights,weights);
            DispatchWire.town(l,slot,"city",DispatchWire.unit(l,weights,"我方攻城部队"),"解放城区，接管机场");
        }
        finish(l,d,sd,slot,win);
        String result=townName(cd,slot)+" · "+city.scoreOurs+" : "+city.scoreFoe+(win?" 我方胜利":" 敌方胜利");
        all(l,"§6[攻城] 提前结算 · "+result);
        return result;
    }

    /** /campaign siege end: the siege stops without a winner; the town stays the enemy's (and can be attacked again). */
    static String end(ServerLevel l) {
        int slot = activeSlot();
        if(slot<0)slot=OperationBoard.get(l).active();
        if (slot < 0 && FORCED.isEmpty()) return "§e当前没有攻城";
        CampaignSavedData d = CampaignSavedData.get(l);
        CampaignSiegeData sd = CampaignSiegeData.get(l);
        CampaignCityData cd = CampaignCityData.get(l);
        if(slot<0)slot=FORCED.iterator().next();
        if(sd.raid.defending(slot)){
            sd.raid.cancel(sd,d.clock);
            sd.taken.add(slot);
            sd.fronts.capture(slot);
        }
        finish(l, d, sd, slot, false);
        for(var u:new ArrayList<>(d.units.values())){
            if(CampaignSiegeTanks.siege(u) && com.yourname.radaraddon.campaign.siege.SiegeTankPlan.zoneOf(u.group)==slot)
                CampaignGroundTanks.retire(l,d,u);
            else if(u.group==group(slot) && u.alive())CampaignBodies.cancelFlight(l,d,u);
        }
        for(var o:new ArrayList<>(CampaignSiegeTanks.BOARD.pending()))
            if(o.zone==slot)CampaignSiegeTanks.BOARD.take(o);
        SECTORS[slot]=null;
        sd.seeds.remove(slot);
        sd.setDirty();
        all(l, "§e[攻城] " + townName(cd, slot) + "的攻城已由管理员结束");
        RadarAddonMod.LOGGER.info("[Siege] town {} siege ended by an operator", slot);
        return "§a已结束 " + townName(cd, slot) + "（城位 " + slot + "）的攻城，士兵、待接单与防空状态已清";
    }

    // ---------------- the director's orders ----------------

    private static void armor(ServerLevel l,SiegeSectors sec,Vec3 at,String model,int[] side,int[] armor){
        if(!CampaignIntel.inWorld(at))return;
        int i=SiegeTally.sectorOf(sec,at.x,at.y,at.z,ground(l,at),false);
        if(i<0)return;
        int weight=CityHeavy.heavy(CityHeavy.name(model)) || CityHeavy.heavy(model)?3:2;
        side[i]+=weight;
        armor[i]+=weight;
    }

    /** Unloaded columns are staging coordinates only. Both wake and hull assembly revalidate the terrain. */
    static Vec3 pad(ServerLevel l,SiegeCity city,boolean ally){
        var cmd=ally?city.ours:city.foe;
        int hx=ally?city.friendlyHqX:city.enemyHqX,hz=ally?city.friendlyHqZ:city.enemyHqZ;
        var layout=SECTORS[city.zone].layout;
        SiegeGround ground=new SiegeGround(l,CampaignCityData.get(l),city.zone,CampaignCityBuild.planOf(city.zone));
        Vec3 deferred=null;
        for(int i=0;i<=36;i++){
            double a=l.random.nextDouble()*Math.PI*2;
            double r=i==36?0:Math.sqrt(l.random.nextDouble())*(city.hqRadius-7);
            int x=hx+(int)Math.round(r*Math.cos(a)),z=hz+(int)Math.round(r*Math.sin(a));
            if(!cmd.free(x+.5,z+.5) || houseAt(x,z)!=null || !layout.connected(ground,x,z))continue;
            int y=ground.height(x,z)+1;
            BlockPos b=new BlockPos(x,y,z);
            if(!l.getWorldBorder().isWithinBounds(b))continue;
            if(l.getChunkSource().getChunkNow(x>>4,z>>4)==null){
                if(deferred==null)deferred=Vec3.atBottomCenterOf(b);
                continue;
            }
            return Vec3.atBottomCenterOf(b);
        }
        return deferred;
    }

    private static boolean reinforce(ServerLevel l,SiegeCity city,boolean ally){
        SiegeCommander cmd=ally?city.ours:city.foe;
        int slot=city.zone;
        if(cmd.strength>=SiegeCommander.LIMIT || city.clock<(ally?city.nextOurs:city.nextFoe))return false;
        Vec3 pad=pad(l,city,ally);
        if(pad==null)return false;
        CityDefense pair=defense(l,slot);
        int index=cmd.strength;
        SquadTemplate template=SquadTemplate.common(index%8);
        if(!ally && pair!=null){
            CityCorps corps=(index&1)==0?pair.first:pair.second;
            template=corps==CityCorps.BIONIC && index%4==3?SquadTemplate.ASH_FOG_WALKER:corps.template();
        }
        var remote=RegionOrders.remoteGroups(l);
        if(!remote.reinforce(l,city,ally,pad,template))return false;
        cmd.reserve(pad.x,pad.z);
        long ticks=CampaignSiegeData.frontInterval(l,slot,ally,city.clock<120?50:180);
        long next=(long)city.clock+Math.max(1,(ticks+19)/20);
        if(ally)city.nextOurs=next;else city.nextFoe=next;
        return true;
    }

    private static void direct(ServerLevel l,CampaignSavedData d,CampaignCityData cd,SiegeCity city,
                               SiegeSectors sec,SiegeTally tally,int[] ourArmor,int[] theirArmor,
                               List<ServerPlayer> inTown,int contact){
        int slot=city.zone,phase=CampaignNuke.phase(l,slot);
        var remote=RegionOrders.remoteGroups(l);
        remote.muster(l,city);
        // Both landing and overland assaults assign guards here. SiegePosts.step is defence-only.
        city.ours.plan(city,sec,tally,theirArmor);
        city.foe.plan(city,sec,tally,ourArmor);
        // Both rosters include remote squads. The live entity budget is checked only on materialisation.
        if(phase!=1 && infantry!=null && city.conquest){
            boolean added=city.ours.strength<SiegeCommander.LIMIT && reinforce(l,city,true);
            added|=city.foe.strength<SiegeCommander.LIMIT && reinforce(l,city,false);
            if(added){
                remote.muster(l,city);
                city.ours.plan(city,sec,tally,theirArmor);
                city.foe.plan(city,sec,tally,ourArmor);
            }
        }
        remote.objectives(l,slot,sec,city);
        SiegeDirectorInput in=new SiegeDirectorInput();
        city.fill(in);
        in.players=Math.max(1,inTown.size());
        in.newDeaths=deaths;in.newDamage=damage;deaths=0;damage=0;
        in.enemiesNear=contact;
        in.airborne=true;
        in.helicopterOnCooldown=CampaignSiegeData.get(l).helicopter[slot]!=0;
        for(var p:inTown)if(CampaignIntel.airborne(l,p))in.playersFlying=true;
        city.director.step(in,1);
        if(phase!=0)return;
        if(airborne(l,slot))patrol(l,d,cd,slot);
        requestVehicle(l,d,slot,city,sec);
        var cmd=city.foe;
        Vec3 aim=point(slot,cmd.focus);
        cmd.armorTarget=0;
        FriendlyArmor.remoteTanks(l,t->{
            Object hull=VsPhysics.loadedShipById(l,t.ship);
            if(hull==null)return;
            Vec3 at=VsPhysics.worldPos(hull);
            if(CampaignIntel.inWorld(at))cmd.nominate(t.ship,at.x,at.y,at.z,aim.x,aim.z);
        });
        boolean heli=in.helicopterOnCooldown,jet=false;
        for(var u:d.units.values())if(u.group==group(slot) && u.alive() && !"RETURN".equals(u.task)){
            if(u.kind==CampaignKind.HELI)heli=true;
            else if(fixedWing(u) && !interceptor(u))jet=true;
        }
        alliedSupport(l,d,city,inTown,heli || jet);
        int kind=SiegeDirector.support(cmd,city.clock,in.playersFlying,heli,jet);
        if(kind<0)return;
        cmd.nextAir=city.clock+Math.max(18,CampaignSiegeData.frontInterval(l,slot,false,1500)/20.0);
        int type=kind==SiegeDirector.JET?JET:kind==SiegeDirector.AA_HELI?AA_HELI:GUN_HELI;
        fly(l,d,cd,slot,type,aim);
        var log=ORDERS.computeIfAbsent(slot,k->new ArrayDeque<>());
        log.addLast((int)city.clock+"s · "+(type==JET?"掠袭":type==AA_HELI?"空中警戒":"近距支援")+" "+sec.zones.get(cmd.focus).letter);
        while(log.size()>8)log.pollFirst();
    }

    private static final String CAP_INTERCEPTOR=CampaignSiege.BLUEPRINT[1];
    private static final Map<UUID,Long> AIR_CONTACTS=new HashMap<>();
    static boolean interceptor(CampaignUnit u){
        return u!=null && siegeSlot(u)>=0 && CAP_INTERCEPTOR.equals(u.blueprint);
    }
    static long interceptTarget(ServerLevel l,CampaignUnit u){
        if(!directedFlight(u) || !"ENGAGE".equals(u.task))return 0;
        long id=AIR_CONTACTS.getOrDefault(u.id,0L);
        if(id<=0 || id==u.shipId)return 0;
        if(u.hostile!=null){
            var p=l.getServer().getPlayerList().getPlayer(u.hostile);
            return p!=null && p.serverLevel()==l && CampaignIntel.airborne(l,p)
                && CampaignIntel.airTargetShip(l,p)==id && participant(p)?id:0;
        }
        for(var s:AirSupportOps.all())if(s.cityMission==siegeSlot(u) && s.shipId==id)return id;
        return 0;
    }
    private static void patrol(ServerLevel l,CampaignSavedData d,CampaignCityData cd,int slot){
        var data=CampaignSiegeData.get(l);
        long now=l.getGameTime(),timer=data.interceptor[slot];
        Vec3 center=new Vec3(cd.x[slot]+.5,cd.ey[slot],cd.z[slot]+.5);
        CampaignUnit active=null;
        for(var u:d.units.values())if(u.group==group(slot) && interceptor(u)){
            if(!u.alive() || CampaignWreck.falling(u) || "RETURN".equals(u.task)){AIR_CONTACTS.remove(u.id);continue;}
            active=u;break;
        }
        if(active==null){
            if(timer<0){data.interceptor[slot]=now+2100;data.setDirty();}
            else if(now>=timer)fly(l,d,cd,slot,JET,center,true);
            return;
        }
        if(timer!=-1){data.interceptor[slot]=-1;data.setDirty();}
        double range=1800;
        long target=0;
        active.hostile=null;
        Vec3 at=center.add(0,225,0);
        for(var p:l.players()){
            if(!participant(p) || d.air.protectedPlayer(d,p) || !CampaignIntel.airborne(l,p))continue;
            long id=CampaignIntel.airTargetShip(l,p);
            Vec3 pos=CampaignIntel.playerPos(p);
            double r=CampaignFront.flat(pos,center);
            if(id>0 && r<=range){target=id;at=pos;active.hostile=p.getUUID();range=r;}
        }
        if(target==0)for(var s:AirSupportOps.all())if(s.cityMission==slot && s.shipId>0){
            Object ship=VsPhysics.loadedShipById(l,s.shipId);
            if(ship==null)continue;
            Vec3 pos=VsPhysics.worldPos(ship);
            double r=CampaignFront.flat(pos,center);
            if(pos.y>center.y+10 && r<=range){target=s.shipId;at=pos;range=r;}
        }
        active.task=target>0?"ENGAGE":"REINFORCE";
        active.lastKnown=at;active.lastSeen=d.clock;
        if(target>0){active.trackSeen=d.clock;AIR_CONTACTS.put(active.id,target);}
        else AIR_CONTACTS.remove(active.id);
    }

    /** One siege aircraft, owned by the nearest intact node, entering ENTRY_R out on a random bearing, sent at the town (as
     *  CampaignFront.aim does for a stronghold). */
    private static void fly(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int slot, int type, Vec3 c) {
        fly(l,d,cd,slot,type,c,false);
    }
    private static void fly(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int slot, int type, Vec3 c,boolean cap) {
        // The unit's home node: the nearest still standing, else (11-09: late in a campaign, at the capital, every node may be down,
        // and the order then vanished without a word) the nearest of any - only the unit's bookkeeping hangs on it (S5's defenders do
        // the same, CampaignSiegeTanks.owner).
        CampaignNode from = null, any = null;
        double best = Double.MAX_VALUE, anyBest = Double.MAX_VALUE;
        for (CampaignNode n : d.nodes.values()) {
            if (!Double.isFinite(n.pos.lengthSqr())) continue;
            double dist = CampaignFront.flat(n.pos, c);
            if (dist < anyBest) { anyBest = dist; any = n; }
            if (n.disabled || n.nuked) continue;
            if (dist < best) { best = dist; from = n; }
        }
        if (from == null) from = any;
        if (from == null) {
            RadarAddonMod.LOGGER.warn("[Siege] town {} air order {} dropped: the campaign has no node at all to fly it from", slot, CampaignSiege.KIND[type]);
            return;
        }
        boolean air=airborne(l,slot) || battle(slot)!=null;
        CampaignKind k = CampaignSiege.KIND[type];
        double base = cd.ey[slot], a = l.random.nextDouble() * Math.PI * 2;
        Vec3 at;
        if (k == CampaignKind.HELI) at = new Vec3(c.x + Math.cos(a) * CampaignFront.ENTRY_R, base + CampaignRuntime.HELI_ALT, c.z + Math.sin(a) * CampaignFront.ENTRY_R);
        else { double[] p = SiegeAirEntry.order(c.x, c.z, base, a, l.random.nextDouble()); at = new Vec3(p[0], p[1], p[2]); }   // 1.5-3 km out, 220 up
        if(PatrolAir.blocked(d,cap?CAP_INTERCEPTOR:air && k!=CampaignKind.HELI ? AirCorps.JETS.get(0)
                : CampaignSiege.blueprint(type,d.nextId)))return;
        CampaignUnit u = CampaignRuntime.newUnit(d, from, k, at);
        if(cap){
            u.blueprint=CAP_INTERCEPTOR;
            var data=CampaignSiegeData.get(l);
            data.interceptor[slot]=-1;
            data.setDirty();
        }else if(air){
            if(k==CampaignKind.HELI) CampaignSiegeData.get(l).observeHelicopter(slot,true,l.getGameTime());
            if(type==AA_HELI)u.blueprint=AirCorps.AA;
            else {
                var pool=k==CampaignKind.HELI?AirCorps.HELIS:AirCorps.JETS;
                u.blueprint=pool.get(l.random.nextInt(pool.size()));
            }
        }else u.blueprint = CampaignSiege.blueprint(type, u.contact);
        u.group = group(slot);
        u.battleNode = u.node;
        u.reinforcement = true;
        u.task = "REINFORCE";
        u.hostile=null;
        u.lastKnown=c;
        u.lastSeen = d.clock;
        Vec3 dir = new Vec3(c.x - at.x, 0, c.z - at.z);
        u.vel = (dir.lengthSqr() < 1 ? new Vec3(0, 0, 1) : dir.normalize()).scale(u.kind.speed);
        d.setDirty();
        AIR.put(u.id, new SiegeAirState());
        RadarAddonMod.LOGGER.info("[Siege] town {} air {} #{} assigned to {},{}",slot,k,u.contact,c.x,c.z);
    }

    /** PL-016 11-09: every siege aircraft's step (SiegeAirTrace), one line each; cleared with the siege state. */
    private static final Map<UUID, SiegeAirState> AIR = new HashMap<>();

    /**
     * Once a second: one line per step of each of this town's aircraft (became real / torn down / task / gone), and while one stays
     * virtual, every 20 s why (11-09: five gun-heli orders on 11-08 and not one line after them).
     */
    private static void airTrace(ServerLevel l, CampaignSavedData d, int slot) {
        java.util.Iterator<Map.Entry<UUID, SiegeAirState>> it = AIR.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, SiegeAirState> e = it.next();
            CampaignUnit u = d.units.get(e.getKey());
            if (u == null) {
                RadarAddonMod.LOGGER.info("[Siege] air unit {} gone (removed from the campaign)", e.getKey());
                it.remove();
                continue;
            }
            if (siegeSlot(u) != slot) continue;
            double near = CampaignRuntime.near(l, u.pos);
            String why = u.diagnostic == null ? "" : u.diagnostic;
            if (u.representation.equals("VIRTUAL") && d.spawnWhy != null && !d.spawnWhy.isEmpty()) why = (why.isEmpty() ? "" : why + "; ") + "spawns: " + d.spawnWhy;
            if (!u.alive()) why = u.destroyed ? "shot down" : u.retired ? "retired (" + u.task + ")" : why;
            String line = SiegeAirTrace.step(e.getValue(), u.representation, u.task, u.alive(), near, CampaignShell.spawnRange(d, u.kind), CampaignRuntime.SPAWN_MIN_AIR, why);
            if (line != null) RadarAddonMod.LOGGER.info("[Siege] town {} air {} {}{}: {} at {} {} {}", slot, u.kind, u.contact,
                    u.shipId > 0 ? " ship " + u.shipId : "", line, Math.round(u.pos.x), Math.round(u.pos.y), Math.round(u.pos.z));
            if (!u.alive()) it.remove();
        }
    }

    /** A town's siege unit: its town slot, else -1. */
    static int siegeSlot(CampaignUnit u) {
        long s = -(long) u.group - GROUP_BASE;
        return s >= 0 && s < 1000 ? (int) s : -1;
    }

    /** A town's fixed-wing siege aircraft (attack jet, bomber): made out of town, kept at cruise height while virtual (SiegeAirEntry). */
    static boolean fixedWing(CampaignUnit u) {
        return (u.kind == CampaignKind.FIGHTER || u.kind == CampaignKind.BOMBER) && siegeSlot(u) >= 0;
    }

    /** Ground height under (x, z) from a loaded chunk only; NaN when not loaded. */
    private static double groundUnder(ServerLevel l, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        var ch = l.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
        return ch == null ? Double.NaN : ch.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx & 15, bz & 15) + 1;
    }

    /** The lowest a town's fixed-wing siege aircraft flies while virtual (CampaignRuntime.move); NaN for any other unit. */
    static double cruiseFloor(ServerLevel l, CampaignUnit u) {
        if (!fixedWing(u)) return Double.NaN;
        CampaignCityData cd = CampaignCityData.get(l);
        int slot = siegeSlot(u);
        if (slot >= cd.state.length) return Double.NaN;
        return SiegeAirEntry.floor(cd.ey[slot], groundUnder(l, u.pos.x, u.pos.z));
    }

    /**
     * Just before a hull is made for a unit (CampaignBodies.materialize): a town's fixed-wing siege aircraft still inside 1.5 km of the
     * town or under its cruise floor is put back out on its bearing and up (user 11-06: an IL-28 made on the ground in a street), and
     * every one says where it is made and how high over the ground.
     */
    static void beforeSpawn(ServerLevel l, CampaignUnit u) {
        if (!fixedWing(u)) return;
        CampaignCityData cd = CampaignCityData.get(l);
        int slot = siegeSlot(u);
        if (slot >= cd.state.length) return;
        double cx = cd.x[slot] + .5, cz = cd.z[slot] + .5, g = groundUnder(l, u.pos.x, u.pos.z);
        Vec3 was = u.pos;
        if (SiegeAirEntry.misplaced(cx, cz, cd.ey[slot], u.pos.x, u.pos.y, u.pos.z, g)) {
            double[] p = SiegeAirEntry.place(cx, cz, cd.ey[slot], u.pos.x, u.pos.y, u.pos.z, g, l.random.nextDouble());
            u.pos = new Vec3(p[0], p[1], p[2]);
            Vec3 in = new Vec3(cx - p[0], 0, cz - p[2]);
            u.vel = (in.lengthSqr() < 1 ? new Vec3(0, 0, 1) : in.normalize()).scale(u.kind.speed);
            g = groundUnder(l, u.pos.x, u.pos.z);
            RadarAddonMod.LOGGER.info("[Siege] town {} {} {} was at {} {} {} ({} m from the centre): moved out and up before its hull is made",
                    slot, u.kind, u.contact, Math.round(was.x), Math.round(was.y), Math.round(was.z), Math.round(Math.hypot(was.x - cx, was.z - cz)));
        }
        if (u.spawnFails > 0 || u.spawnHoldUntil >= 0) return;   // said once, not on every retry while its chunks load
        RadarAddonMod.LOGGER.info("[Siege] town {} {} {} ({}) hull at {} {} {}: {} m from the centre, AGL {}", slot, u.kind, u.contact, u.blueprint,
                Math.round(u.pos.x), Math.round(u.pos.y), Math.round(u.pos.z), Math.round(Math.hypot(u.pos.x - cx, u.pos.z - cz)),
                Double.isNaN(g) ? "? (ground not loaded; " + Math.round(u.pos.y - cd.ey[slot]) + " over the town)" : String.valueOf(Math.round(u.pos.y - g)));
    }

    // ---------------- players, pay, words ----------------

    private static boolean excluded(ServerPlayer p) {
        return p instanceof net.minecraftforge.common.util.FakePlayer || p.isSpectator() || FilmMode.hidden(p);
    }

    private static boolean participant(ServerPlayer p) {
        return p.isAlive() && !excluded(p);
    }

    /** Players within r of c, horizontally. */
    private static List<ServerPlayer> players(ServerLevel l, CampaignSavedData d, Vec3 c, double r) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : l.players()) {
            if (!participant(p)) continue;
            if (CampaignFront.flat(CampaignIntel.playerPos(p), c) <= r) out.add(p);
        }
        return out;
    }

    /** Deaths and health lost since the last look, for the director (players only; vehicle damage is not counted yet). */
    private static void watchHealth(ServerLevel l) {
        for (ServerPlayer p : l.players()) {
            if (excluded(p)) continue; // Keep the transition to dead visible to the director.
            UUID id = p.getUUID();
            boolean dead = p.isDeadOrDying();
            if (dead && DEAD.add(id)) deaths++;
            if (!dead) DEAD.remove(id);
            float hp = p.getHealth(), max = Math.max(1f, p.getMaxHealth());
            Float before = HEALTH.put(id, hp);
            if (before != null && hp < before) damage += (before - hp) / max;
        }
    }

    /** Ground under a body: the heightmap where its chunk is loaded, else the body's own height (no chunk is loaded for this). */
    private static int ground(ServerLevel l, Vec3 at) {
        BlockPos b = BlockPos.containing(at.x, at.y, at.z);
        if (!l.isLoaded(b)) return b.getY();
        return l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ());
    }

    /** Create immutable receipt rows using the same battle ID across saves. */
    private static void pay(ServerLevel l,CampaignSavedData d,int slot,String event,long second,
                            Map<UUID,Integer> weights,int money){
        var board=OperationBoard.get(l);
        var shares=board.distribute(slot,event,second,weights,money);
        if(shares.isEmpty())return;
        UUID battle=board.battleId(slot);
        for(var share:shares.entrySet()){
            UUID id=SiegePayouts.receipt(battle,slot,event,second,share.getKey());
            var w=new CompoundTag();
            w.putUUID("player",share.getKey());
            w.putInt("money",share.getValue());
            w.putInt("rp",0);
            w.putBoolean("paid",false);
            d.rewards.putIfAbsent(id,w);
        }
        d.setDirty();
    }

    private static Vec3 centre(CampaignCityData cd, int slot) {
        return new Vec3(cd.x[slot] + .5, cd.ey[slot], cd.z[slot] + .5);
    }

    static String townName(CampaignCityData cd, int slot) {
        return capital(cd, slot) ? "首都" : "城镇 " + (slot / CampaignCityData.ZONES + 1) + " [" + cd.x[slot] + ", " + cd.z[slot] + "]";
    }

    private static void all(ServerLevel l, String text) {
        l.getServer().getPlayerList().broadcastSystemMessage(Component.literal(text), false);
    }

    // ---------------- snapshot (S2 HUD and Xaero overlay read it) ----------------

    /** The snapshot carries the same point radii and adjacency used by the server. */
    public static CompoundTag view(ServerLevel l, CampaignSavedData d, ServerPlayer p) {
        if (!enabled(d)) return null;
        CampaignCityData cd = CampaignCityData.get(l);
        for (int slot = 0; slot < MAX_SLOTS; slot++) {
            SiegeCity city = CITY[slot];
            SiegeSectors sec = SECTORS[slot];
            if (city == null || sec == null || city.won()) continue;
            CompoundTag t = new CompoundTag();
            t.putInt("town", slot);
            t.putInt("zone", zoneOf(slot));
            t.putBoolean("capital", city.capital);
            var raid=CampaignSiegeData.get(l).raid;
            if(raid.defending(slot))t.putInt("defenseLeft",raid.remaining);
            t.putString("name", (raid.defending(slot)?"守城 · ":"")+townName(cd, slot));
            Vec3 at = CampaignIntel.playerPos(p);
            int here = SiegeTally.sectorOf(sec, at.x, at.y, at.z, ground(l, at), CampaignIntel.airborne(l, p));
            t.putInt("here", here);
            if (here >= 0 && LAST_P[slot] != null && here < LAST_P[slot].length) { t.putInt("hp", LAST_P[slot][here]); t.putInt("he", LAST_E[slot][here]); }
            t.putInt("scoreOurs",city.scoreOurs);
            t.putInt("scoreFoe",city.scoreFoe);
            t.putInt("remainingSec",(int)Math.ceil(city.remainingSec));
            t.putInt("cityRadius",city.cityRadius);
            t.putInt("hqRadius",city.hqRadius);
            t.putInt("cx",cd.x[slot]);t.putInt("cz",cd.z[slot]);
            t.putIntArray("hqOurs",new int[]{city.friendlyHqX,sec.layout.friendly.level,city.friendlyHqZ});
            t.putIntArray("hqFoe",new int[]{city.enemyHqX,sec.layout.enemy.level,city.enemyHqZ});
            t.putInt("held", city.held());
            t.putInt("paid", city.income.holdPaid);
            t.putInt("cap", city.income.holdCap());
            t.putInt("phase", city.director.phase);
            t.putBoolean("paused", city.paused());
            ListTag rows = new ListTag();
            for (int i = 0; i < city.sectors; i++) {
                SiegeZone z = sec.zones.get(i);
                CompoundTag a = new CompoundTag();
                a.putByte("kind", (byte) z.kind);
                a.putString("letter", z.letter);
                a.putInt("x", z.x);
                a.putInt("z", z.z);
                a.putInt("r",sec.radius[i]);
                a.putString("code",z.letter);
                a.putDouble("progress",city.cap[i].v);
                a.putBoolean("contested",LAST_P[slot]!=null && LAST_P[slot][i]>0 && LAST_E[slot][i]>0);
                a.putIntArray("links",sec.links[i]);
                a.putByte("holder", (byte) city.cap[i].holder);
                a.putShort("v", (short) Math.round(city.cap[i].v * 1000));
                a.putByte("status", (byte) city.cap[i].status);
                rows.add(a);
            }
            t.put("sectors", rows);
            return t;
        }
        return null;
    }

    /** The HUD's state words for a sector status (SiegeCapture). */
    static String statusWords(int status) {
        switch (status) {
            case SiegeCapture.CAPTURING: return "正在占领";
            case SiegeCapture.CONTESTED: return "争夺中";
            case SiegeCapture.BLOCKED: return "敌军过多";
            case SiegeCapture.LOSING: return "正在失守";
            default: return "";
        }
    }
}
