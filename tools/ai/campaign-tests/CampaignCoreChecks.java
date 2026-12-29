import com.yourname.radaraddon.campaign.*;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Exercises actual production NBT and policy classes, not a second implementation. */
public final class CampaignCoreChecks {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] ignored){
        CampaignConfig c=new CampaignConfig();
        check(!c.set("materialize",3600),"entry must precede exit");
        check(!c.set("live_limit",6.5),"fractional ship quota rejected");
        check(!c.set("live_limit",1000),"unbounded ship quota rejected");
        check(!c.set("patrol_min",1000),"patrol interval ordered");
        check(!c.set("reserve",Double.NaN),"nonfinite reserve rejected");
        check(c.set("fighter_rp",0),"zero reward configurable");
        CompoundTag bad=c.save();bad.putDouble("live_limit",1000);bad.putDouble("reserve",Double.NaN);bad.putDouble("patrol_min",9000);
        CampaignConfig loadedConfig=new CampaignConfig();loadedConfig.load(bad);
        check(loadedConfig.get("live_limit")==8,"invalid saved cap reset");
        check(loadedConfig.get("reserve")==4,"invalid saved reserve reset");
        check(loadedConfig.get("patrol_min")<=loadedConfig.get("patrol_max"),"saved interval repaired");

        CampaignNode node=new CampaignNode();node.id=7;
        CampaignReinforcements.engage(node,100,55,c);int rolled=node.reinforcementBudget;
        for(int i=0;i<100;i++)CampaignReinforcements.engage(node,100+i,99,c);
        check(node.reinforcementBudget==rolled&&node.battleStart==100,"multi-player combat cannot reroll");
        node.reinforcementBudget=2;
        check(!CampaignReinforcements.ready(node,699,c),"30 second delay inclusive boundary");
        check(CampaignReinforcements.ready(node,700,c),"ready at 30 seconds");
        node.inTransit=UUID.randomUUID();node.dispatched=1;
        check(!CampaignReinforcements.ready(node,90000,c),"one in transit even after long wait");
        CampaignNode saved=CampaignNode.load(node.save());
        check(saved.inTransit.equals(node.inTransit)&&saved.dispatched==1&&saved.reinforcementBudget==2,"reload preserves transit and allowance");
        CampaignReinforcements.arrived(saved,1000,c);
        check(!CampaignReinforcements.ready(saved,3399,c),"arrival enforces 120 second gap");
        check(CampaignReinforcements.ready(saved,3400,c),"second may depart after gap");
        saved.dispatched=2;
        check(!CampaignReinforcements.ready(saved,99999,c),"destroyed en-route counts against cap");
        CampaignReinforcements.end(saved,4000,c);CampaignReinforcements.engage(saved,4100,12,c);
        check(saved.reinforcementBudget==0,"brief re-engagement cannot reset cooldown");
        saved.reinforcementBudget=0;CampaignReinforcements.engage(saved,saved.cooldownUntil,12,c);check(saved.cooldownUntil==saved.battleStart,"battle opened in cooldown draws once after expiry");int drawn=saved.reinforcementBudget;CampaignReinforcements.engage(saved,saved.battleStart+90000,77,c);check(saved.reinforcementBudget==drawn,"post-cooldown draw happens once");
        int[] distribution=new int[3];Random random=new Random(23);for(int i=0;i<100000;i++)distribution[c.reinforcementBudget(random)]++;
        check(Math.abs(distribution[0]-25000)<1000&&Math.abs(distribution[1]-45000)<1000&&Math.abs(distribution[2]-30000)<1000,"25/45/30 distribution");

        check(!new CampaignSavedData().enabled,"new worlds start disabled");
        CampaignSavedData d=new CampaignSavedData();d.enabled=true;d.clock=881;d.nodes.put(7,node);
        CampaignUnit u=new CampaignUnit(UUID.randomUUID(),d.allocate(),7,1,CampaignKind.FIGHTER,new Vec3(5000,230,8000));
        u.rotation.rotationXYZ(.3,.4,.5);u.hp=37;u.ammo=1;u.fuel=117;u.decoys=2;u.task="REINFORCE";u.battleNode=2;u.representation="DEMATERIALIZING";u.shipId=112;
        u.pending.putUUID("UUID",UUID.randomUUID());u.vel=new Vec3(30,2,-40);d.add(u);
        UUID player=UUID.randomUUID();CompoundTag intel=new CompoundTag();intel.putLong("id",u.contact);intel.putLong("seen",701);d.intel.put(player,new LinkedHashMap<>(Map.of(u.contact,intel)));
        UUID shot=UUID.randomUUID();d.impacts.put(shot,880L);
        CampaignSavedData reload=CampaignSavedData.load(d.save(new CompoundTag()));CampaignUnit v=reload.units.get(u.id);
        check(v!=null&&v.contact==u.contact&&v.shipId==112,"permanent identity and transitional binding survive");
        check(v.rotation.equals(u.rotation,1e-10),"roll pitch yaw preserved across representation snapshot");
        check(v.hp==37&&v.ammo==1&&v.fuel==117&&v.decoys==2,"no fresh health ammo fuel decoys");
        check(v.pending.equals(u.pending)&&!u.save().contains("hull"),"pending shot preserved; no hull snapshot written");
        check(reload.enabled&&reload.byShip(112)==v&&reload.byShip(0)==null,"stored enabled flag kept; ship index exact");
        v.shipId=113;check(reload.byShip(112)==null&&reload.byShip(113)==v,"stale ship index entry never answers");reload.shipsChanged();v.shipId=112;reload.shipsChanged();
        CompoundTag legacy=u.save();legacy.put("hull",new CompoundTag());legacy.getCompound("hull").putString("sentinel","old");check(CampaignUnit.load(legacy).hp==37,"schema 1 hull key tolerated");
        check(v.task.equals("REINFORCE")&&v.battleNode==2,"reinforcement destination distinct from supply node");
        check(reload.clock==881&&reload.intel.get(player).get(u.contact).getLong("seen")==701,"intel age survives restart");
        check(reload.impacts.containsKey(shot),"hit receipt survives restart");
        check(reload.allocate()!=u.contact,"new unit never reuses identity");
        var snapshot=d.save(new CompoundTag());snapshot.putLong("nextId",1);var repaired=CampaignSavedData.load(snapshot);check(repaired.allocate()!=u.contact,"stale identity counter repaired");
        CompoundTag future=new CompoundTag();future.putInt("schema",99);CampaignSavedData unknown=CampaignSavedData.load(future);check(!unknown.enabled&&unknown.save(new CompoundTag()).equals(future),"unknown schema kept verbatim and disabled");
        CompoundTag invalid=u.save();invalid.putDouble("vx",Double.NaN);boolean rejected=false;try{CampaignUnit.load(invalid);}catch(IllegalArgumentException expected){rejected=true;}check(rejected,"corrupt velocity cannot poison simulation");

        CampaignUnit bomber=new CampaignUnit(UUID.randomUUID(),d.allocate(),7,1,CampaignKind.BOMBER,Vec3.ZERO);d.add(bomber);
        UUID one=UUID.randomUUID(),two=UUID.randomUUID();bomber.damage.put(one,30d);bomber.damage.put(two,70d);
        CampaignRewards.destroyed(null,d,bomber);int count=d.rewards.size();CampaignRewards.destroyed(null,d,bomber);
        check(d.rewards.size()==count&&count==2,"duplicate kill has one transaction per contributor");
        check(d.rewards.values().stream().mapToInt(t->t.getInt("money")).sum()==250,"contribution shares preserve 250 vouchers");
        check(d.rewards.values().stream().mapToInt(t->t.getInt("rp")).sum()==15,"contribution shares preserve 15 research");
        CampaignSavedData paid=CampaignSavedData.load(d.save(new CompoundTag()));CampaignRewards.destroyed(null,paid,paid.units.get(bomber.id));check(paid.rewards.size()==count,"restart cannot repay settled kill");
        check(paid.rewards.values().stream().allMatch(t->!t.getBoolean("paid")),"offline rewards remain pending");
        CampaignRegion region=new CampaignRegion();region.id=1;for(int i=0;i<12;i++){region.x[i]=Math.cos(i*Math.PI/6)*1000;region.z[i]=Math.sin(i*Math.PI/6)*1000;}
        region.exclusions.add(new Vec3(0,100,0));check(!region.contains(0,0)&&region.contains(500,0),"neutral pocket excluded from territory");
        CampaignRegion rr=CampaignRegion.load(region.save());check(!rr.contains(0,0)&&rr.contains(500,0),"neutral pocket persists");
        CampaignNode placing=new CampaignNode();placing.placing=true;check(CampaignNode.load(placing.save()).placing,"interrupted base placement is not a fresh spawn");
        CompoundTag legacyNode=node.save();legacyNode.remove("type");legacyNode.remove("zone");CampaignNode old=CampaignNode.load(legacyNode);check(old.type.equals("PAC")&&old.zone==2,"pre-type node loads as PAC in zone id/3");
        CampaignNode typed=new CampaignNode();typed.id=4;typed.type="STRIKE";typed.zone=0;typed.strikeHostile=UUID.randomUUID();typed.strikeSeen=9;CampaignNode typedBack=CampaignNode.load(typed.save());check(typedBack.strike()&&typedBack.zone==0&&typed.strikeHostile.equals(typedBack.strikeHostile)&&typedBack.strikeSeen==9,"node type, zone and strike focus persist");
        CompoundTag badType=typed.save();badType.putString("type","NUKE");boolean typeRejected=false;try{CampaignNode.load(badType);}catch(IllegalArgumentException expected){typeRejected=true;}check(typeRejected,"unknown node type rejected");
        check(CampaignRuntime.restockPeriod(0,.5)==12000&&CampaignRuntime.restockPeriod(2,.5)==6000&&CampaignRuntime.restockPeriod(9,.5)==3000,"strike nodes speed reserve restock, floor 3000 ticks");
        CampaignConfig onlyStrike=new CampaignConfig();check(onlyStrike.set("node_pac",0)&&onlyStrike.set("node_radar",0)&&onlyStrike.set("node_coastal",0)&&onlyStrike.nodeType(new java.util.Random(1)).equals("STRIKE"),"node type weights honoured");
        check(onlyStrike.set("node_strike",0)&&onlyStrike.nodeType(new java.util.Random(1)).equals("PAC"),"all-zero weights fall back to PAC");
        // ARM emission control (user 10-19): PAC-3 covers one at a time; learned slack starts at 2 and drops per ARM hit.
        check(!CampaignEmcon.shouldShut(3,1,CampaignEmcon.TOLERANCE_START,.8)&&CampaignEmcon.shouldShut(4,1,CampaignEmcon.TOLERANCE_START,.8),"untrained PAC node rides out 3 ARMs, shuts at 4");
        check(CampaignEmcon.shouldShut(2,1,0,.8)&&!CampaignEmcon.shouldShut(1,1,0,.8),"trained PAC node shuts at 2 ARMs, intercepts a single one");
        check(CampaignEmcon.shouldShut(1,0,0,.8)&&!CampaignEmcon.shouldShut(1,0,0,.35),"radar station without PAC-3 shuts on one; low skill reacts a missile later");
        check(CampaignEmcon.learn(CampaignEmcon.learn(CampaignEmcon.learn(CampaignEmcon.TOLERANCE_START)))==0,"learning floors at 0");
        check(CampaignEmcon.restartAt(1000,1010)==1000+CampaignEmcon.MIN_DARK&&CampaignEmcon.restartAt(1000,1500)==1500+CampaignEmcon.MARGIN&&CampaignEmcon.restartAt(1000,99999)==1000+CampaignEmcon.MAX_DARK,"dark at least past ARM memory, until last arrival, capped");
        check(CampaignEmcon.MIN_DARK>com.yourname.radaraddon.guidance.EmitterWatch.MEMORY_TICKS,"minimum dark time outlasts ARM memory so the seeker loses lock");
        CampaignSavedData learned=new CampaignSavedData();learned.armTolerance=0;check(CampaignSavedData.load(learned.save(new CompoundTag())).armTolerance==0&&new CampaignSavedData().armTolerance==CampaignEmcon.TOLERANCE_START,"learned ARM tolerance persists");
        check(CampaignCombat.proximityKillChance(0)==1&&CampaignCombat.proximityKillChance(6)==.5&&CampaignCombat.proximityKillChance(CampaignCombat.PROXIMITY_KILL)==0,"close pair can die to one interceptor, odds fall with spacing");
        // Patrol routes, player domain, base raids (user 10-19).
        Vec3 wp=CampaignPatrol.borderPoint(0,0,1000,0,250);check(wp.x==850&&wp.y==250&&CampaignPatrol.arrived(new Vec3(1200,0,0),wp)&&!CampaignPatrol.arrived(new Vec3(1300,0,0),wp),"border waypoint inset 15%, 400-block arrival");
        check(CampaignIntel.airborne(80,63)&&!CampaignIntel.airborne(64,63)&&!CampaignIntel.airborne(69,63),"hull more than 6 blocks clear of the surface counts as aircraft");
        long h=3600_000L;check(CampaignRaids.intervalOpen(1000,0)&&!CampaignRaids.intervalOpen(47*h,1)&&CampaignRaids.intervalOpen(48*h+1,1),"base raids at most once per 48 hours");
        CampaignRaidState rs=new CampaignRaidState();rs.enabled=true;rs.target=UUID.randomUUID();rs.targetName="p";rs.base=new Vec3(10,64,-20);rs.approved=true;rs.attackMs=123;rs.notified=1;rs.lastRaidMs=7;
        CampaignRaidState rb=CampaignRaidState.load(rs.save());check(rb.enabled&&rs.target.equals(rb.target)&&rb.base.equals(rs.base)&&rb.approved&&rb.attackMs==123&&rb.notified==1&&rb.lastRaidMs==7&&rb.launchedClock==-1,"raid plan persists");
        CampaignSavedData rd=new CampaignSavedData();rd.raid=rs;check(CampaignSavedData.load(rd.save(new CompoundTag())).raid.approved&&!new CampaignSavedData().raid.enabled,"raid state saved with campaign; default off");
        CampaignUnit patrolUnit=new CampaignUnit(UUID.randomUUID(),CampaignSavedData.PREFIX|77,1,0,CampaignKind.FIGHTER,new Vec3(0,220,0));patrolUnit.route=CampaignPatrol.NODES;patrolUnit.leg=5;CampaignUnit pb=CampaignUnit.load(patrolUnit.save());check(pb.route==CampaignPatrol.NODES&&pb.leg==5,"patrol route and leg persist");
        CampaignConfig onlyCoast=new CampaignConfig();check(onlyCoast.set("node_pac",0)&&onlyCoast.set("node_radar",0)&&onlyCoast.set("node_strike",0)&&onlyCoast.nodeType(new java.util.Random(3)).equals("COASTAL"),"coastal weight picks COASTAL");
        CampaignNode coast=new CampaignNode();coast.id=2;coast.type="COASTAL";check(CampaignNode.load(coast.save()).coastal(),"coastal node type persists");
        check(new CampaignUnit(UUID.randomUUID(),CampaignSavedData.PREFIX|91,2,0,CampaignKind.ASM,Vec3.ZERO).ammo==CampaignUnit.ASM_ROUNDS,"ASM launcher starts with two rounds");
        Vec3 launch=new Vec3(0,80,0);
        check(CampaignCombat.skim(new Vec3(5000,70,0),launch,63,100,63).y==63+CampaignCombat.ASM_SKIM_ABOVE_SEA&&CampaignCombat.skim(new Vec3(5000,70,0),launch,63,100,63).x==CampaignCombat.ASM_LOOKAHEAD
            &&CampaignCombat.skim(new Vec3(5000,70,0),launch,63,10,63).y==80,"anti-ship cruise skims the sea (look-ahead point), holds altitude while climbing out");
        check(CampaignCombat.skim(new Vec3(800,70,0),launch,63,100,63).y==70+CampaignCombat.ASM_POPUP&&CampaignCombat.skim(new Vec3(800,70,0),launch,63,100,63).x==800-CampaignCombat.ASM_DIVE
            &&CampaignCombat.skim(new Vec3(300,70,0),launch,63,100,63).y==70,"anti-ship terminal pops up above the target, then dives onto the hull inside ASM_DIVE");
        check(CampaignCombat.skim(new Vec3(5000,70,0),launch,63,100,110).y==110+CampaignCombat.ASM_TERRAIN_CLEAR,"anti-ship cruise clears coastal hills ahead");
        check(CampaignCombat.skim(new Vec3(300,60,0),launch,63,100,63).y==65,"anti-ship terminal never aims below the sea surface");
        check(CampaignCombat.skim(new Vec3(5000,70,0),launch,63,100,63,1).z>0&&CampaignCombat.skim(new Vec3(5000,70,0),launch,63,100,63,-1).z<0
            &&CampaignCombat.skim(new Vec3(5000,70,0),launch,63,100,63,-1).y>CampaignCombat.skim(new Vec3(5000,70,0),launch,63,100,63,1).y
            &&CampaignCombat.skim(new Vec3(300,70,0),launch,63,100,63,1).equals(CampaignCombat.skim(new Vec3(300,70,0),launch,63,100,63,-1)),"salvo rounds fly separate lanes (left/right, different heights) and merge on the dive");
        CompoundTag corrupt=node.save();corrupt.putInt("faction",999);boolean badNode=false;try{CampaignNode.load(corrupt);}catch(IllegalArgumentException expected){badNode=true;}check(badNode,"bad faction rejected before region lookup");
        CompoundTag brokenSave=d.save(new CompoundTag());ListTag brokenNodes=new ListTag();brokenNodes.add(corrupt);brokenSave.put("nodes",brokenNodes);var quarantine=CampaignSavedData.load(brokenSave);check(quarantine.enabled==d.enabled&&quarantine.nodes.isEmpty()&&quarantine.unread.size()==1&&!quarantine.units.isEmpty(),"corrupt node row set aside without disabling");
        check(CampaignSavedData.load(quarantine.save(new CompoundTag())).unread.size()==1,"set-aside row written back");
        CampaignSavedData pr=CampaignSavedData.load(d.save(new CompoundTag()));pr.nodes.clear();CampaignUnit dead=pr.units.get(bomber.id);pr.prune();pr.clock+=pr.config.ticks("prune_delay");pr.prune();
        check(!pr.units.containsKey(bomber.id)&&pr.removed.contains(bomber.contact)&&pr.contacts.get(bomber.contact)==null,"settled dead unit pruned");
        boolean resurrect=false;try{pr.add(dead);}catch(IllegalArgumentException expected){resurrect=true;}check(resurrect&&CampaignSavedData.load(pr.save(new CompoundTag())).removed.contains(bomber.contact),"pruned identity cannot return");
        CampaignNode cancelled=new CampaignNode();cancelled.battleStart=1;cancelled.reinforcementBudget=2;cancelled.dispatched=1;cancelled.inTransit=UUID.randomUUID();CampaignReinforcements.arrived(cancelled,5000,c);check(cancelled.dispatched==1&&!CampaignReinforcements.ready(cancelled,5001,c),"cancelled reinforcement keeps spent slot and gap");
        System.out.println("PASS campaign core: "+checks+" checks");
    }
}
