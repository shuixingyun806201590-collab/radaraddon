package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.SiegeInfantry;
import com.yourname.radaraddon.campaign.soldier.SquadTemplate;
import com.yourname.radaraddon.campaign.soldier.FriendGroup;
import com.yourname.radaraddon.campaign.soldier.MechanizedSquad;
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
import com.yourname.radaraddon.campaign.siege.SiegeOrder;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeSeeds;
import com.yourname.radaraddon.campaign.siege.SiegeTally;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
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
    static final int START_IN = 50, IN_TOWN = 200, NEAR = 300;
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

    private static final SiegeSectors[] SECTORS = new SiegeSectors[MAX_SLOTS];
    @SuppressWarnings("unchecked")
    private static final CompletableFuture<SiegeSectors>[] PREP = new CompletableFuture[MAX_SLOTS];
    /** Per slot: the re-plan asked of CampaignCityBuild (S4a), whether it was asked, and when the sectors were first wanted. */
    @SuppressWarnings("unchecked")
    private static final CompletableFuture<CityPlan>[] REPLAN = new CompletableFuture[MAX_SLOTS];
    private static final boolean[] REPLAN_ASKED = new boolean[MAX_SLOTS];
    private static final long[] WANTED = new long[MAX_SLOTS];
    /** Ticks to wait for a plan before cutting the town plainly (square + quarters; SiegeSeeds.fallback). */
    static final long PLAN_WAIT = 15 * 20;
    private static final SiegeCity[] CITY = new SiegeCity[MAX_SLOTS];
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
    /** Per slot: players who already got the town's sector outlines (the snapshot sends them once). */
    private static final Map<Integer, Set<UUID>> SHAPES_SENT = new HashMap<>();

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
        HOUSES.clear();
        java.util.Arrays.fill(SECTORS, null);
        java.util.Arrays.fill(PREP, null);
        java.util.Arrays.fill(REPLAN, null);
        java.util.Arrays.fill(REPLAN_ASKED, false);
        java.util.Arrays.fill(WANTED, 0L);
        CampaignBridgehead.clear();
        java.util.Arrays.fill(CITY, null);
        java.util.Arrays.fill(LAST_P, null);
        java.util.Arrays.fill(LAST_E, null);
        TOWN.clear();
        RECENT_IN.clear();
        IDLE.clear();
        AIR.clear();
        CityAirlift.reset();
        FORCED.clear();
        ORDERS.clear();
        SHAPES_SENT.clear();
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
        if(!FORCED.isEmpty()||!sd.siege.isEmpty()||CampaignFront.current(d)!=null)return "已有战斗进行中";
        if(sd.taken.contains(slot))return "该城已占领";
        if(!enabled(d)){d.config.values.put("city_siege",1d);d.setDirty();}
        sd.territory.prepare(l,d,sd);
        if(!sd.territory.ready(slot))return "正在核对行省地形，请稍后再施行";
        board.start(l);
        all(l,"§6[攻城] "+townName(CampaignCityData.get(l),slot)+" "+board.mode()+"开始，2 小时内须占领新区域");
        if(board.landing(slot)){
            CampaignCityData cd=CampaignCityData.get(l);
            all(l,"§b[登陆战] "+board.destination()+" · 城心 "+cd.x[slot]+", "+cd.z[slot]+"。航母靠岸 300 格内自动投放驻军。无航母参与时，下船站稳输入 /campaign squad land 集合步兵。");
        }
        return "计划已施行";
    }

    public static String land(ServerPlayer p){
        ServerLevel l=p.serverLevel();
        if(l!=l.getServer().overworld()||!p.isAlive()||p instanceof net.minecraftforge.common.util.FakePlayer)return "§c请在主世界登陆";
        OperationBoard b=OperationBoard.get(l);
        int slot=b.active();
        if(!b.landing(slot))return "§c当前没有施行中的登陆战";
        CampaignSavedData d=CampaignSavedData.get(l);
        CampaignCityData cd=CampaignCityData.get(l);
        if(!d.enabled||!d.initialized||d.paused||!enabled(d)||!b.matches(cd,slot)||!CampaignCityBuild.operational(cd,slot))return "§c战役暂停或城市尚未建成";
        if(CampaignIntel.exempt(d,p))return "§c请切换生存模式参加登陆战";
        if(CampaignSiegeData.get(l).taken.contains(slot))return "§c该城已占领";
        if(b.carrier(l,cd,slot,false))return OperationBoard.CARRIER_NOTICE;
        if(!LandingRules.near(p.getX()-cd.x[slot],p.getZ()-cd.z[slot],cd.radius[slot]))
            return "§c请靠近 "+townName(cd,slot)+"（城心 "+cd.x[slot]+", "+cd.z[slot]+"），"+b.destination();
        if(!p.onGround()||p.isPassenger()||p.isInWater()||CampaignIntel.playerShip(p)!=0)return "§c请先下船，在岸上站稳";
        int left=b.remaining(p.getUUID());
        if(left==0)return "§c本次登陆的步兵已全部派出";
        int made=FriendGroup.land(p,left);
        if(made==0)return "§c请面向前方 6–10 格的平整空地，或检查友军上限。未扣名额";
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
        watchHealth(l, d);
        // a player who left gets the outlines again when back (the client forgets them on logout)
        Set<UUID> online = new HashSet<>();
        for (ServerPlayer p : l.players()) online.add(p.getUUID());
        for (Set<UUID> sent : SHAPES_SENT.values()) sent.retainAll(online);
        OperationBoard board=OperationBoard.get(l);
        int target=board.active();
        if(target>=0){
            boolean invalid=target>=slots||!board.matches(cd,target)||sd.taken.contains(target);
            if(invalid||board.expired()){
                if(target<slots)finish(l,d,sd,target,false);
                else board.end(target);
                all(l,invalid?"§e[攻城] 目标已变更，计划取消":"§e[攻城] 两小时未占领新区域，计划失败");
                return;
            }
        }
        for (int slot=0;slot<slots;slot++) {
            boolean planned=target==slot;
            if(!planned&&!sd.siege.containsKey(slot)&&!FORCED.contains(slot))continue;
            if(planned){
                if(!CampaignCityBuild.operational(cd,slot)){board.phase("等待建成",0,0);continue;}
            }
            if(!CampaignCityBuild.operational(cd,slot)||sd.taken.contains(slot))continue;
            SiegeCity city = city(cd, sd, slot);
            // PL-016 S5 (11-12 audit): a saved siege whose sectors are being cut again after a reload waits for them - it no longer falls
            // through to the start gate (prerequisite hints mid-siege; a cut finishing between the two calls restarted the siege)
            if (city == null && sd.siege.containsKey(slot)) continue;
            if (city == null) {
                if (FORCED.contains(slot)) { if (begin(l, d, cd, sd, slot)) FORCED.remove(slot); }
                else if(planned){
                    board.phase("划分城区",0,0);
                    if(begin(l,d,cd,sd,slot))board.phase("争夺中",0,CITY[slot].sectors);
                }
                continue;
            }
            run(l, d, cd, sd, slot, city);
            if(planned&&!city.won())board.phase("争夺中",city.held(),city.sectors);
        }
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
            SECTORS[s] = null;
            PREP[s] = null;
            REPLAN[s] = null;
            REPLAN_ASKED[s] = false;
            WANTED[s] = 0;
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
        boolean busy = CampaignFront.current(d) != null || anotherSiege(sd, slot);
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

    /** The siege starts (after the prerequisites, or forced by /campaign siege test); false while the sectors are still being cut. */
    private static boolean begin(ServerLevel l, CampaignSavedData d, CampaignCityData cd, CampaignSiegeData sd, int slot) {
        SiegeSectors sec = sectors(d, cd, sd, slot);
        if (sec == null) return false;   // still cutting (planner pool) or waiting for a plan; next second
        SiegeCity city = SiegeCity.of(slot, capital(cd, slot), sec, cd.x[slot], cd.z[slot], cd.seed[slot]);
        CITY[slot] = city;
        OperationBoard.get(l).beginRewards(slot);
        TOWN.remove(slot);RECENT_IN.remove(slot);
        if (!HOUSES.containsKey(slot)) {
            CityPlan plan = CampaignCityBuild.planOf(slot);
            indexHouses(slot, plan == null ? CampaignCityBuild.replan(cd, slot) : CompletableFuture.completedFuture(plan));
        }
        sd.siege.put(slot, city.pack());
        sd.setDirty();
        if(sd.raid.defending(slot)){
            for(var cap:city.cap){cap.holder=SiegeCapture.OURS;cap.v=1;}
            sd.siege.put(slot,city.pack());
            all(l,"§c[守城] "+townName(cd,slot)+" 遭到反攻，守住至少一个街区 30 分钟");
            return true;
        }
        garrison(l, d, slot, city, sec, players(l, d, centre(cd, slot), cd.radius[slot] + IN_TOWN).size());
        all(l, "§c[攻城] " + townName(cd, slot) + "攻城开始！共 " + sec.zones.size() + " 个区块，全部拿下即攻占（区块边界在 Xaero 世界地图上）");
        RadarAddonMod.LOGGER.info("[Siege] town {} (zone {}) siege begins: {} sectors {}", slot, zoneOf(slot), sec.zones.size(), sec.zones);
        return true;
    }

    /** The defenders queued when a siege begins: soldier squads into the sectors (SiegeCity.garrisonSquads) and the garrison's
     *  tanks to the square (SiegeDirector.garrison, for S5). The ground side takes them off the queues like the director's orders. */
    public static boolean posts(ServerLevel l,int slot){
        var b=OperationBoard.get(l);return b.active()!=slot||"地面战".equals(b.mode());
    }
    public static UUID remoteSponsor(ServerLevel l,int slot){
        var b=OperationBoard.get(l);return b.active()==slot?b.sponsor():null;
    }
    public static CityDefense defense(ServerLevel l,int slot){
        return slot<0?null:OperationBoard.get(l).defense(slot);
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
        CityDefense pair=board.defense(slot);
        if(pair==null)return;
        int live=CampaignSiegeTanks.BOARD.liveTanks(slot);
        int open=(pair.has(CityCorps.MECHANIZED)?
                (board.guardReady(0,d.clock) && d.clock>=d.heavy.due(slot,"n1000")?1:0)+(board.guardReady(1,d.clock)?1:0):0)
                +(pair.has(CityCorps.BIONIC) && board.guardReady(0,d.clock) && d.heavy.free(l,d,slot,"s50")?1:0)
                +(pair.has(CityCorps.MOTORIZED)?
                  (board.motorWait(d.clock,0)==0?1:0)+(board.motorWait(d.clock,1)==0?1:0):0);
        if(open==0 || live>=pair.vehicleCap()
                ||tankOrders.stream().anyMatch(o->o.town==slot)
                ||CampaignSiegeTanks.BOARD.pending().stream().anyMatch(o->o.zone==slot))return;
        int sector=city.squareSector();
        if(sector<0||city.cap[sector].holder!=SiegeCapture.FOE){
            sector=0;
            while(sector<city.sectors&&city.cap[sector].holder!=SiegeCapture.FOE)sector++;
            if(sector==city.sectors)return;
        }
        SiegeZone t=sec.zones.get(sector);
        tankOrders.addLast(new CampaignSiegeTankOrder(slot,Math.min(open,pair.vehicleCap()-live),sector,t.x+.5,t.z+.5,d.clock));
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

    private static void garrison(ServerLevel l, CampaignSavedData d, int slot, SiegeCity city, SiegeSectors sec, int inTown) {
        int phase=CampaignNuke.phase(l,slot);
        if(phase==1)return;
        int players = Math.max(1, inTown);
        city.infantryCap = SiegeDirector.scaled((int)d.config.get("siege_infantry_cap"), players);
        int soldiers = 0;
        boolean mechanized=mechanized(l,slot);
        if (infantry != null && infantry.available(l, slot)) {
            int[][] groups=city.garrisonSquads();
            if(jointGarrison(l,slot,sec,java.util.Arrays.asList(groups),d.clock)){
                for(var order:infantryOrders)if(order.town==slot)soldiers+=order.count;
            }else for (int[] sq : groups) {
                SiegeZone t = sec.zones.get(sq[0]);
                infantryOrders.addLast(new CampaignSiegeInfantryOrder(slot,0,sq[1],sq[0],t.x+.5,t.z+.5,d.clock));
                soldiers+=sq[1];
            }
        }
        if(phase==2)return;
        if(!mechanized && motorized(l,slot)){requestVehicle(l,d,slot,city,sec);return;}
        // A planned mechanized garrison requests the existing cap. S5 still checks
        // global capacity and safe sectors before admitting any virtual vehicle.
        int sq = city.squareSector(), tanks = mechanized ? defense(l,slot).vehicleCap() : SiegeDirector.garrison(players, city.capital);
        if (sq >= 0) {
            SiegeZone t = sec.zones.get(sq);
            tankOrders.addLast(new CampaignSiegeTankOrder(slot, tanks, sq, t.x + .5, t.z + .5, d.clock));
        }
        RadarAddonMod.LOGGER.info("[Siege] town {} garrison: {} soldiers in squads{}, {} tanks ordered to the square", slot, soldiers, infantry == null ? " (no soldier runtime)" : "", tanks);
    }

    /** The siege state of a town: in memory, or loaded from the save (null when there is no siege or its sectors are not ready). */
    private static SiegeCity city(CampaignCityData cd, CampaignSiegeData sd, int slot) {
        if (CITY[slot] != null) return CITY[slot];
        int[] saved = sd.siege.get(slot);
        if (saved == null) return null;
        SiegeSectors sec = SECTORS[slot] != null ? SECTORS[slot] : cutFromSeeds(sd, cd, slot);
        if (sec == null) return null;
        SiegeCity city = SiegeCity.of(slot, capital(cd, slot), sec, cd.x[slot], cd.z[slot], cd.seed[slot]);
        if (!city.unpack(saved)) RadarAddonMod.LOGGER.warn("[Siege] town {} saved siege does not fit its sectors; its sectors start fresh", slot);
        else CampaignBridgehead.restored(slot,cd.seed[slot],city);
        CITY[slot] = city;
        if (!HOUSES.containsKey(slot)) {
            CityPlan plan = CampaignCityBuild.planOf(slot);
            indexHouses(slot, plan == null ? CampaignCityBuild.replan(cd, slot) : CompletableFuture.completedFuture(plan));
        }
        return city;
    }

    /** The town's sectors once cut; null while the cut runs on the planner pool or its plan is not in memory yet. */
    /**
     * The town's sectors once cut; null while waiting. Seeds come, in order, from: the saved seeds; the plan in memory
     * (CampaignCityBuild.planOf: only during the session the town was built in); a re-plan from its ground snapshot
     * (CampaignCityBuild.replan, S4a: only for a town built by the current planner version); else, after PLAN_WAIT, the plain cut
     * (square + quarters A-D, SiegeSeeds.fallback) - every town built before the current planner. Whatever is used is saved.
     */
    private static SiegeSectors sectors(CampaignSavedData d, CampaignCityData cd, CampaignSiegeData sd, int slot) {
        if (SECTORS[slot] != null) return SECTORS[slot];
        SiegeSectors fromSeeds = cutFromSeeds(sd, cd, slot);
        if (fromSeeds != null || PREP[slot] != null) return fromSeeds;
        if (WANTED[slot] == 0) WANTED[slot] = Math.max(1, d.clock);
        int cx = cd.x[slot], cz = cd.z[slot], r = cd.radius[slot], level = cd.ey[slot];
        CityPlan plan = CampaignCityBuild.planOf(slot);
        if (plan == null && REPLAN[slot] != null && REPLAN[slot].isDone()) {
            try { plan = REPLAN[slot].join(); } catch (RuntimeException e) { RadarAddonMod.LOGGER.error("[Siege] town {} re-plan failed", slot, e); }
            REPLAN[slot] = null;
        }
        if (plan == null && !REPLAN_ASKED[slot]) {
            REPLAN_ASKED[slot] = true;
            REPLAN[slot] = CampaignCityBuild.replan(cd, slot);   // null: no snapshot, or built by another planner version
        }
        if (plan != null) {
            CityPlan from = plan;
            indexHouses(slot, CompletableFuture.completedFuture(from));
            PREP[slot] = CompletableFuture.supplyAsync(() -> SiegeSectors.cut(SiegeSeeds.of(from), SiegeSeeds.disc(cx, cz, r)), CampaignCityBuild.pool());
            return null;
        }
        if (REPLAN[slot] != null || d.clock - WANTED[slot] < PLAN_WAIT) return null;
        RadarAddonMod.LOGGER.info("[Siege] town {} has no plan to read (built by planner v{}): cut plainly into square + quarters", slot, cd.planner[slot]);
        PREP[slot] = CompletableFuture.supplyAsync(() -> SiegeSectors.cut(SiegeSeeds.fallback(cx, cz, r, level), SiegeSeeds.disc(cx, cz, r)), CampaignCityBuild.pool());
        return null;
    }

    /** Sectors from the saved seeds (cut once on the planner pool, then cached); null while cutting or without saved seeds. */
    private static SiegeSectors cutFromSeeds(CampaignSiegeData sd, CampaignCityData cd, int slot) {
        if (SECTORS[slot] != null) return SECTORS[slot];
        CompletableFuture<SiegeSectors> f = PREP[slot];
        if (f != null) {
            if (!f.isDone()) return null;
            PREP[slot] = null;
            try {
                SiegeSectors sec = f.join();
                if (sec.zones.isEmpty()) { RadarAddonMod.LOGGER.warn("[Siege] town {} cut gave no sectors", slot); return null; }
                SECTORS[slot] = sec;
                if (!sd.seeds.containsKey(slot)) { sd.seeds.put(slot, SiegeSeeds.pack(sec.zones)); sd.setDirty(); }
                return sec;
            } catch (RuntimeException e) {
                RadarAddonMod.LOGGER.error("[Siege] town {} sector cut failed", slot, e);
                return null;
            }
        }
        List<SiegeZone> seeds = SiegeSeeds.unpack(sd.seeds.get(slot));
        if (seeds.isEmpty()) return null;
        int cx = cd.x[slot], cz = cd.z[slot], r = cd.radius[slot];
        PREP[slot] = CompletableFuture.supplyAsync(() -> SiegeSectors.cut(seeds, SiegeSeeds.disc(cx, cz, r)), CampaignCityBuild.pool());
        return null;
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
        if (sec == null) return;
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
            if(p.owner()==null)return;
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
        int liveTanks = 0, contact = 0;
        for (CampaignUnit u : d.units.values()) {
            if (!u.alive()) continue;
            if (u.kind == CampaignKind.ARMOR && CampaignFront.flat(u.pos, c) <= r + NEAR) {
                liveTanks++;
                // PL-016 S5 (11-12 audit): only a hull on the ground holds a sector. A virtual T-72 (not built yet: no open street
                // round it, the real-tank budget full) is nowhere a player can see or shoot, yet it kept its sector from ever being taken
                if (u.live()) tally.enemy(sec, u.pos.x, u.pos.y, u.pos.z, ground(l, u.pos));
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
        CampaignBridgehead.update(l,d,slot,city,sec,near);
        com.yourname.radaraddon.campaign.soldier.SiegeAtmosphere.observe(l,slot,city,sec,tally,contact);
        if(!city.won()&&board.active()==slot){
            board.carrier(l,cd,slot,true);
            RegionOrders.remoteGroups(l).objectives(l,slot,sec,city);
            if(board.sponsor()!=null&&"空降作战".equals(board.mode())){
                int wave=l.random.nextInt(city.sectors);
                SiegeZone zone=sec.zones.get(wave);
                int room=com.yourname.radaraddon.campaign.soldier.RegionSquads.room(l,board.sponsor());
                if(room>0)CampaignLift.reinforce(l,slot,board.sponsor(),new Vec3(zone.x+.5,zone.level,zone.z+.5),
                        Math.min(room,10),CampaignSiegeData.frontInterval(l,slot,true,6000));
            }
        }
        if (infantry != null && !city.won())
            com.yourname.radaraddon.campaign.soldier.SiegePosts.step(l,slot,sec,city,near,d.clock);

        if (events(l, d, cd, slot, city, sec, recent, here, town)) {
            String victors=DispatchWire.unit(l,town,"我方攻城部队");
            finish(l, d, sd, slot, true);
            DispatchWire.town(l,slot,"city",victors,"解放城区，接管机场");
            return;
        }
        steer(l, d, slot, c, inTown);
        airTrace(l, d, slot);
        director(l, d, cd, slot, city, sec, inTown, liveTanks, contact);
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
                    all(l, "§9[攻城] " + townName(cd, slot) + "已攻占！城区与机场易主，城外节点仍须逐一夺取（+" + ev[2] + " 券）");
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
        SHAPES_SENT.remove(slot);
        if (won && sd.taken.add(slot)) sd.fronts.capture(slot);
        sd.territory.sync(sd);
        sd.siege.remove(slot);
        sd.setDirty();
        HOUSES.remove(slot);
        CampaignBridgehead.end(slot);
        CITY[slot] = null;
        TOWN.remove(slot);
        RECENT_IN.remove(slot);
        FORCED.remove(slot);
        ORDERS.remove(slot);
        LAST_P[slot] = null;
        LAST_E[slot] = null;
        tankOrders.removeIf(o -> o.town == slot);
        infantryOrders.removeIf(o -> o.town == slot);
        for (CampaignUnit u : d.units.values()) if (u.group == group(slot) && u.alive()) { u.task = "RETURN"; u.hostile = null; }
        if (infantry != null) infantry.end(l, slot);
        CampaignCityFlak.forget(slot);
    }

    /** Per siege aircraft: seconds it has had no player to go for (it goes home after IDLE_HOME). */
    private static final Map<UUID, Integer> IDLE = new HashMap<>();
    static final int IDLE_HOME = 180;

    /**
     * Once a second, the town's siege aircraft are kept on the players in town (user 11-06 test: they struck once, then circled):
     * a stronghold's aircraft are re-aimed by CampaignFront every second, these had only the target they were spawned with, and as
     * siege units they never give up on a lost contact. Each keeps its player while that player is in town and one it can hit
     * (a helicopter anyone, a fixed-wing aircraft only a player in a vehicle, as CampaignRuntime.acquire decides), else takes
     * another; a stale track is pointed at the player again; with nobody to go for for IDLE_HOME seconds it goes home.
     */
    private static void steer(ServerLevel l, CampaignSavedData d, int slot, Vec3 c, List<ServerPlayer> inTown) {
        for (CampaignUnit u : d.units.values()) {
            if (u.group != group(slot) || !u.alive() || !u.kind.mobile()) continue;
            if (!u.task.equals("REINFORCE") && !u.task.equals("ENGAGE") && !u.task.equals("INVESTIGATE")) continue;
            boolean heli = u.kind == CampaignKind.HELI;
            ServerPlayer pick = null;
            for (ServerPlayer p : inTown) {
                if (!heli && !airborne(l,slot) && CampaignIntel.playerShip(p) == 0) continue;
                if (p.getUUID().equals(u.hostile)) { pick = p; break; }
                if (pick == null) pick = p;
            }
            if (pick == null) {
                int idle = IDLE.merge(u.id, 1, Integer::sum);
                if (idle >= IDLE_HOME) { u.task = "RETURN"; u.hostile = null; IDLE.remove(u.id); d.setDirty(); }
                continue;
            }
            IDLE.remove(u.id);
            u.hostile = pick.getUUID();
            if (d.clock - u.trackSeen > CampaignIntel.TRACK_HOLD) {   // lost track: fly at the player again
                Vec3 at = CampaignIntel.playerPos(pick);
                u.lastKnown = new Vec3(at.x, at.y + (heli ? 40 : 150), at.z);
                u.lastSeen = d.clock;
                if (u.task.equals("ENGAGE") && u.pos.distanceTo(u.lastKnown) > 250) u.task = "REINFORCE";
            }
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
     * {@link #besieged} it holds across a reload while the town's sectors are cut again on the planner pool (11-12 audit: a busy pool
     * could keep besieged() false past the board's 60 s and send every defender home).
     */
    public static boolean running(ServerLevel l, CampaignSavedData d, int slot) {
        if (!enabled(d) || slot < 0 || slot >= MAX_SLOTS) return false;
        CampaignSiegeData sd = CampaignSiegeData.get(l);
        return sd.siege.containsKey(slot) && !sd.taken.contains(slot);
    }

    private static final java.util.Map<Integer,CompletableFuture<SiegeHouses>> HOUSES = new java.util.HashMap<>();

    static CompletableFuture<SiegeHouses> buildingIndex(int slot){return HOUSES.get(slot);}

    private static void indexHouses(int slot, CompletableFuture<CityPlan> plan) {
        if (plan == null || HOUSES.containsKey(slot)) return;
        HOUSES.put(slot, plan.thenApplyAsync(SiegeHouses::new, CampaignCityBuild.pool()).exceptionally(e -> {
            RadarAddonMod.LOGGER.warn("[Siege] no house map for {}", slot, e);
            return null;
        }));
    }

    private static SiegeHouses houses(int x, int z) {
        for (var entry : HOUSES.entrySet()) {
            SiegeSectors sectors = sectorsOf(entry.getKey());
            if (sectors != null && sectors.at(x,z) >= 0) return entry.getValue().getNow(null);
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

    /** The town is under siege right now. */
    public static boolean besieged(int slot) {
        return slot >= 0 && slot < MAX_SLOTS && CITY[slot] != null && !CITY[slot].won();
    }

    // ---------------- OP test commands (/campaign siege, CampaignSiegeCommands) ----------------

    /** Read only. SiegeCity.fill consumes the main director's capture events. */
    static int regionalSector(int slot) {
        if (!besieged(slot)) return -1;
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
        CampaignSite contest = CampaignFront.current(d);
        if (contest != null) return "§c据点 #" + contest.id + " 正在争夺（同一时间只打一场），等它结束再测" + note;
        int other = activeSlot();
        if (other >= 0) return "§c" + townName(cd, other) + "（城位 " + other + "）正在攻城，先 /campaign siege end" + note;
        FORCED.add(pick);
        boolean now = begin(l, d, cd, sd, pick);
        if (now) FORCED.remove(pick);
        int x = cd.x[pick], z = cd.z[pick], y = cd.ey[pick] + 40;
        return (now ? "§a" + townName(cd, pick) + "（城位 " + pick + "）攻城开始" : "§e" + townName(cd, pick) + "（城位 " + pick + "）区块切分中，最多约 15 秒后自动开打")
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

    /** /campaign siege end: the siege stops without a winner; the town stays the enemy's (and can be attacked again). */
    static String end(ServerLevel l) {
        int slot = activeSlot();
        if(slot<0)slot=OperationBoard.get(l).active();
        if (slot < 0 && FORCED.isEmpty()) return "§e当前没有攻城";
        CampaignSavedData d = CampaignSavedData.get(l);
        CampaignSiegeData sd = CampaignSiegeData.get(l);
        CampaignCityData cd = CampaignCityData.get(l);
        if (slot < 0) { FORCED.clear(); return "§a已取消等待中的测试攻城"; }
        finish(l, d, sd, slot, false);
        all(l, "§e[攻城] " + townName(cd, slot) + "的攻城已由管理员结束");
        RadarAddonMod.LOGGER.info("[Siege] town {} siege ended by an operator", slot);
        return "§a已结束 " + townName(cd, slot) + "（城位 " + slot + "）的攻城，士兵、待接单与防空状态已清";
    }

    // ---------------- the director's orders ----------------

    private static void director(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int slot, SiegeCity city, SiegeSectors sec,
                                 List<ServerPlayer> inTown, int liveTanks, int contact) {
        SiegeDirectorInput in = new SiegeDirectorInput();
        city.fill(in);
        if (in.frontTarget < 0) in.frontTarget = SiegeCity.busiest(LAST_P[slot]);   // nothing held yet: send them where the players are
        in.infantryBase = (int)d.config.get("siege_infantry_cap");
        in.players = Math.max(inTown.size(),java.util.Arrays.stream(LAST_P[slot]).sum()>0?1:0);
        in.newDeaths = deaths;
        in.newDamage = damage;
        deaths = 0;
        damage = 0;
        int phase=CampaignNuke.phase(l,slot);
        if(phase==1)return;
        in.enemiesNear = contact;
        // PL-016 S5 (11-12 audit): the town's own defenders (as the S5 cap counts them); every T-72 near the town counted node tanks too,
        // and a town beside a node's tank group never got a counterattack
        in.liveTanks = CampaignSiegeTanks.BOARD.liveTanks(slot);
        in.mechanized = mechanized(l,slot);
        in.airborne = airborne(l,slot);
        in.helicopterOnCooldown = in.airborne && CampaignSiegeData.get(l).helicopter[slot]!=0;
        in.infantry = infantry != null && infantry.available(l, slot);
        in.liveInfantry = infantry != null ? infantry.alive(l, slot)+RegionOrders.remote(l,null,slot) : 0;
        CityDefense pair=defense(l,slot);
        if(pair!=null){
            int sector=in.frontTarget;
            if(in.players>0){
                if(phase==0 && d.clock%100==0)requestVehicle(l,d,slot,city,sec);
                long interval=CampaignSiegeData.frontInterval(l,slot,false,city.clock<180?360:700);
                if(in.infantry && city.clock*20>=interval && sector>=0 && sector<sec.zones.size()){
                    for(CityCorps corps:List.of(pair.first,pair.second)){
                        for(SquadTemplate t:corps==CityCorps.BIONIC
                                ? List.of(corps.template(),SquadTemplate.ASH_FOG_WALKER) : List.of(corps.template())){
                            int free=room(l,slot,corps,t);
                            if(free<t.size() || SiegeInfantry.pendingGarrison(slot,t.order)
                                    || infantryOrders.stream().anyMatch(q->q.town==slot && q.kind==t.order))continue;
                            if(phase==0 && corps==CityCorps.AIR_ASSAULT){
                                if(d.clock%100==0)CityAirlift.request(l,d,slot,sector,sec.zones.get(sector),free,interval);
                            }else if(com.yourname.radaraddon.campaign.soldier.SiegeStrength.crossed((long)city.clock,interval))squad(slot,sec,sector,t,d.clock);
                        }
                    }
                }
            }
            // Joint corps pay from their own quotas. Keep the phase clock live without buying a second wave.
            if(!in.airborne){if(phase==0)city.director.step(in,1);return;}
        }
        // The residual garrison replenishes only on its doubled muster clock (pair above or SiegePosts).
        if(phase==2)return;
        for (ServerPlayer p : inTown) { if (CampaignIntel.airborne(l, p)) in.playersFlying = true; if (CampaignIntel.playerShip(p) != 0) in.playersInVehicles = true; }
        SiegeOrder o = city.director.step(in, 1);
        if (o == null || inTown.isEmpty()) return;
        RadarAddonMod.LOGGER.info("[Siege] town {} director {}", slot, o);
        ArrayDeque<String> log = ORDERS.computeIfAbsent(slot, k -> new ArrayDeque<>());
        long secs = Math.round(city.clock);
        log.addLast(String.format("%02d:%02d %s", secs / 60, secs % 60, o));
        while (log.size() > 8) log.pollFirst();
        ServerPlayer target = inTown.get((int) Math.floorMod(d.clock / 100, (long) inTown.size()));
        switch (o.kind) {
            case SiegeDirector.TANKS: {
                if (o.target < 0 || o.target >= sec.zones.size()) return;
                SiegeZone t = sec.zones.get(o.target);
                tankOrders.addLast(new CampaignSiegeTankOrder(slot, o.count, o.target, t.x + .5, t.z + .5, d.clock));
                break;
            }
            case SiegeDirector.GUN_HELI: for (int i = 0; i < o.count; i++) fly(l, d, cd, slot, GUN_HELI, target); break;
            case SiegeDirector.AA_HELI: for (int i = 0; i < o.count; i++) fly(l, d, cd, slot, AA_HELI, target); break;
            case SiegeDirector.JET: fly(l, d, cd, slot, JET, target); break;
            case SiegeDirector.BOMBERS: break; // sector capture owns the bomber wave
            case SiegeDirector.INFANTRY: {
                if (o.target < 0 || o.target >= sec.zones.size()) return;
                SiegeZone t = sec.zones.get(o.target);
                infantryOrders.addLast(new CampaignSiegeInfantryOrder(slot, in.mechanized ? MechanizedSquad.ORDER : 0, o.count, o.target, t.x + .5, t.z + .5, d.clock));
                break;
            }
            default:
        }
    }

    /** One siege aircraft, owned by the nearest intact node, entering ENTRY_R out on a random bearing, sent at the town (as
     *  CampaignFront.aim does for a stronghold). */
    private static void fly(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int slot, int type, ServerPlayer target) {
        Vec3 c = centre(cd, slot);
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
        boolean air=airborne(l,slot);
        CampaignKind k = CampaignSiege.KIND[type];
        double base = cd.ey[slot], a = l.random.nextDouble() * Math.PI * 2;
        Vec3 at;
        if (k == CampaignKind.HELI) at = new Vec3(c.x + Math.cos(a) * CampaignFront.ENTRY_R, base + CampaignRuntime.HELI_ALT, c.z + Math.sin(a) * CampaignFront.ENTRY_R);
        else { double[] p = SiegeAirEntry.order(c.x, c.z, base, a, l.random.nextDouble()); at = new Vec3(p[0], p[1], p[2]); }   // 1.5-3 km out, 220 up
        if(PatrolAir.blocked(d,air && k!=CampaignKind.HELI ? AirCorps.JETS.get(0)
                : CampaignSiege.blueprint(type,d.nextId)))return;
        CampaignUnit u = CampaignRuntime.newUnit(d, from, k, at);
        if(air){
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
        u.hostile = target.getUUID();
        u.lastKnown = new Vec3(c.x, base + (k == CampaignKind.HELI ? 70 : 180), c.z);
        u.lastSeen = d.clock;
        Vec3 dir = new Vec3(c.x - at.x, 0, c.z - at.z);
        u.vel = (dir.lengthSqr() < 1 ? new Vec3(0, 0, 1) : dir.normalize()).scale(u.kind.speed);
        d.setDirty();
        AIR.put(u.id, new SiegeAirState());
        RadarAddonMod.LOGGER.info("[Siege] town {} air {} {} ({}) ordered: virtual at {} {} {}, {} m from the centre, home node {}{}, after player {}",
                slot, k, u.contact, u.blueprint, Math.round(at.x), Math.round(at.y), Math.round(at.z), Math.round(Math.hypot(at.x - c.x, at.z - c.z)),
                from.id, from.disabled || from.nuked ? " (down: none standing)" : "", target.getGameProfile().getName());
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

    /** Players (not exempt) within r of c, horizontally. */
    private static List<ServerPlayer> players(ServerLevel l, CampaignSavedData d, Vec3 c, double r) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : l.players()) {
            if (!p.isAlive() || p instanceof net.minecraftforge.common.util.FakePlayer || CampaignIntel.exempt(d, p)) continue;
            if (CampaignFront.flat(CampaignIntel.playerPos(p), c) <= r) out.add(p);
        }
        return out;
    }

    /** Deaths and health lost since the last look, for the director (players only; vehicle damage is not counted yet). */
    private static void watchHealth(ServerLevel l, CampaignSavedData d) {
        for (ServerPlayer p : l.players()) {
            if (CampaignIntel.exempt(d, p)) continue;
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

    /**
     * The running siege for the snapshot key {@code siege} (null when none): town slot, zone, capital, name, the player's sector,
     * the head counts in it (hp players, he enemies, last second), held, holding paid / cap, the director's phase, paused, and per sector {kind, letter, x, z, holder, v x 1000, status}; the sector
     * outlines ({@code shapes}: per sector a list of loops, each an int array x0,z0,x1,z1,...) only the first time this player is
     * sent this town.
     */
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
                a.putByte("holder", (byte) city.cap[i].holder);
                a.putShort("v", (short) Math.round(city.cap[i].v * 1000));
                a.putByte("status", (byte) city.cap[i].status);
                rows.add(a);
            }
            t.put("sectors", rows);
            if (SHAPES_SENT.computeIfAbsent(slot, k -> new HashSet<>()).add(p.getUUID())) {
                ListTag shapes = new ListTag();
                for (int i = 0; i < city.sectors; i++) {
                    ListTag loops = new ListTag();
                    for (List<int[]> loop : sec.outlines.get(i)) {
                        int[] flat = new int[loop.size() * 2];
                        for (int k = 0; k < loop.size(); k++) { flat[2 * k] = loop.get(k)[0]; flat[2 * k + 1] = loop.get(k)[1]; }
                        loops.add(new IntArrayTag(flat));
                    }
                    shapes.add(loops);
                }
                t.put("shapes", shapes);
            }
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
