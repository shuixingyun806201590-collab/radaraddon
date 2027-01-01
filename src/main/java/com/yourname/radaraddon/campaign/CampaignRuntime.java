package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.strike.StrikeZoneOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class CampaignRuntime {
    private CampaignRuntime(){}
    public static boolean enabled(ServerLevel l){return VsPhysics.isLiveLevel(l)&&l.dimension()==Level.OVERWORLD&&CampaignSavedData.get(l).enabled;}
    /** Stop TAOV natural encounters inside the campaign footprint, including captured/excluded holes.
     * Called only from natural generation; explicit battles and other dimensions keep their own rules.
     */
    public static boolean blocksAmbientSpawn(ServerLevel l,double x,double z){
        if(!VsPhysics.isLiveLevel(l)||l.dimension()!=Level.OVERWORLD)return false;
        CampaignSavedData d=CampaignSavedData.get(l);
        if(d.venue!=null)return true;
        if(!d.enabled||!d.initialized)return false;
        for(CampaignRegion r:d.regions)if(CampaignSingleZone.inside(r.x,r.z,x,z))return true;
        return false;
    }
    /** Hot path (TAOV targeting mixins, entity join, flying weapons, sensors): O(1) by contact id or indexed ship id. */
    public static CampaignUnit unit(ServerLevel l,long id){if(id<=0||!VsPhysics.isLiveLevel(l)||l.dimension()!=Level.OVERWORLD)return null;CampaignSavedData d=CampaignSavedData.get(l);CampaignUnit u=d.contacts.get(id);if(u==null)u=d.byShip(id);return u!=null?u:CampaignConvoys.unit(l,id);}
    public static CampaignUnit component(CampaignSavedData d,CampaignNode n,CampaignKind k){if(n==null)return null;for(CampaignUnit u:d.units.values())if(u.node==n.id&&u.kind==k&&!u.retired)return u;return null;}
    /** 节点所在控制区（CampaignNode.zone，随机分配、重建时可变）；单一势力后不能再用 faction 当战区下标。 */
    public static CampaignRegion region(CampaignSavedData d,CampaignNode n){int i=n.zone;return i>=0&&i<d.regions.size()?d.regions.get(i):null;}
    /** 单位所属节点的控制区；节点行缺失时按旧规则 id/3。 */
    public static int zoneOf(CampaignSavedData d,int node){CampaignNode n=d.nodes.get(node);return n!=null?n.zone:node<0?-1:node/3;}
    public static boolean componentAlive(CampaignSavedData d,CampaignNode n,CampaignKind k){CampaignUnit u=component(d,n,k);return u!=null&&u.alive();}
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.level instanceof ServerLevel l)||!VsPhysics.isLiveLevel(l)||l.dimension()!=Level.OVERWORLD)return;
        CampaignSavedData d=CampaignSavedData.get(l);
        if(d.venue!=null){d.venue.tick(l,d);return;}
        FieldDispatchData.calendar(l,d);
        if (l.getGameTime()%10 == 0) d.patrols.tick(l,d);
        if(!d.enabled){CampaignFronts.inactive(l);CampaignVillageFarWork.clear(l);VillageContinuation.clear(l);CampaignConvoys.hold(l,true);return;}boolean held=d.paused||l.players().stream().noneMatch(p->observer(l,p));CampaignBodies.holdAll(l,d,held);CampaignConvoys.hold(l,held);if(held){CampaignVillageFarWork.clear(l);VillageContinuation.clear(l);for(CampaignUnit unit:d.units.values())if(unit.kind==CampaignKind.RADAR)com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(l,net.minecraft.core.BlockPos.containing(unit.pos));return;}
        CampaignBudget.begin(d.tickPace);
        try{run(l,d);}finally{CampaignBudget.end(d.clock);}
    }
    /** One campaign tick; each part's time is charged to CampaignBudget (slow ticks log where it went). */
    @SubscribeEvent public static void playerDown(net.minecraftforge.event.entity.living.LivingDeathEvent e){
        if(e.getEntity() instanceof ServerPlayer p&&p.serverLevel()==p.getServer().overworld()){
            CampaignSavedData d=CampaignSavedData.get(p.serverLevel());
            if(d.enabled)d.air.died(d,p.getUUID());
        }
    }
    private static void run(ServerLevel l,CampaignSavedData d){
        d.clock++;
        if(d.clock%20==0&&CampaignNuke.prune(d))d.setDirty(); // fallout zones last 3 h (user 10-26)
        if(d.clock%40==0)CampaignNuke.irradiate(l,d);
        com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.setEnabled(true);
        com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.prepare(l);
        com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.drain(l);
        if(!d.initialized)initialize(l,d);
        if(CampaignPacTest.prepare(l,d))return;
        if(d.clock%20==0)d.encounters.tick(l);else d.encounters.ensureBound(l);
        CampaignScars.removeStaticTanks(l,d);
        long t=System.nanoTime();
        // Short service window between the one-second scheduling passes.
        d.airframes.staging.tick(l,d);
        d.hullSupply.tick(l,d);
        t=CampaignBudget.mark(CampaignBudget.POOL,t);
        if(d.clock%20==1)d.air.losses.sample(l,d);
        CampaignCombat.tick(l,d);t=CampaignBudget.mark(CampaignBudget.COMBAT,t);CampaignThreats.tick(l,d);t=CampaignBudget.mark(CampaignBudget.THREATS,t);boolean moved=false;
        for(CampaignUnit u:new ArrayList<>(d.units.values())){
            if(!u.alive()){d.heavy.casualty(d,u);continue;}
            if(!u.kind.mobile())continue;
            if(u.supportTown>=0){PatrolAir.tick(l,d,u);if(!u.alive())continue;}
            if(u.air!=null&&u.hostile!=null&&u.air.fighter())AirRoute.boundary(l,d,u);
            if(u.live()&&d.clock%20==7)CampaignBodies.keepFromTaov(l,u); // PERF-PHYS: TAOV managers on our hull keep the long range
            if(u.live()){
                if(com.yourname.radaraddon.testflight.craft.AiAirframes.campaign(l,u))continue;
                if(u.shell)CampaignShell.tick(l,d,u);else CampaignBodies.update(l,d,u);moved=true;continue;
            }
            if(!u.representation.equals("VIRTUAL"))continue; // an interrupted transfer must reconcile before movement
            move(l,d,u);moved=true;
        }
        t=CampaignBudget.mark(CampaignBudget.UNITS,t);
        CampaignFront.animate(l,d); // the supply pallet lowered under a hovering transport
        t=CampaignBudget.mark(CampaignBudget.ANIMATE,t);
        CampaignWreck.tick(l,d); // shot-down aircraft spiral down before they are removed
        t=CampaignBudget.mark(CampaignBudget.WRECK,t);
        if(!CampaignPacTest.active(d))CampaignMlrs.tick(l,d); // the MLRS side mission's batteries ripple their salvos round by round
        CampaignConvoys.tick(l,d);
        CampaignGroundTanks.tick(l,d);
        if(!CampaignPacTest.active(d))CampaignCityFlak.tick(l,d); // PL-016 S4b: town air-defence guns (city_siege; works four times a second)
        t=CampaignBudget.mark(CampaignBudget.UNITS,t);
        if (CampaignCitySiege.enabled(d) && (!CampaignPacTest.active(d) || OperationBoard.get(l).active()>=0))
            CampaignFronts.advance(l,d);
        else CampaignFronts.inactive(l);
        NodeSites.tick(l,d);
        CampaignVillages.tick(l,d); // village scenery is incremental; also covers formerly empty DEPOT/STRIKE nodes
        t=CampaignBudget.mark(CampaignBudget.BASES,t);
        if(d.clock%20!=0)return;
        if(d.config.get(CampaignConfig.ENABLE_LEGACY_ROAMING_NODES)>0&&!CampaignPacTest.active(d)&&d.nodes.values().stream().filter(n->!n.depot()&&!n.temporary).count()<combatSlots(d))createNode(l,d);
        else if(!CampaignPacTest.active(d)&&d.layout==CampaignSingleZone.LAYOUT_SINGLE&&!d.nodes.containsKey(CampaignSingleZone.DEPOT_ID))createDepot(l,d); // ZONE-1: the zone's one engineer depot, after its combat nodes
        if(!CampaignPacTest.active(d)&&d.clock%200==0)rebalance(l,d);
        t=CampaignBudget.mark(CampaignBudget.NODES,t);
        for(CampaignNode n:d.nodes.values()){
            CampaignPacCycle.tick(d,n);
            if(n.pacRepairAt<0)n.legacyRepair=false;
            CampaignBases.tick(l,d,n);
            t=CampaignBudget.mark(CampaignBudget.BASES,t);
            updateNode(l,d,n);
            d.air.losses.observe(d,n,null);
            t=CampaignBudget.mark(CampaignBudget.NODES,t);
        }
        if(!CampaignPacTest.active(d))CampaignFront.tick(l,d);t=CampaignBudget.mark(CampaignBudget.FRONT,t);
        if(!CampaignPacTest.active(d)||OperationBoard.get(l).active()>=0)CampaignCitySiege.tick(l,d);t=CampaignBudget.mark(CampaignBudget.FRONT,t); // PL-016 S3: town sieges (city_siege, default off)
        if(!CampaignPacTest.active(d))CampaignIntruders.tick(l,d);t=CampaignBudget.mark(CampaignBudget.INTRUDERS,t);
        if(!CampaignPacTest.active(d))FrontHelicopters.tick(l,d);
        d.air.tick(l,d);
        CampaignBodies.schedule(l,d);t=CampaignBudget.mark(CampaignBudget.SCHEDULE,t);
        CampaignIntel.tick(l,d);t=CampaignBudget.mark(CampaignBudget.INTEL,t);
        if(!CampaignPacTest.active(d))CampaignRaids.tick(l,d);t=CampaignBudget.mark(CampaignBudget.RAIDS,t);
        d.hullSupply.forecast(l,d);CampaignBudget.mark(CampaignBudget.POOL,t);
        d.prune();
        // Moving units, live battles and node state changes persist; an idle campaign only persists its clock once a minute.
        if(moved||d.clock%1200==0||d.nodes.values().stream().anyMatch(n->n.battleStart>=0||n.inTransit!=null||n.placing))d.setDirty();
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof ServerLevel l){CampaignVillageFarWork.clear(l);VillageContinuation.clear(l);CampaignIntel.clear(l);CampaignSight.clear();CampaignCombat.clear(l);com.yourname.radaraddon.vs2.KinematicShipVelocity.clear();CampaignEmcon.clear();java.util.Arrays.fill(COAST,null);java.util.Arrays.fill(SITE_MISSES,0);CampaignTerrain.clearCache(l);CampaignVehicles.clearEnsureBackoff();CampaignIntruders.clear();CampaignWreck.clear();CampaignFront.clearTransient();CampaignCitySiege.clear();}}
    static void preparePacTest(ServerLevel l,CampaignSavedData d){if(!d.initialized)initialize(l,d);if(d.nodes.values().stream().noneMatch(n->!n.depot()))createNode(l,d);}
    private static void initialize(ServerLevel l,CampaignSavedData d){
        // ZONE-1 (PL-028, user 11-23): a new campaign is one large irregular zone from the world seed (card v2). Old saves
        // were initialized long ago and keep their four zones (layout 0); only this point writes layout 1.
        if(d.regions.isEmpty()){initializeSingle(l,d);return;}
        // 单一敌对势力（用户 10-19）：四个地理战区同色，共 12 节点，每区 3 个。
        int[] colors={0xDE7164,0xDE7164,0xDE7164,0xDE7164};Random r=new Random(l.getSeed()^0x43414d504149474eL);
        for(int f=0;f<4;f++){CampaignRegion region=new CampaignRegion();region.id=f;region.color=colors[f];double cx=(f%2==0?-1:1)*10000,cz=(f<2?-1:1)*10000;
            for(int i=0;i<12;i++){double a=i*Math.PI/6,rad=6200+r.nextDouble()*1600;region.x[i]=cx+Math.cos(a)*rad;region.z[i]=cz+Math.sin(a)*rad;}
            addExclusions(l,region);
            d.regions.add(region);}
        d.initialized=true;d.setDirty();
    }
    /** The no-go discs of a new zone (both layouts): the spawn 3000, players' beds 2000, AI deny zones. */
    private static void addExclusions(ServerLevel l,CampaignRegion region){
        var spawn=l.getSharedSpawnPos();region.exclusions.add(new Vec3(spawn.getX(),3000,spawn.getZ()));
        for(var player:l.getServer().getPlayerList().getPlayers()){var bed=player.getRespawnPosition();if(bed!=null&&player.getRespawnDimension()==l.dimension()&&region.exclusions.size()<128)region.exclusions.add(new Vec3(bed.getX(),2000,bed.getZ()));}
        for(var tag:com.yourname.radaraddon.harbor.AiDenyZoneStorage.get(l).save(new net.minecraft.nbt.CompoundTag()).getList("Zones",10)){var row=(net.minecraft.nbt.CompoundTag)tag;var p=net.minecraft.core.BlockPos.of(row.getLong("P"));if(region.exclusions.size()<128)region.exclusions.add(new Vec3(p.getX(),row.getInt("R"),p.getZ()));}
    }
    /** ZONE-1 (card v3): the zone is the one CampaignZoneSpec read or wrote at server start (the same polygon terrain uses). */
    private static void initializeSingle(ServerLevel l,CampaignSavedData d){
        CampaignZoneSpec.Spec spec=CampaignZoneSpec.current();
        if(spec==null||spec.seed!=l.getSeed()){spec=CampaignZoneSpec.compute(l.getSeed(),CampaignZoneConfig.params());RadarAddonMod.LOGGER.warn("Campaign single zone: no zone file read at start for this world, computed from the seed and config");}
        CampaignRegion region=new CampaignRegion();region.id=0;region.color=0xDE7164;region.x=spec.xs();region.z=spec.zs();addExclusions(l,region);d.regions.add(region);
        double[] c=CampaignSingleZone.centroid(region.x,region.z);
        d.layout=CampaignSingleZone.LAYOUT_SINGLE;d.zoneQuad=new int[]{spec.quadrant,(int)Math.round(c[0]),(int)Math.round(c[1]),CampaignSingleZone.SHAPE_VERSION};
        RadarAddonMod.LOGGER.info("Campaign single zone (shape v{}): quadrant {}, centroid {},{}, area {} km2, nearest {} m from origin, vertices x={} z={}",CampaignSingleZone.SHAPE_VERSION,spec.quadrant,(int)c[0],(int)c[1],Math.round(CampaignSingleZone.area(region.x,region.z)/1e6),Math.round(CampaignSingleZone.distance(region.x,region.z,0,0)),java.util.Arrays.toString(java.util.Arrays.stream(region.x).mapToLong(Math::round).toArray()),java.util.Arrays.toString(java.util.Arrays.stream(region.z).mapToLong(Math::round).toArray()));
        d.initialized=true;d.setDirty();
    }
    /** Combat node slots: 12 in the four zones, 14 in the single zone (skip depot 12). */
    static int combatSlots(CampaignSavedData d){return d.layout==CampaignSingleZone.LAYOUT_SINGLE?CampaignSingleZone.COMBAT:12;}
    static int maxPerZone(CampaignSavedData d){return d.layout==CampaignSingleZone.LAYOUT_SINGLE?CampaignSingleZone.COMBAT:MAX_PER_ZONE;}
    /** ZONE-1: the type the single zone still lacks (fixed order; destroyed nodes keep their slot; inland fallback keeps the fixed single-zone mix). */
    static String singleNeeded(CampaignSavedData d,int self){
        int pac=0,radar=0,strike=0,coastal=0;
        for(CampaignNode n:d.nodes.values()){if(n.id==self||n.depot()||n.temporary)continue;switch(n.type){case "PAC"->pac++;case "RADAR"->radar++;case "STRIKE"->strike++;case "COASTAL"->coastal++;default->{}}}
        return CampaignSingleZone.nextType(pac,radar,strike,coastal,COAST[0]==Boolean.FALSE);
    }
    /** ZONE-1: the one engineer depot (id 12) through the same siting and component path as any node; destroyed, it is not rebuilt (updateNode). */
    private static void createDepot(ServerLevel l,CampaignSavedData d){
        int id=CampaignSingleZone.DEPOT_ID;for(CampaignUnit u:d.units.values())if(u.node==id)return; // a set-aside row's units still hold the id
        Random r=new Random(mix(l.getSeed()^id*0x9E3779B97F4A7C15L^d.clock*0xC2B2AE3D27D4EB4FL));Vec3 site=pickSite(l,d,0,r,-1,false);
        if(site==null){SITE_MISSES[0]++;return;}
        CampaignNode n=new CampaignNode();n.id=id;n.faction=0;n.zone=0;n.type="DEPOT";n.pos=site;n.reserve=(int)d.config.get("reserve");n.nextPatrol=d.clock+d.config.ticks("patrol_min");d.nodes.put(id,n);createComponents(l,d,n);
        RadarAddonMod.LOGGER.info("Campaign single zone: engineer depot {} at {}",id,site);
    }
    private static void createNode(ServerLevel l,CampaignSavedData d){
        // Never reuse the id of a set-aside node row: its surviving units still reference it.
        Set<Integer> used=new HashSet<>(d.nodes.keySet());for(CampaignUnit u:d.units.values())used.add(u.node);if(d.layout==CampaignSingleZone.LAYOUT_SINGLE)used.add(CampaignSingleZone.DEPOT_ID);
        int slots=combatSlots(d)+(d.layout==CampaignSingleZone.LAYOUT_SINGLE?1:0),id=0;while(id<slots&&used.contains(id))id++;if(id>=slots)return;
        // Seeds one apart gave java.util.Random nearly the same first draws, so zone and type came out correlated (whole zones of one type, 10-19): mix first.
        Random r=new Random(mix(l.getSeed()^id*0x9E3779B97F4A7C15L^d.clock*0xC2B2AE3D27D4EB4FL));
        // 每个控制区节点数不固定（用户 10-19）：随机控制区（单区上限 MAX_PER_ZONE）、随机选址；类型先补齐每区一个 PAC、一个岸舰，其余随机。
        int f=pickZone(d,r,-1);if(f<0)return;String need=d.layout==CampaignSingleZone.LAYOUT_SINGLE?singleNeeded(d,-1):needed(d,f,-1);if(need==null&&d.layout==CampaignSingleZone.LAYOUT_SINGLE)return;String type=need!=null?need:d.config.nodeType(r);Vec3 site=pickSite(l,d,f,r,-1,type);
        // Use an inland fallback only if there really is no coast; otherwise try again next round (players nearby, spacing).
        if(site==null&&type.equals("COASTAL")){if(hasCoast(l,d,f)){SITE_MISSES[f]++;return;}if(d.layout!=CampaignSingleZone.LAYOUT_SINGLE)type="PAC";site=pickSite(l,d,f,r,-1,type.equals("PAC")?"PAC":"INLAND");}
        if(site==null){SITE_MISSES[f]++;return;}SITE_MISSES[f]=0;
        CampaignNode n=new CampaignNode();n.id=id;n.faction=0;n.zone=f;n.type=type;n.pos=site;n.reserve=(int)d.config.get("reserve");n.nextPatrol=d.clock+d.config.ticks("patrol_min")+r.nextLong(Math.max(1,d.config.ticks("patrol_max")-d.config.ticks("patrol_min")+1));d.nodes.put(id,n);createComponents(l,d,n);
    }
    private static double spacing(CampaignSavedData d,int self,double x,double z,double minimum){
        double nearest=Double.MAX_VALUE,pac=Double.MAX_VALUE;
        for(var n:d.nodes.values())if(n.id!=self){
            double distance=Math.hypot(n.pos.x-x,n.pos.z-z);
            nearest=Math.min(nearest,distance);
            if(minimum>0&&!n.temporary&&CampaignPacCycle.manages(n))pac=Math.min(pac,distance);
        }
        return NodeSpacing.score(nearest,pac,minimum);
    }
    static final int MAX_PER_ZONE=5;
    /** 随机挑一个未满的控制区；self 为正在重建的节点（不计入自身）。 */
    private static int pickZone(CampaignSavedData d,Random r,int self){
        List<Integer> open=new ArrayList<>();for(int f=0;f<d.regions.size();f++){int z=f;if(d.nodes.values().stream().filter(n->n.id!=self&&n.zone==z&&!n.depot()&&!n.temporary).count()<maxPerZone(d))open.add(f);}
        // Zones still missing their PAC / coastal battery come first.
        // ...unless such a zone keeps failing to yield a site (all sea / deny zones): then it no longer starves every other zone's build and rebuild.
        List<Integer> missing=open.stream().filter(z->(d.zoneCount()==1?singleNeeded(d,self):needed(d,z,self))!=null&&SITE_MISSES[z]<SITE_GIVE_UP).toList();
        List<Integer> pool=missing.isEmpty()?open:missing;
        return pool.isEmpty()?-1:pool.get(r.nextInt(pool.size()));
    }
    /** 每个控制区至少一个 PAC 防空、一个岸舰阵地（用户 10-19）；返回本区还缺的类型，齐了返回 null。本区连续选不到海岸址 COAST_GIVE_UP 次就当内陆区，不再要求岸舰。 */
    static String needed(CampaignSavedData d,int zone,int self){return needed(d,zone,self,false);}
    /** @param countDisabled true = a destroyed node still holds its slot (rebalance must not replace what the player just destroyed). */
    static String needed(CampaignSavedData d,int zone,int self,boolean countDisabled){
        boolean pac=false,coastal=false;
        for(CampaignNode n:d.nodes.values())if(n.id!=self&&n.zone==zone&&(countDisabled||!n.disabled)){pac|=n.type.equals("PAC");coastal|=n.coastal();}
        return !pac?"PAC":!coastal&&(zone<0||zone>=COAST.length||COAST[zone]!=Boolean.FALSE)?"COASTAL":null;
    }
    /** 各区有没有可建岸舰的海岸（按需探测一次；世界卸载清空）。null = 还没测。 */
    private static final Boolean[] COAST=new Boolean[4];
    /** 各区连续选址失败次数（世界卸载清空）；到 SITE_GIVE_UP 后不再优先该区。 */
    private static final int[] SITE_MISSES=new int[4];static final int SITE_GIVE_UP=5;
    /** 区内是否存在"陆地且 2500 格内有海"的点：区心周围 4 圈 × 12 方向取样（与 pickSite 的选址半径一致）。 */
    static boolean hasCoast(ServerLevel l,CampaignSavedData d,int f){
        if(f<0||f>=COAST.length||f>=d.regions.size())return false;if(COAST[f]!=null)return COAST[f];
        boolean found=false;
        if(d.layout==CampaignSingleZone.LAYOUT_SINGLE){CampaignRegion zone=d.regions.get(f);Random r=new Random(l.getSeed()^0x434f415354L); // ZONE-1: as many samples (48), spread over the zone
            for(int i=0;i<48&&!found;i++){double[] p=CampaignSingleZone.sample(zone.x,zone.z,r,CampaignSingleZone.SAMPLE_TRIES);if(p!=null&&zone.contains(p[0],p[1])&&StrikeZoneOps.isLand(l,p[0],p[1])&&CampaignTerrain.nearSea(l,p[0],p[1]))found=true;}}
        else{double cx=(f%2==0?-1:1)*10000,cz=(f<2?-1:1)*10000;
        for(double rad:new double[]{1800,2600,3400,4000})for(int i=0;i<12&&!found;i++){double a=i*Math.PI/6,x=cx+Math.cos(a)*rad,z=cz+Math.sin(a)*rad;
            if(d.regions.get(f).contains(x,z)&&StrikeZoneOps.isLand(l,x,z)&&CampaignTerrain.nearSea(l,x,z))found=true;}}
        COAST[f]=found;if(!found)RadarAddonMod.LOGGER.info("Campaign zone {} has no coast: no coastal battery required there",f);return found;
    }
    /**
     * 节点落位反复失败或被玩家基地占了：整个节点换址（部件保持相对布局，hp/弹量不变）。先在原址 120–360 格内找，找不到再在本区重新选址。
     * 原来只会每 5 秒重试同一处，节点永远不出现却照样以虚拟形态开火。
     */
    static void relocate(ServerLevel l,CampaignSavedData d,CampaignNode n,String why){
        if(n.placed||n.placing||n.strike()||n.disabled)return;
        String cause=n.diagnostic; // why the old site failed (seat search), logged with the move
        n.failedSites.addLast(new double[]{n.pos.x,n.pos.z});while(n.failedSites.size()>FAILED_SITES)n.failedSites.removeFirst();
        Vec3 site=null;
        for(int ring=1;ring<=3&&site==null;ring++)for(int i=0;i<12&&site==null;i++){double a=i*Math.PI/6+ring*.4,x=n.pos.x+Math.cos(a)*ring*120,z=n.pos.z+Math.sin(a)*ring*120;
            if(usable(l,d,n,x,z))site=new Vec3(Math.floor(x),surfaceY(l,x,z),Math.floor(z));}
        for(int k=0;k<4&&(site==null||nearFailed(n,site.x,site.z));k++)site=pickSite(l,d,n.zone,new Random(mix(l.getSeed()^d.clock^n.id*31L^k*0x9E3779B97F4A7C15L)),n.id,n.type);
        if(site!=null&&nearFailed(n,site.x,site.z))site=null;
        if(site==null){n.seatRetryAt=d.clock+1200;n.seatFails=0;n.diagnostic="换址失败("+why+")，1 分钟后再试";d.setDirty();return;}
        Vec3 delta=new Vec3(site.x-n.pos.x,0,site.z-n.pos.z);
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&!u.retired&&!CampaignSiegeTanks.siege(u)){ // PL-016 S5: a town defender only anchors on the node
            if(u.kind==CampaignKind.RADAR)com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(l,net.minecraft.core.BlockPos.containing(u.pos));
            Vec3 p=u.pos.add(delta);u.pos=new Vec3(p.x,surfaceY(l,p.x,p.z),p.z);u.pending=new net.minecraft.nbt.CompoundTag();}
        RadarAddonMod.LOGGER.info("Campaign node {} relocated ({}: {}) from {} to {}",n.id,why,cause,n.pos,site);
        n.targets=null;
        n.pos=site;n.seatFails=0;n.seatRetryAt=0;n.diagnostic="已换址（"+why+"）";n.lockShip=0;n.lockSince=-1;d.setDirty();
    }
    /** N-1: failed sites a node remembers, and how far a new site keeps from each (the ring search steps 120 blocks). */
    static final int FAILED_SITES=16;static final double FAILED_SITE_KEEP=90;
    static boolean nearFailed(CampaignNode n,double x,double z){for(double[] f:n.failedSites)if(Math.hypot(f[0]-x,f[1]-z)<FAILED_SITE_KEEP)return true;return false;}
    static boolean usable(ServerLevel l,CampaignSavedData d,CampaignNode n,double x,double z){
        if(nearFailed(n,x,z))return false; // N-1: not back to a site whose pads already failed (two failing sites, 14 s apart, for ever)
        if(n.zone<0||n.zone>=d.regions.size()||!d.regions.get(n.zone).contains(x,z)||d.layout==CampaignSingleZone.LAYOUT_SINGLE&&CampaignSingleZone.signedDistance(d.regions.get(n.zone).x,d.regions.get(n.zone).z,x,z)>-CampaignSingleZone.NODE_INSET||CampaignNuke.ruined(d,x,z)||CampaignTerrain.protectedArea(l,x,z)||StrikeZoneOps.blocked(l,x,z)||!StrikeZoneOps.isLand(l,x,z)||!CampaignTerrain.dry(l,x,z))return false;
        var region=d.regions.get(n.zone);
        boolean pac=CampaignPacCycle.manages(n);
        double min=pac?NodeSpacing.minimum(d.layout==CampaignSingleZone.LAYOUT_SINGLE,region.x,region.z):0;
        if(spacing(d,n.id,Math.floor(x),Math.floor(z),min)<0 ||
                RoadTargets.excludes(l,(int)Math.floor(x),(int)Math.floor(z),pac?(int)Math.ceil(d.config.get("threat_pac"))+128:250))return false;
        return !n.coastal()||Boolean.FALSE.equals(COAST[n.zone])||CampaignTerrain.nearSea(l,x,z);
    }
    static int surfaceY(ServerLevel l,double x,double z){return CampaignTerrain.genHeight(l,(int)Math.floor(x),(int)Math.floor(z),Heightmap.Types.WORLD_SURFACE_WG);}
    /** SplitMix64 finalizer: decorrelates nearby seeds before java.util.Random. */
    static long mix(long z){z=(z^(z>>>30))*0xBF58476D1CE4E5B9L;z=(z^(z>>>27))*0x94D049BB133111EBL;return z^(z>>>31);}
    /**
     * 旧档迁移（10-19）：已有 12 个节点不会再新建，扎堆的类型由这里补齐。只动本区类型有富余、还没布置方块、没开战的节点：
     * 退役旧部件、就地（岸舰不在海边则在本区另选海岸址）换成缺的类型。
     */
    private static void rebalance(ServerLevel l,CampaignSavedData d){
        if(d.layout==CampaignSingleZone.LAYOUT_SINGLE)return; // ZONE-1: the single zone is built in a fixed order; this old-save migration would turn spare nodes into coastal
        for(int f=0;f<d.regions.size();f++){
            String need=needed(d,f,-1,true);if(need==null||SITE_MISSES[f]>=SITE_GIVE_UP)continue;int zone=f; // a zone that keeps failing stops costing site searches every 10 s
            // Prefer a surplus node of this zone (converted in place); else move a spare one from a zone that keeps its own PAC/coastal and at least 2 nodes.
            CampaignNode donor=d.nodes.values().stream().filter(n->n.zone==zone&&!n.depot()&&idle(n)&&!n.type.equals(need)&&surplus(d,n)).min(Comparator.comparingInt(n->n.id)).orElse(null);
            long here=d.nodes.values().stream().filter(o->o.zone==zone&&!o.depot()).count();
            if(donor==null&&here<MAX_PER_ZONE)donor=d.nodes.values().stream().filter(n->n.zone!=zone&&!n.depot()&&idle(n)&&!n.strike()&&CampaignBases.nearFlat(l,n.pos)>1500&&needed(d,n.zone,n.id,true)==null&&d.nodes.values().stream().filter(o->o.zone==n.zone&&!o.disabled&&!o.depot()).count()>2)
                .min(Comparator.comparingInt(n->n.id)).orElse(null);
            if(donor==null)continue;
            Vec3 site=donor.pos;
            if(donor.zone!=zone||need.equals("PAC")||need.equals("COASTAL")&&!CampaignTerrain.nearSea(l,donor.pos.x,donor.pos.z)){
                site=pickSite(l,d,zone,new Random(mix(l.getSeed()^d.clock^donor.id)),donor.id,need);
                if(site==null){if(need.equals("COASTAL"))hasCoast(l,d,zone);SITE_MISSES[zone]++;continue;}
            }
            donor.zone=zone;convert(l,d,donor,need,site);
        }
    }
    /** 可以改造的节点：没布置方块、没在布置、没开战、没被毁。 */
    static boolean idle(CampaignNode n){return !n.disabled&&n.pacEmptyAt<0&&n.pacRepairAt<0&&!n.placed&&!n.placing&&n.battleStart<0&&n.blocks.isEmpty();}
    /** 换掉它本区仍有同类：雷达站随便换；PAC/岸舰要本区还有另一个同类。打击节点不动（绑着空袭战区）。 */
    static boolean surplus(CampaignSavedData d,CampaignNode n){
        if(n.type.equals("RADAR"))return true;if(!n.type.equals("PAC")&&!n.coastal())return false;
        return d.nodes.values().stream().anyMatch(o->o.id!=n.id&&o.zone==n.zone&&!o.disabled&&o.type.equals(n.type));
    }
    private static void convert(ServerLevel l,CampaignSavedData d,CampaignNode n,String type,Vec3 site){
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&!u.retired&&!CampaignSiegeTanks.siege(u)){u.retired=true;u.pending=new net.minecraft.nbt.CompoundTag();if(u.kind==CampaignKind.RADAR)com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(l,net.minecraft.core.BlockPos.containing(u.pos));}
        n.targets=null;n.legacyRepair=false;n.radarOffline=false;n.lossSent=false;n.radarKiller=null;
        n.type=type;n.pos=site;n.pacEmptyAt=-1;n.pacRepairAt=-1;n.diagnostic="";n.lockShip=0;n.lockSince=-1;n.fireWhy="";createComponents(l,d,n);d.setDirty();
        RadarAddonMod.LOGGER.info("Campaign node {} in zone {} converted to {} (zone composition)",n.id,n.zone,type);
    }
    /** 控制区内的陆地点：避开保护区/禁区/玩家 2500 格/其他节点 2200 格；找不到返回 null。 */
    static Vec3 pickSite(ServerLevel l,CampaignSavedData d,int f,Random r,int self,boolean coast){
        return pickSite(l,d,f,r,self,coast?"COASTAL":"DEPOT");
    }
    private static Vec3 pickSite(ServerLevel l,CampaignSavedData d,int f,Random r,int self,String type){
        boolean coast=type.equals("COASTAL"),pac=type.equals("PAC");
        var region=d.regions.get(f);
        double minimum=pac?NodeSpacing.minimum(d.layout==CampaignSingleZone.LAYOUT_SINGLE,region.x,region.z):0;
        double best=-1,bx=0,bz=0;
        double cx=(f%2==0?-1:1)*10000,cz=(f<2?-1:1)*10000;
        var trunks=CampaignTrunkRoads.net();
        for(int attempt=0;attempt<8;attempt++){
            double x,z;if(d.layout==CampaignSingleZone.LAYOUT_SINGLE){CampaignRegion zone=d.regions.get(f);double[] p=CampaignSingleZone.sample(zone.x,zone.z,r,CampaignSingleZone.SAMPLE_TRIES);if(p==null)continue;x=p[0];z=p[1];} // card v3: inside, 384 from the border (sea band) // ZONE-1: anywhere in the zone polygon
            else{double a=r.nextDouble()*Math.PI*2,rad=1800+r.nextDouble()*2200;x=cx+Math.cos(a)*rad;z=cz+Math.sin(a)*rad;}
            if(!coast && attempt<5 && !trunks.lines().isEmpty()) {
                var road=trunks.roadNear((int)x,(int)z,900);
                if(road!=null) {
                    double t=road.projection(x,z),dx=road.x1()-road.x0(),dz=road.z1()-road.z0();
                    double side=(140+24*attempt)/Math.hypot(dx,dz);
                    x=road.x0()+dx*t+dz*side; z=road.z0()+dz*t-dx*side;
                }
            }
            if(trunks.reserved((int)x,(int)z,32))continue;
            double sx=Math.floor(x),sz=Math.floor(z),score=spacing(d,self,sx,sz,minimum);
            if(score<=best||RoadTargets.excludes(l,(int)sx,(int)sz,pac?(int)Math.ceil(d.config.get("threat_pac"))+128:250))continue;
            if(CampaignTerrain.protectedArea(l,x,z)||!d.regions.get(f).contains(x,z)||StrikeZoneOps.blocked(l,x,z)||!StrikeZoneOps.isLand(l,x,z)||CampaignNuke.ruined(d,x,z))continue;
            double px=x,pz=z;
            if(l.players().stream().anyMatch(p->{Vec3 pp=CampaignIntel.playerPos(p);return Math.hypot(pp.x-px,pp.z-pz)<2500;}))continue;
            if(!CampaignTerrain.dry(l,x,z))continue; // marsh/shallows counted as land and left nodes stuck on site_water
            if(coast&&!CampaignTerrain.nearSea(l,x,z))continue;
            best=score;bx=sx;bz=sz;
            if(!pac||best>=14500||!CampaignBudget.room())break;
        }
        return best<0?null:new Vec3(bx,surfaceY(l,bx,bz),bz);
    }
    static void createComponents(ServerLevel l,CampaignSavedData d,CampaignNode n){
        // 打击节点没有实体组件：就是绑定该节点的空袭战区（StrikeZoneOps），炸毁走战区结算。
        if(n.strike()){StrikeZoneOps.beginCampaignZone(l,n.id,n.pos.x,n.pos.z);CampaignVehicles.add(l,d,n);return;} // optional mobile guard group only
        boolean pac=n.type.equals("PAC"),coastal=n.coastal();
        if(n.depot()){ // 工兵补给点：补给站（夺回的前提）+ 指挥所 + 两台工兵车
            CampaignKind[] kinds={CampaignKind.SUPPLY,CampaignKind.COMMAND,CampaignKind.ENGINEER,CampaignKind.ENGINEER};
            Vec3[] offsets={batteryOffset(l,n,kinds[0],0),batteryOffset(l,n,kinds[1],0),batteryOffset(l,n,kinds[2],0),batteryOffset(l,n,kinds[3],1)};
            for(int i=0;i<kinds.length;i++){Vec3 p=n.pos.add(offsets[i]);int y=l.getChunkSource().getGenerator().getBaseHeight((int)p.x,(int)p.z,Heightmap.Types.WORLD_SURFACE_WG,l,l.getChunkSource().randomState());rememberBattery(l,n,newUnit(d,n,kinds[i],new Vec3(p.x,y,p.z)));}
            CampaignVehicles.add(l,d,n);
            return;
        }
        CampaignKind[] kinds=pac?new CampaignKind[]{CampaignKind.RADAR,CampaignKind.PAC2,CampaignKind.PAC3,CampaignKind.COMMAND,CampaignKind.SUPPLY}
            :coastal?new CampaignKind[]{CampaignKind.RADAR,CampaignKind.ASM,CampaignKind.ASM,CampaignKind.COMMAND,CampaignKind.SUPPLY}
            :new CampaignKind[]{CampaignKind.RADAR,CampaignKind.COMMAND,CampaignKind.SUPPLY};
        Vec3[] offsets=new Vec3[kinds.length];Map<CampaignKind,Integer> occurrence=new EnumMap<>(CampaignKind.class);
        for(int i=0;i<kinds.length;i++){int index=occurrence.getOrDefault(kinds[i],0);offsets[i]=batteryOffset(l,n,kinds[i],index);occurrence.put(kinds[i],index+1);}
        for(int i=0;i<kinds.length;i++){Vec3 p=n.pos.add(offsets[i]);int y=l.getChunkSource().getGenerator().getBaseHeight((int)p.x,(int)p.z,Heightmap.Types.WORLD_SURFACE_WG,l,l.getChunkSource().randomState());rememberBattery(l,n,newUnit(d,n,kinds[i],new Vec3(p.x,y,p.z)));}
        addCiws(l,d,n);
        CampaignVehicles.add(l,d,n);
    }
    /** New component creation only: existing saved units keep their positions and repair uses the original unit position. */
    static Vec3 batteryOffset(ServerLevel l,CampaignNode n,CampaignKind kind,int occurrence){
        long seed=CampaignVillageLayout.seed(l.getSeed(),n.id,(int)Math.floor(n.pos.x),(int)Math.floor(n.pos.z));
        int[] p=CampaignBatteryLayout.offset(seed,kind.name(),occurrence);return new Vec3(p[0],0,p[1]);
    }
    private static void rememberBattery(ServerLevel l,CampaignNode n,CampaignUnit u){
        var data=CampaignVillageData.get(l);data.batteryHeadings.put(u.contact,CampaignVillageLayout.facing((int)(u.pos.x-n.pos.x),(int)(u.pos.z-n.pos.z)));data.setDirty();
    }
    static void inheritBatteryHeading(ServerLevel l,CampaignUnit old,CampaignUnit fresh){
        var data=CampaignVillageData.get(l);Integer heading=data.batteryHeadings.remove(old.contact);
        if(heading!=null){data.batteryHeadings.put(fresh.contact,heading);data.setDirty();}
    }
    /** Every armed node gets one independently dispersed CIWS. */
    static void addCiws(ServerLevel l,CampaignSavedData d,CampaignNode n){
        if(n.strike())return;
        Vec3 p=n.pos.add(batteryOffset(l,n,CampaignKind.CIWS,0));
        int y=l.getChunkSource().getGenerator().getBaseHeight((int)p.x,(int)p.z,Heightmap.Types.WORLD_SURFACE_WG,l,l.getChunkSource().randomState());
        rememberBattery(l,n,newUnit(d,n,CampaignKind.CIWS,new Vec3(p.x,y,p.z)));
    }
    /** 旧存档的节点没有近防炮：补一座（被毁的由 repairComponents 照常补建，这里只看从未有过的）。 */
    static void ensureCiws(ServerLevel l,CampaignSavedData d,CampaignNode n){
        if(n.strike()||n.disabled)return;
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&u.kind==CampaignKind.CIWS&&!u.retired)return;
        addCiws(l,d,n);d.setDirty();
    }
    static CampaignUnit newUnit(CampaignSavedData d,CampaignNode n,CampaignKind kind,Vec3 p){
        long id=d.allocate();CampaignUnit u=new CampaignUnit(UUID.randomUUID(),id,n.id,n.faction,kind,p);u.born=d.clock;u.skill=.35+(id%4)*.15;
        u.awaitingLift=u.kind==CampaignKind.ARMOR;
        u.blueprint=u.awaitingLift?CityDefense.N90:kind==CampaignKind.BOMBER?BOMBER_LOADOUTS[(int)Math.floorMod(mix(id),(long)BOMBER_LOADOUTS.length)]:kind==CampaignKind.SHIP?"default:xgetl":kind==CampaignKind.HELI?HELI_BLUEPRINT
            :(id%2==0?"default:noxes-FOX3":"default:noxes-FOX2");d.add(u);return u;
    }
    /** 轰炸机挂载（用户 10-19：鱼雷、水雷、AGM 和炸弹四种随机）；空袭陆上基地固定用炸弹型（CampaignRaids）。 */
    static final String[] BOMBER_LOADOUTS={"default:il-28bomb","default:il-28torpedo","default:il-28mine","default:il-28AGM"};
    static final String BOMBER_RAID="default:il-28bomb",HELI_BLUEPRINT="default:rseji-AGM",HELI_FALLBACK="default:rseji";
    static void disableObjectives(CampaignSavedData d,CampaignNode n){
        n.disabled=true;
        n.radarOffline=false;
        n.recoverAt=Math.max(n.pacRepairAt,d.clock+d.config.ticks("recovery"));
        d.setDirty();
    }

    private static void updateNode(ServerLevel l,CampaignSavedData d,CampaignNode n){
        if(n.occupied>=0 || n.temporary && n.disabled)return;
        if((n.coastal() || CampaignPacCycle.manages(n)) && !n.temporary)ReliefColumn.request(l,d,n);
        if(!n.disabled && NodeSites.eligible(n) && !CampaignPacTest.active(d) && !CampaignNuke.holds(d,n)){
            CampaignUnit radar=component(d,n,CampaignKind.RADAR);
            if(radar!=null&&!radar.alive())NodeSites.radarDown(d,n);
            if(n.radarOffline || n.pacRepairAt>=0){
                if(n.inTransit!=null){
                    CampaignUnit inbound=d.units.get(n.inTransit);
                    if(inbound!=null && inbound.alive() && "REINFORCE".equals(inbound.task))inbound.task="RETURN";
                    CampaignReinforcements.arrived(n,d.clock,d.config);
                    d.setDirty();
                }
                if(n.battleStart>=0)CampaignReinforcements.end(n,d.clock,d.config);
                if(NodeObjectives.cleared(n,radar!=null && !radar.alive())){
                    scuttle(l,d,n);
                    CampaignVehicles.abandon(l,d,n);
                    disableObjectives(d,n);
                    CampaignFront.contest(l,d,n);
                }else if(CampaignPacCycle.manages(n) && n.pacRepairAt>=0 && d.clock>=n.pacRepairAt && d.clock%20==0){
                    repairComponents(l,d,n);
                    CampaignPacCycle.tick(d,n);
                }
                return;
            }
        }
        if(n.disabled){if(n.battleStart>=0&&d.clock-n.lastCombat>d.config.ticks("lost_contact"))CampaignReinforcements.end(n,d.clock,d.config);
            // A destroyed depot is rebuilt only by CampaignFront (when a captured site needs one); a contested/captured node waits for its site.
            if(n.depot()||CampaignFront.holdsNode(d,n.id))return;
            if(d.config.get(CampaignConfig.ENABLE_LEGACY_ROAMING_NODES)>0&&d.clock>=n.recoverAt&&near(l,n.pos)>4000&&n.battleStart<0&&n.blocks.isEmpty())rebuild(l,d,n);return;}
        // A strike zone ended by /campaign disable (not destroyed: destruction disables the node first) is recreated instead of counting as destroyed.
        if(n.strike()&&!StrikeZoneOps.campaignZoneAlive(l,n.id))StrikeZoneOps.beginCampaignZone(l,n.id,n.pos.x,n.pos.z);
        boolean any=n.strike()?StrikeZoneOps.campaignZoneAlive(l,n.id):d.units.values().stream().anyMatch(u->u.node==n.id&&!u.kind.mobile()&&u.alive()&&!CampaignFront.sideVehicle(u)); // stronghold side vehicles kilometres away do not keep their host up
        // The radar is the node's eye: without it nothing here can fire (CampaignBases "雷达已毁"), so the node is out of action and
        // the rebuild clock starts (user 10-20) instead of a blind site standing forever.
        CampaignUnit eye=n.strike()?null:component(d,n,CampaignKind.RADAR);
        // PAC / coastal nodes (user 10-23): the node goes down - and a stronghold opens - only when its launchers AND its radar are gone.
        // A radar loss alone leaves it blind (CampaignBases holds fire) until the launchers are destroyed too or the radar is repaired.
        boolean weapons=(n.type.equals("PAC")||n.coastal())&&d.units.values().stream().anyMatch(u->u.node==n.id&&u.alive()&&(u.kind==CampaignKind.PAC2||u.kind==CampaignKind.PAC3||u.kind==CampaignKind.ASM));
        // Nuked (user 10-26): the node stays where it is while its light parts come back and its heavy launchers are locked - not written off.
        boolean nukeHold=CampaignNuke.holds(d,n);if(nukeHold){weapons=true;any=true;}
        if(!CampaignPacCycle.manages(n)&&any&&eye!=null&&!eye.alive()&&!weapons){scuttle(l,d,n);any=false;n.diagnostic="radar_lost";}
        if(!any&&!CampaignPacCycle.manages(n)){CampaignVehicles.abandon(l,d,n);n.disabled=true;n.recoverAt=d.clock+d.config.ticks("recovery");d.setDirty();CampaignFront.contest(l,d,n);return;}
        if((n.battleStart<0||CampaignPacCycle.manages(n))&&d.clock%20==0){repairComponents(l,d,n);if(!n.strike())ensureCiws(l,d,n);CampaignVehicles.ensure(l,d,n);} // includes optional mobile guards
        boolean supply=componentAlive(d,n,CampaignKind.SUPPLY);
        if(n.nextRestock<=0){n.nextRestock=d.clock+restockPeriod(l,d,n);d.setDirty();}
        if(supply&&n.battleStart<0&&d.clock>=n.nextRestock){d.setDirty();n.nextRestock=d.clock+restockPeriod(l,d,n);n.reserve=Math.min((int)d.config.get("reserve"),n.reserve+1);for(CampaignKind k:CampaignPacCycle.manages(n)?new CampaignKind[0]:new CampaignKind[]{CampaignKind.PAC2,CampaignKind.PAC3}){CampaignUnit launcher=component(d,n,k);if(launcher!=null&&launcher.alive())launcher.ammo=Math.min(k==CampaignKind.PAC3?12:4,launcher.ammo+(k==CampaignKind.PAC3?4:2));} // each resupply: PAC-3 +4, PAC-2 +2
            for(CampaignUnit launcher:d.units.values())if(launcher.node==n.id&&launcher.kind==CampaignKind.ASM&&launcher.alive())launcher.ammo=Math.min(CampaignUnit.ASM_ROUNDS,launcher.ammo+1);}
        // In battle the supply truck still reloads slowly (user 10-19): PAC-3 +1 every battle_reload seconds, PAC-2 +1 every other time.
        long reload=20*Math.max(1,Math.round(d.config.get("battle_reload")));
        // Coastal launchers also reload during a long battle: +1 per launcher every 2× battle_reload (they ran dry and stayed dry for the whole battle).
        if(supply&&n.coastal()&&n.battleStart>=0&&d.clock>n.battleStart&&d.clock%(reload*2)==0)for(CampaignUnit launcher:d.units.values())if(launcher.node==n.id&&launcher.kind==CampaignKind.ASM&&launcher.alive()&&launcher.ammo<CampaignUnit.ASM_ROUNDS){launcher.ammo++;d.setDirty();}
        if(!CampaignPacCycle.manages(n)&&supply&&n.battleStart>=0&&d.clock>n.battleStart&&d.clock%reload==0){boolean both=(d.clock/reload)%2==0;for(CampaignKind k:new CampaignKind[]{CampaignKind.PAC2,CampaignKind.PAC3}){if(k==CampaignKind.PAC2&&!both)continue;CampaignUnit launcher=component(d,n,k);if(launcher!=null&&launcher.alive()&&launcher.ammo<(k==CampaignKind.PAC3?12:4)){launcher.ammo++;d.setDirty();}}}
        if(CampaignPacTest.active(d))return; // single-node fixture: no patrols, reinforcements or ambient raids
        // Ambient patrol spawning removed: encounters will be explicit, bounded objectives.
        if(n.battleStart>=0&&d.clock-n.lastCombat>d.config.ticks("lost_contact")){
            if(n.inTransit!=null){CampaignUnit u=d.units.get(n.inTransit);if(u!=null)u.task="RETURN";CampaignReinforcements.arrived(n,d.clock,d.config);}CampaignReinforcements.end(n,d.clock,d.config);
        }
        if(n.inTransit!=null){CampaignUnit u=d.units.get(n.inTransit);if(u==null||!u.alive()||!u.task.equals("REINFORCE"))CampaignReinforcements.arrived(n,d.clock,d.config);}
        // 打击节点没有指挥所，低空增援从最近的同阵营补给节点出发。
        if(!CampaignReinforcements.ready(n,d.clock,d.config)||!(n.strike()||componentAlive(d,n,CampaignKind.COMMAND)))return;
        UUID hostile;Vec3 lastKnown;long lastSeen;
        if(n.strike()){if(n.strikeHostile==null||n.strikeSeen<0)return;hostile=n.strikeHostile;lastKnown=n.strikePos;lastSeen=n.strikeSeen;}
        // The freshest real sighting by this node's units (findFirst used to pick a stale track, even one chasing another player far away).
        else{long fresh=d.config.ticks("lost_contact");CampaignUnit focus=d.units.values().stream().filter(u->u.node==n.id&&u.alive()&&u.hostile!=null&&d.clock-u.trackSeen<=fresh).max(Comparator.comparingLong(u->u.trackSeen)).orElse(null);if(focus==null)return;hostile=focus.hostile;lastKnown=focus.lastKnown;lastSeen=focus.lastSeen;}
        ServerPlayer enemy=l.getServer().getPlayerList().getPlayer(hostile);
        // Only ground helicopter support remains on the node budget. Airport orders own fixed-wing slots.
        if(enemy==null||enemy.serverLevel()!=l||!FrontHelicopters.canEngage(l,d,enemy)||room(d,CampaignKind.HELI)<=0)return;
        CampaignNode source=d.nodes.values().stream().filter(s->s.faction==n.faction&&CampaignIff.armed(s)&&s.reserve>0&&componentAlive(d,s,CampaignKind.SUPPLY)&&componentAlive(d,s,CampaignKind.COMMAND)
                    &&CampaignIff.hostile(l,d,s,com.yourname.radaraddon.combat.TargetIff.at(l,s.pos),enemy))
            .min(Comparator.comparingDouble(s->s.pos.distanceToSqr(n.pos))).orElse(null);
        if(source==null)return;
        CampaignUnit u=newUnit(d,source,CampaignKind.HELI,source.pos.add(0,HELI_ALT,0));
        reinforce(u,n,hostile,lastKnown,lastSeen);source.reserve--;
        n.inTransit=u.id;n.dispatched++;d.setDirty();
    }
    /** 虚拟飞机等实体化时盘旋的半径：materialize 的 0.7（默认 1260 格），在刷出圈内、离玩家够远。 */
    static double standoff(CampaignSavedData d){return d.config.get("materialize")*.7;}
    /** 等名额时同一方向上几架飞机横向错开的间距（格）。 */
    static final double HOLD_SPREAD=150;
    /** 飞机不在离玩家这么近的地方实体化（贴脸刷）。 */
    static final double SPAWN_MIN_AIR=500;
    /** 已投入战斗的战斗机：交战、调查、增援途中、空袭护航（巡逻与返航的不算）。 */
    static boolean committed(CampaignUnit u){return u.task.equals("ENGAGE")||u.task.equals("INVESTIGATE")||u.task.equals("REINFORCE")||u.task.equals("RAID");}
    /**
     * 满额时由更合适的单位顶替（用户 10-19：已刷在玩家身边的两架因名额被远处虚拟机占着，回不到交战）：实体单位顶掉任一虚拟已投入单位，
     * 虚拟单位只顶掉离这名玩家再远 200 格以上的虚拟单位；被顶的回去巡逻/返航。空袭编队不顶。
     */
    static boolean takeSlot(CampaignSavedData d,CampaignUnit u,ServerPlayer p){
        Vec3 pp=CampaignIntel.playerPos(p);double mine=u.pos.distanceTo(pp),worst=-1;CampaignUnit far=null;
        for(CampaignUnit o:d.units.values()){
            if(o==u||o.air!=null||o.supportTown>=0||!o.alive()||o.kind!=u.kind||!committed(o)||o.live()||o.task.equals("RAID"))continue;
            double dist=o.pos.distanceTo(pp);if((u.live()||dist>mine+200)&&dist>worst){worst=dist;far=o;}
        }
        if(far==null)return false;
        lostContact(far);d.setDirty();return true;
    }
    static int cap(CampaignSavedData d,CampaignKind k){
        return switch(k){
            case FIGHTER -> Math.min(AirRules.MAX_FIGHTERS,(int)d.config.get("fighter_cap"));
            case HELI -> (int)d.config.get("heli_cap");
            case BOMBER -> (int)d.config.get("bomber_cap");
            default -> Integer.MAX_VALUE;
        };
    }
    static boolean capped(CampaignKind k){return k==CampaignKind.FIGHTER||k==CampaignKind.HELI||k==CampaignKind.BOMBER;}
    /** 直升机巡航/出发高度（离节点）。 */
    static final double HELI_ALT=90;
    static int aliveFighters(CampaignSavedData d){
        int count=0;
        for(var u:d.units.values())if(u.kind==CampaignKind.FIGHTER&&u.alive())count++;
        return count;
    }
    /** 战斗机从排队到退场始终占位，其他机种沿用任务名额。 */
    static int room(CampaignSavedData d,CampaignKind k){
        if(k==CampaignKind.FIGHTER)return Math.max(0,cap(d,k)-aliveFighters(d));
        if(!capped(k))return Integer.MAX_VALUE;int busy=0;
        for(CampaignUnit u:d.units.values())if(u.alive()&&u.kind==k&&(committed(u)||u.air!=null&&!u.task.equals("RETURN")&&!u.task.equals("EGRESS")))busy++;
        return Math.max(0,cap(d,k)-busy);
    }
    // Keep extended node identifiers out of the reserved front and stronghold group ranges.
    static int reinforcementGroup(int node){return node<-FrontHelicopters.GROUP-1?-(node+1):0;}
    private static void reinforce(CampaignUnit u,CampaignNode n,UUID hostile,Vec3 lastKnown,long lastSeen){
        u.group=reinforcementGroup(n.id);u.battleNode=n.id;u.reinforcement=true;u.task="REINFORCE";u.hostile=hostile;u.lastKnown=lastKnown;u.lastSeen=lastSeen;
        if(u.vel.lengthSqr()<1e-6){Vec3 dir=lastKnown.subtract(u.pos);u.vel=new Vec3(dir.x,0,dir.z).normalize().scale(u.kind.speed);}
    }
    /** 补建要求玩家都在这个水平距离外（比布置距离远一点）：新部件不会在玩家眼前凭空出现，方块等玩家下次靠近时再放。 */
    static final double REPAIR_CLEAR=CampaignBases.PLACE_DISTANCE+200;
    /**
     * 单个部件被毁后补一个新的（用户 10-20）：被毁满 component_recovery、节点没开战、玩家都在 REPAIR_CLEAR 外、残骸方块已清。
     * 旧单位退役（照常清理），新单位在原位置，方块由 CampaignBases.tick 在玩家靠近时只为它补放。雷达不在此列：雷达毁了节点整体失效。
     */
    static void repairComponents(ServerLevel l,CampaignSavedData d,CampaignNode n){
        boolean pac=CampaignPacCycle.manages(n);
        if(!pac&&CampaignBases.nearFlat(l,n.pos)<=REPAIR_CLEAR)return;
        // An old challenge may have pruned its dead launchers before this version was installed.
        // Recreate only missing heavy records once repair is due, never all node components.
        if(pac&&n.pacRepairAt>=0&&d.clock>=n.pacRepairAt&&!CampaignNuke.holds(d,n)&&!CampaignNuke.ruined(d,n.pos.x,n.pos.z)){
            for(CampaignKind k:new CampaignKind[]{CampaignKind.PAC2,CampaignKind.PAC3,CampaignKind.RADAR})if(component(d,n,k)==null){
                Vec3 p=n.pos.add(batteryOffset(l,n,k,0));
                CampaignUnit fresh=newUnit(d,n,k,new Vec3(p.x,surfaceY(l,p.x,p.z),p.z));rememberBattery(l,n,fresh);d.setDirty();
            }
        }
        long componentWait=d.config.ticks("component_recovery"),vehicleWait=d.config.ticks("vehicle_recovery");
        for(CampaignUnit u:new ArrayList<>(d.units.values())){
            if(u.node!=n.id||u.kind.mobile()||u.retired||u.alive()||CampaignSiegeTanks.siege(u)||CampaignFront.sideVehicle(u))continue; // stronghold side-mission vehicles are never rebuilt
            if(CampaignVehicles.nodeTank(u) && !CampaignGroundTanks.enabled(d))continue;
            if(u.kind==CampaignKind.RADAR&&!(n.type.equals("PAC")||n.coastal())&&!CampaignNuke.holds(d,n))continue; // a blind PAC/coastal node (launchers up) gets its radar back; so does a nuked node
            long wait=CampaignVehicles.vehicle(u.kind)?vehicleWait:componentWait;
            boolean nuclear=CampaignNuke.heavy(u.kind)&&(CampaignNuke.holds(d,n)||CampaignNuke.ruined(d,u.pos.x,u.pos.z));
            if(pac){
                if(!CampaignPacCycle.repairReady(n,u,d.clock,wait,d.config.ticks("recovery"),CampaignBases.nearFlat(l,n.pos)<=REPAIR_CLEAR,n.blocks.containsValue(u.id),nuclear))continue;
            }else if(nuclear||d.clock-u.lastHit<wait||n.blocks.containsValue(u.id))continue;
            u.retired=true;u.pending=new net.minecraft.nbt.CompoundTag();
            CampaignUnit fresh=newUnit(d,n,u.kind,u.pos);fresh.skill=u.skill;inheritBatteryHeading(l,u,fresh);CampaignScars.healAround(l,d,n,fresh); // fill its craters before the new pad is laid
            RadarAddonMod.LOGGER.info("Campaign node {} replaced destroyed {} ({} -> {})",n.id,u.kind,u.contact,fresh.contact);
            d.setDirty();
        }
    }
    /** 雷达被毁：其余部件原地自毁（不给奖励），方块照常由 CampaignBases.destroy 清掉，节点随后走重建计时。 */
    static void scuttle(ServerLevel l,CampaignSavedData d,CampaignNode n){
        for(CampaignUnit u:new ArrayList<>(d.units.values())){
            if(u.node!=n.id||u.kind.mobile()||!u.alive()||CampaignSiegeTanks.siege(u))continue; // PL-016 S5 (11-12 audit): a town defender only anchors on the node; its radar going down blew up every one
            u.hp=0;u.pending=new net.minecraft.nbt.CompoundTag();
            net.minecraft.core.BlockPos at=net.minecraft.core.BlockPos.containing(u.pos);
            if(CampaignChunks.loaded(l,at)){
                l.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION,u.pos.x+.5,u.pos.y+1,u.pos.z+.5,3,1.5,1,1.5,0);
                l.playSound(null,at,net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,net.minecraft.sounds.SoundSource.BLOCKS,2f,.9f);
            }
            CampaignBases.destroy(l,d,u);
        }
        n.lockShip=0;n.lockSince=-1;d.setDirty();
    }
    /** 被毁节点重建：换位置、可换控制区、随机类型（用户 10-19）；选不到址则一分钟后再试。 */
    private static void rebuild(ServerLevel l,CampaignSavedData d,CampaignNode n){
        Random r=new Random(mix(l.getSeed()^d.clock^((long)n.id<<40)));
        int f=pickZone(d,r,n.id);String need=f<0?null:d.layout==CampaignSingleZone.LAYOUT_SINGLE?singleNeeded(d,n.id):needed(d,f,n.id),type=need!=null?need:d.layout==CampaignSingleZone.LAYOUT_SINGLE?n.type:d.config.nodeType(r); // ZONE-1: a rebuilt node takes the slot it left (fixed mix), never a random type
        Vec3 site=f<0?null:pickSite(l,d,f,r,n.id,type);
        if(site==null&&f>=0&&type.equals("COASTAL")&&!hasCoast(l,d,f)){if(d.layout!=CampaignSingleZone.LAYOUT_SINGLE)type="PAC";site=pickSite(l,d,f,r,n.id,type.equals("PAC")?"PAC":"INLAND");}
        if(site==null){if(f>=0)SITE_MISSES[f]++;n.recoverAt=d.clock+1200;n.diagnostic="rebuild_no_site";d.setDirty();return;}if(f>=0)SITE_MISSES[f]=0;
        reset(l,d,n,f,site,type);
    }
    /** 节点在给定区/址/类型上重新起来（重建、工兵夺回据点、工兵补给点）：旧部件退役，新部件满血满弹，方块等玩家靠近再放。 */
    static void reset(ServerLevel l,CampaignSavedData d,CampaignNode n,int zone,Vec3 site,String type){
        CampaignScars.retire(l,n.id); // the old site's craters, pads and wrecks go back to the terrain it had (user 10-22)
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&!CampaignSiegeTanks.siege(u)){u.retired=true;u.pending=new net.minecraft.nbt.CompoundTag();} // PL-016 S5 (11-12 audit): a town defender only anchors on the node; retiring it here left its hull in the street
        StrikeZoneOps.endCampaignZone(l,n.id);
        n.targets=null;n.legacyRepair=false;n.radarOffline=false;n.lossSent=false;n.radarKiller=null;
        n.zone=zone;n.pos=site;n.type=type;n.pacEmptyAt=-1;n.pacRepairAt=-1;n.nuked=false;n.strikeHostile=null;n.strikeSeen=-1;n.diagnostic="";n.lockShip=0;n.lockSince=-1;n.seatFails=0;n.seatRetryAt=0;
        n.disabled=false;d.setDirty();n.reserve=(int)d.config.get("reserve");n.placed=false;n.placing=false;n.nextRestock=0;createComponents(l,d,n);n.nextPatrol=d.clock+d.config.ticks("patrol_min");
    }
    /** 补员周期：12000 tick，同控制区每个存活打击节点按 strike_restock 加速，下限 3000。 */
    static long restockPeriod(ServerLevel l,CampaignSavedData d,CampaignNode n){
        long strikes=d.nodes.values().stream().filter(s->s.strike()&&!s.disabled&&s.zone==n.zone&&StrikeZoneOps.campaignZoneAlive(l,s.id)).count();
        return restockPeriod(strikes,d.config.get("strike_restock"));
    }
    public static long restockPeriod(long strikes,double bonus){return Math.max(3000,Math.round(12000/(1+bonus*strikes)));}
    public static void engage(ServerLevel l,CampaignSavedData d,CampaignUnit u,ServerPlayer p,boolean observed){
        if(u.air!=null||u.supportTown>=0||FrontHelicopters.managed(u))return;
        if(u.kind==CampaignKind.FIGHTER&&!d.air.fighterPermitted(l,d,u,p))return;
        if(CampaignIntel.exempt(d,p))return;
        // PL-016 S5 (11-12 audit): a town defender picks its own targets (ground AI); engaging it opened a battle at the node it only
        // anchors on (kilometres away) and made that node's air defence treat the player as hostile outside its zone
        if(CampaignSiegeTanks.siege(u))return;
        boolean person=personTarget(l,d,u,p);
        if(!person&&targetShip(l,u,p)==0)return;
        if(u.kind==CampaignKind.BOMBER&&u.task.equals("RAID"))return; // 空袭轰炸机不改航向，护航战斗机照常迎战
        if(u.task.equals("RETAKE")||u.task.equals("SUPPLY")||u.task.equals("EGRESS"))return; // 运输直升机只管去据点；投完弹的编队轰炸机直飞离开
        if(u.kind==CampaignKind.HELI&&!FrontHelicopters.canEngage(l,d,p))return;
        // 同场上限（用户 10-19）：这一类已满额投入战斗时，其余的（巡逻中、被雷达站连带唤起的）不再投入。
        if(u.kind!=CampaignKind.FIGHTER&&capped(u.kind)&&!committed(u)&&room(d,u.kind)<=0&&!takeSlot(d,u,p))return;
        // Keep the current focus while its track is fresh: another player only takes over a stale one (no per-sighting flip-flop between players).
        if(u.hostile!=null&&!u.hostile.equals(p.getUUID())&&d.clock-u.trackSeen<=CampaignIntel.TRACK_HOLD)return;
        boolean newlyHostile=!p.getUUID().equals(u.hostile);u.hostile=p.getUUID();
        if(!observed&&newlyHostile){u.lastKnown=u.pos;u.lastSeen=d.clock;u.task="INVESTIGATE";}
        if(observed){u.lastKnown=CampaignIntel.playerPos(p);u.lastSeen=d.clock;u.trackSeen=d.clock;}
        // 轰炸机（用户 10-19）：发现玩家的船优先攻击；发现飞机就返航，交给战斗机（下面照常开战触发增援）。
        if(observed&&u.kind==CampaignKind.BOMBER&&CampaignIntel.airborne(l,p))u.task="RETURN";
        // A unit that sees the player engages unless it is out of fuel/ammo (a RETURN on lost contact no longer blocks it for good).
        else if(observed&&!(u.kind.mobile()&&(u.fuel<=60||!u.armed())))u.task="ENGAGE";
        // A person hunt opens no node battle.
        CampaignNode n=d.nodes.get(u.battleNode);if(n!=null&&!person)CampaignReinforcements.engage(n,d.clock,l.getSeed(),d.config);
    }
    /** Virtual mover; also flies live shells (CampaignShell.tick). */
    static void move(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(u.supportTown>=0){PatrolAir.move(l,u,d.clock);return;}
        if(u.kind==CampaignKind.SHIP&&(CampaignFarShells.flags(l,u)&2)!=0){u.vel=Vec3.ZERO;return;}
        if(AirRoute.landing(u)){AirRoute.land(l,d,u);return;}
        if(AirRoute.departure(l,d,u))return;
        CampaignNode n=d.nodes.get(u.node);if(n==null)return;
        if(u.air==null&&u.hostile!=null&&!u.task.equals("RAID")&&d.clock-u.lastSeen>d.config.ticks("lost_contact"))lostContact(u);
        if(u.fuel<=60)u.task="RETURN";
        if(!CampaignCitySiege.directedFlight(u) && d.clock%20==Math.floorMod(u.contact,20))acquire(l,d,u);
        if(d.clock<u.spawnHoldUntil)return; // waiting in place for its spawn chunk to load (CampaignBodies.schedule)
        Vec3 target;
        Vec3 waypoint=null;
        if(u.air!=null)target=AirRoute.goal(u);
        else if(u.task.equals("RETURN"))target=u.home;
        else if(FrontHelicopters.managed(u))target=u.lastKnown;
        else if(u.task.equals("RAID"))target=u.lastKnown.add(0,u.kind==CampaignKind.BOMBER?160:220,0);
        else if(u.task.equals("RETAKE"))target=u.lastKnown.add(0,40,0);
        else if(u.task.equals("SUPPLY")){if(CampaignFront.flat(u.pos,u.lastKnown)<40&&near(l,u.pos)>d.config.get("materialize")){u.vel=u.vel.scale(.85);return;}target=u.lastKnown.add(0,40,0);} // hover over the stronghold (nobody near: stays virtual)
        else if(u.task.equals("EGRESS"))target=new Vec3(u.lastKnown.x,u.pos.y,u.lastKnown.z);
        else if(u.hostile!=null || CampaignCitySiege.directedFlight(u))target=u.lastKnown.add(0,u.kind==CampaignKind.SHIP?0:u.kind==CampaignKind.HELI?30:45,0);
        else if(u.regionGoal!=null && RegionAir.available(u))target=u.regionGoal;
        else if((waypoint=CampaignPatrol.point(d,u))!=null)target=waypoint;
        else{double phase=d.clock/2400d+u.group*.9;target=u.home.add(Math.cos(phase)*(u.kind==CampaignKind.SHIP?200:1400),0,Math.sin(phase)*(u.kind==CampaignKind.SHIP?200:1400));}
        if(u.kind==CampaignKind.SHIP)target=new Vec3(target.x,u.pos.y,target.z);
        // 虚拟飞机不飞到玩家脸上（用户 10-19：刷在脸上而不是远处）：有目标的虚拟飞机在 standoff 圈上盘旋，等实体名额在远处刷出；
        // 原来一路飞到玩家头顶，名额一空就按"离玩家最近"把贴脸的那架刷出来。空袭直奔基地、返航不受影响。
        // (a live shell already holds its slot: it flies straight in, CampaignShell keeps it outside shell_near when physics is full)
        if(u.kind!=CampaignKind.SHIP&&!u.live()&&u.hostile!=null&&!u.task.equals("RAID")&&!u.task.equals("RETURN")){
            ServerPlayer foe=l.getServer().getPlayerList().getPlayer(u.hostile);
            if(foe!=null&&foe.serverLevel()==l){Vec3 pp=CampaignIntel.playerPos(foe);double hx=u.pos.x-pp.x,hz=u.pos.z-pp.z,hd=Math.hypot(hx,hz),standoff=standoff(d);
                // Hold on the inbound axis, toward the unit's own base, not orbiting the player (user 10-22: "更像是刷出来的，不像是长途奔袭来的":
                // after a few laps the hold ring had units popping in from any bearing, behind the player too). Wingmen spread abreast.
                // A player sitting on top of the base: no axis, keep the unit's own bearing.
                if(hd<standoff+300){double bx=u.home.x-pp.x,bz=u.home.z-pp.z,bd=Math.hypot(bx,bz),ox,oz;
                    if(bd>standoff){ox=bx/bd;oz=bz/bd;}else{ox=hd<1?1:hx/hd;oz=hd<1?0:hz/hd;}
                    double abreast=(Math.floorMod(u.contact,5)-2)*HOLD_SPREAD;
                    target=new Vec3(pp.x+ox*standoff-oz*abreast,target.y,pp.z+oz*standoff+ox*abreast);}}
        }
        // A virtual stronghold transport / formation bomber must become a real hull to be shot down, and nothing materializes within SPAWN_MIN_AIR
        // of a player: it holds outside that ring until it spawns (10-23: the ch53 flew virtually onto the player at the site and never became real).
        // The transport holds there however often its spawn failed: after 3 failures it used to fly on virtually over the players, where it can
        // never spawn and so never hover, and the wave stalled until its fuel ran out (then counted as held).
        // Same for the formation (10-24: shown 0.2 km out after its spawns failed, flying on virtually where it can never become real).
        boolean holding=false;
        if(!u.live()&&(FrontHelicopters.managed(u)&&!u.task.equals("RETURN")||u.air!=null&&!u.task.equals("RETURN")&&!u.task.equals("EGRESS")||u.task.equals("SUPPLY")||u.task.equals("RAID")&&CampaignFront.formationSite(d,u)!=null)){
            ServerPlayer close=null;double best=Double.MAX_VALUE;for(ServerPlayer p:l.players()){if(!observer(l,p))continue;double hd=CampaignFront.flat(u.pos,CampaignIntel.playerPos(p));if(hd<best){best=hd;close=p;}}
            double ring=SPAWN_MIN_AIR+300;
            if(close!=null&&best<ring+100){Vec3 pp=CampaignIntel.playerPos(close);Vec3 out=best<1?new Vec3(1,0,0):new Vec3(u.pos.x-pp.x,0,u.pos.z-pp.z).normalize();target=new Vec3(pp.x+out.x*(ring+150),target.y,pp.z+out.z*(ring+150));holding=true;}
        }
        if(u.lastThreat+80>d.clock){double a=(u.id.getLeastSignificantBits()&1)==0?1:-1;Vec3 lateral=new Vec3(-u.vel.z,0,u.vel.x).normalize().scale(a*600);target=u.pos.add(lateral).add(0,u.kind==CampaignKind.SHIP?0:100*u.skill,0);}
        // A town's siege jet/bomber keeps its cruise height while virtual (user 11-06: one aimed 45 over its player sank to the roofs and was made there).
        {double floor=CampaignCitySiege.cruiseFloor(l,u);if(!Double.isNaN(floor)&&target.y<floor)target=new Vec3(target.x,floor,target.z);}
        double pace=1;
        // A formation wingman flies its slot on the lead here too (CampaignSteer.slot), speeding up or easing off to hold it.
        // Not while holding on the ring: a virtual wingman on its real lead's slot followed it over the site, where it can never become real,
        // and bombed unseen (10-24: "one plane in the sky, three bomb trails").
        Vec3[] fs=holding?null:CampaignSteer.slot(d,u);
        if(fs!=null){Vec3 to=fs[0].subtract(u.pos);double ahead=to.x*fs[1].x+to.z*fs[1].z;target=fs[0].add(fs[1].scale(250));pace=1+Math.max(-.35,Math.min(.35,ahead/250));}
        target=CampaignFlightClearance.route(l,d,u,target);
        Vec3 desired=target.subtract(u.pos).normalize().scale(AirRoute.speed(u,pace)),change=desired.subtract(u.vel);double limit=(u.kind==CampaignKind.SHIP?2:8+u.skill*10)/20;
        if(u.lastThreat+80>d.clock&&PlayerAirFeel.aircraft(u.kind))limit*=d.config.playerAirFeel().evadeScale(); // BAL1: lastThreat is only set by player rounds (CampaignCombat)
        if(change.length()>limit)change=change.normalize().scale(limit);Vec3 velocity=u.vel.add(change),next=u.pos.add(velocity.scale(.05));
        if(CampaignTerrain.clearStep(l,u,next)){u.pos=next;u.vel=velocity;if(velocity.lengthSqr()>.01)u.rotation.slerp(new org.joml.Quaterniond().rotationYXZ(Math.atan2(-velocity.x,velocity.z),Math.atan2(velocity.y,Math.hypot(velocity.x,velocity.z)),0),.05);u.fuel=Math.max(0,u.fuel-.05);}else{u.diagnostic="terrain_wait";u.vel=u.vel.scale(.98);}
        if(u.task.equals("REINFORCE")&&u.pos.distanceTo(target)<250){u.task="ENGAGE";}
        if(waypoint!=null&&CampaignPatrol.arrived(u.pos,waypoint)){u.leg++;d.setDirty();}
        CampaignRaids.overTarget(l,d,u);
        CampaignFront.egressArrived(l,d,u);if(!u.alive())return;
        if(u.air==null&&u.task.equals("RETURN")&&u.pos.distanceTo(target)<180){u.retired=true;if(!n.disabled&&componentAlive(d,n,CampaignKind.SUPPLY))n.reserve=Math.min((int)d.config.get("reserve"),n.reserve+1);}
    }
    /** Ordinary pedestrians stay helicopter-only. Bombers may retain a contact standing on a platform. */
    static boolean personTarget(ServerLevel l,CampaignSavedData d,CampaignUnit u,ServerPlayer player){
        return (u.kind==CampaignKind.HELI||u.kind==CampaignKind.BOMBER&&CampaignIntel.playerShip(player)>0)
                &&CampaignIntel.person(l,d,player);
    }
    static long targetShip(ServerLevel l,CampaignUnit u,ServerPlayer p){
        return CampaignBodies.attacker(u.kind)?CampaignIntel.airTargetShip(l,p):CampaignIntel.playerShip(p);
    }
    /**
     * 机动单位找目标（虚拟与实体同一规则，每秒一次）：先刷新当前目标的航迹；当前目标航迹过期才换人。
     * 只找在 VS 载具里的玩家：在本区内，或在 materialize（1800）内 —— 原来区外只认 64 格内且"带武器"的，区与区之间的海面没人打（10-19）。
     */
    static void acquire(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(u.supportTown>=0||FrontHelicopters.managed(u)||CampaignFront.nukeBomber(d,u))return;
        if(u.air!=null){AirRoute.scan(l,d,u);return;}
        if(u.task.equals("RETURN")||u.task.equals("RETAKE")||u.task.equals("SUPPLY")||u.task.equals("EGRESS")||u.kind==CampaignKind.BOMBER&&u.task.equals("RAID"))return;
        if(u.hostile!=null){ServerPlayer current=l.getServer().getPlayerList().getPlayer(u.hostile);
            boolean target=current!=null&&current.serverLevel()==l&&!CampaignIntel.exempt(d,current)
                    &&(targetShip(l,u,current)!=0||personTarget(l,d,u,current));
            if(target&&(u.kind==CampaignKind.HELI&&!FrontHelicopters.canEngage(l,d,current)
                    ||u.kind==CampaignKind.FIGHTER&&!d.air.fighterPermitted(l,d,u,current))){lostContact(u);return;}
            if(target&&CampaignIntel.enemySees(l,u,current,5000)){engage(l,d,u,current,true);return;}
            if(d.clock-u.trackSeen<=CampaignIntel.TRACK_HOLD)return;
            // left the vehicle / went creative: stop circling over them. A stronghold aircraft stays on station: CampaignFront sends it home after 3 minutes without a target.
            if(!target&&!u.task.equals("RAID")&&!CampaignFront.siegeUnit(u))lostContact(u);
        }
        double near=d.config.get("materialize");int zone=zoneOf(d,u.node);
        for(ServerPlayer player:l.players()){
            if(player.getUUID().equals(u.hostile)||CampaignIntel.exempt(d,player)
                    ||targetShip(l,u,player)==0&&!personTarget(l,d,u,player))continue;
            Vec3 pp=CampaignIntel.playerPos(player);boolean inZone=zone>=0&&zone<d.regions.size()&&d.regions.get(zone).contains(pp.x,pp.z);
            if((inZone||u.pos.distanceToSqr(pp)<near*near)&&CampaignIntel.enemySees(l,u,player,5000)){engage(l,d,u,player,true);return;}
        }
    }
    /** 丢失目标：巡逻单位回到巡逻（还有油弹时），增援/没油没弹的返航。原来一律返航，一次接触就打光整个巡逻组。 */
    static void lostContact(CampaignUnit u){u.hostile=null;u.task=!u.reinforcement&&u.fuel>900&&u.armed()?"PATROL":"RETURN";}
    // Modded pilots can appear in Level.players() alongside the first materialized hull.
    // Keep the same-world check and the standoff ring for every connected human.
    static boolean observer(ServerLevel level, ServerPlayer player) {
        return !player.isSpectator() && !(player instanceof net.minecraftforge.common.util.FakePlayer)
                && level.getServer().getPlayerList().getPlayer(player.getUUID()) == player;
    }

    public static double near(ServerLevel l, Vec3 p) {
        double best = Double.POSITIVE_INFINITY;
        for (ServerPlayer player : l.players()) if (observer(l, player))
            best = Math.min(best, CampaignIntel.playerPos(player).distanceToSqr(p));
        return Math.sqrt(best);
    }
}
