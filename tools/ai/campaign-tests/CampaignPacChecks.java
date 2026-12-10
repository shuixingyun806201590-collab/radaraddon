import com.yourname.radaraddon.campaign.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Actual production state/NBT checks; no duplicated lifecycle implementation. */
public final class CampaignPacChecks {
    private static int checks;
    private static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    private static CampaignUnit add(CampaignSavedData d,CampaignKind kind){
        CampaignUnit u=new CampaignUnit(UUID.randomUUID(),d.allocate(),0,0,kind,Vec3.ZERO);d.add(u);return u;
    }
    public static void main(String[] args){
        CampaignSavedData d=new CampaignSavedData();CampaignNode n=new CampaignNode();n.zone=0;d.nodes.put(0,n);
        CampaignUnit p2=add(d,CampaignKind.PAC2),p3=add(d,CampaignKind.PAC3),tor=add(d,CampaignKind.TOR),radar=add(d,CampaignKind.RADAR);
        check(p2.ammo==4&&p3.ammo==16,"new battery fixed 4+16");
        d.clock=100;CampaignPacCycle.tick(d,n);check(CampaignPacCycle.state(n)==0,"ready red");
        p2.ammo=0;p3.ammo=1;CampaignPacCycle.tick(d,n);check(n.pacEmptyAt<0,"one round remains: not suppressed");
        p3.ammo=0;CampaignPacCycle.tick(d,n);check(n.pacEmptyAt==100&&CampaignPacCycle.state(n)==1,"last round starts yellow once");
        d.clock=699;CampaignPacCycle.tick(d,n);check(CampaignPacCycle.radarOn(n,d.clock),"emitter remains through tick 599");
        d.clock=700;CampaignPacCycle.tick(d,n);check(!CampaignPacCycle.radarOn(n,d.clock),"emitter closes at tick 600");
        check(n.pacEmptyAt==100,"polling cannot restart reload deadline");
        CampaignNode restored=CampaignNode.load(n.save());check(restored.pacEmptyAt==100,"reload persists exact start");
        d.clock=100+CampaignPacCycle.RELOAD-1;CampaignPacCycle.tick(d,n);check(p2.ammo==0&&p3.ammo==0,"no incremental reload before 30min");
        d.clock++;CampaignPacCycle.tick(d,n);check(p2.ammo==4&&p3.ammo==16&&CampaignPacCycle.state(n)==0,"reload full and red at 30min");
        p2.hp=0;p2.destroyed=true;p2.settled=true;CampaignPacCycle.tick(d,n);check(CampaignPacCycle.state(n)==0,"partial destruction not DEAD");
        p3.ammo=0;CampaignPacCycle.tick(d,n);check(CampaignPacCycle.state(n)==1,"surviving empty PAC counts as SEAD");
        p3.hp=0;p3.destroyed=true;p3.settled=true;CampaignPacCycle.tick(d,n);long end=d.clock+CampaignPacCycle.REPAIR;
        check(n.pacRepairAt==end&&n.pacEmptyAt<0&&CampaignPacCycle.state(n)==2,"all PAC destroyed: DEAD overrides reload");
        check(!n.disabled&&tor.alive()&&tor.ammo==8,"node and Tor not disabled/reset");
        check(!CampaignPacCycle.radarOn(n,d.clock),"DEAD radar off even if radar survives");
        restored=CampaignNode.load(n.save());check(restored.pacRepairAt==end,"3h deadline survives reload");
        d.clock=end-1;CampaignPacCycle.tick(d,n);check(n.pacRepairAt==end&&!p2.alive()&&!p3.alive(),"no resurrection before deadline");
        p2.endedAt=0;p3.endedAt=0;d.prune();check(d.units.containsKey(p2.id)&&d.units.containsKey(p3.id),"dead PAC retained for repair despite prune TTL");
        d.clock=end;CampaignPacCycle.tick(d,n);check(CampaignPacCycle.state(n)==2,"deadline alone cannot fake repair");
        p2.retired=true;CampaignUnit fresh2=add(d,CampaignKind.PAC2);CampaignPacCycle.tick(d,n);check(CampaignPacCycle.state(n)==2,"one replacement still grey");
        p3.retired=true;CampaignUnit fresh3=add(d,CampaignKind.PAC3);radar.hp=0;CampaignPacCycle.tick(d,n);
        check(CampaignPacCycle.state(n)==2,"two rebuilt launchers wait for destroyed radar repair");
        radar.hp=radar.kind.hp;CampaignPacCycle.tick(d,n);
        check(CampaignPacCycle.state(n)==0&&fresh2.ammo==4&&fresh3.ammo==16,"both replacements restore red and inventory");
        check(p2.settled&&p3.settled&&tor.alive()&&radar.alive(),"repair does not clear death receipts or damage local defence");
        CompoundTag old=n.save();old.remove("pacEmptyAt");old.remove("pacRepairAt");restored=CampaignNode.load(old);
        check(restored.pacEmptyAt==-1&&restored.pacRepairAt==-1,"old NBT defaults safe");
        CompoundTag ammo=fresh3.save();ammo.putInt("ammo",999);check(CampaignUnit.load(ammo).ammo==16,"old overstock clamped");
        ammo.putInt("ammo",7);check(CampaignUnit.load(ammo).ammo==7,"old partial stock not replenished on load");
        n.pacRepairAt=500000;n.battleStart=1;p2.retired=false;p2.lastHit=400000;
        check(!CampaignPacCycle.repairReady(n,p2,499999,18000,true,false,false),"real repair gate refuses early repair");
        check(CampaignPacCycle.repairReady(n,p2,500000,18000,true,false,false),"real repair gate allows deadline with player nearby and battle active");
        radar.hp=0;radar.lastHit=499999;
        check(CampaignPacCycle.repairReady(n,radar,500000,18000,true,false,false),"late radar kill shares battery repair deadline");
        check(!CampaignPacCycle.repairReady(n,p2,500000,18000,false,true,false),"owned wreck blocks block replacement");
        check(!CampaignPacCycle.repairReady(n,p2,500000,18000,false,false,true),"nuclear lock retained");
        tor.hp=0;tor.lastHit=400000;
        check(CampaignPacCycle.repairReady(n,tor,410000,6000,false,false,false),"local defence repair independent of 3h timer and battle");
        check(!CampaignPacCycle.repairReady(n,tor,410000,6000,true,false,false),"local defence keeps no-pop-in distance rule");
        n.pacRepairAt=-1;n.battleStart=-1;p2.lastHit=100;
        check(!CampaignPacCycle.repairReady(n,p2,100+CampaignPacCycle.REPAIR-1,18000,false,false,false),"partial PAC loss cannot repair in 15 minutes");
        check(CampaignPacCycle.repairReady(n,p2,100+CampaignPacCycle.REPAIR,18000,false,false,false),"partial PAC loss repaired at 3h");
        n.type="COASTAL";n.pacEmptyAt=-1;fresh2.ammo=0;fresh3.ammo=0;CampaignPacCycle.tick(d,n);check(n.pacEmptyAt==-1,"coastal lifecycle unchanged");
        CampaignSavedData fixture=new CampaignSavedData();
        check(CampaignPacTest.nearest(fixture,Vec3.ZERO)==null,"empty fixture has no bogus node");
        CampaignNode near=new CampaignNode();near.id=2;near.zone=0;near.pos=new Vec3(100,900,0);near.disabled=true;
        CampaignNode far=new CampaignNode();far.id=3;far.zone=0;far.pos=new Vec3(500,0,0);
        CampaignNode radarOnly=new CampaignNode();radarOnly.id=4;radarOnly.zone=0;radarOnly.type="RADAR";radarOnly.pos=new Vec3(5,0,0);
        fixture.nodes.put(2,near);fixture.nodes.put(3,far);fixture.nodes.put(4,radarOnly);
        check(CampaignPacTest.nearest(fixture,Vec3.ZERO)==near,"nearest PAC includes destroyed nodes, ignores height and closer non-PAC");
        near.type="RADAR";far.type="STRIKE";
        check(CampaignPacTest.nearest(fixture,Vec3.ZERO)==radarOnly,"without PAC choose nearest combat-node position to rebuild");
        fixture.pacTestNode=4;fixture.pacTestReset=true;fixture.pacTestCreative=0;
        CampaignSavedData fixtureReload=CampaignSavedData.load(fixture.save(new CompoundTag()));
        check(CampaignPacTest.active(fixtureReload)&&fixtureReload.pacTestNode==4&&fixtureReload.pacTestReset,"test cleanup survives reload");
        check(fixtureReload.pacTestCreative==0,"previous creative hostility saved");
        CompoundTag beforeFixture=fixture.save(new CompoundTag());beforeFixture.remove("pacTestNode");beforeFixture.remove("pacTestReset");
        check(!CampaignPacTest.active(CampaignSavedData.load(beforeFixture)),"old saves do not accidentally enter test mode");
        UUID enemyShot=UUID.randomUUID(),playerShot=UUID.randomUUID();
        CompoundTag enemyTag=new CompoundTag();enemyTag.putLong("source",12);enemyTag.putBoolean("impactPending",true);
        CompoundTag playerTag=new CompoundTag();playerTag.putLong("source",0);
        fixture.shots.put(enemyShot,enemyTag);fixture.shots.put(playerShot,playerTag);
        check(CampaignCombat.cancelSavedEnemyShots(fixture).contains(enemyShot),"test cancels persisted enemy shot before hydration");
        check(!fixture.shots.containsKey(enemyShot)&&fixture.shots.containsKey(playerShot),"player shot preserved, pending hostile impact removed");
        check(fixture.impacts.containsKey(enemyShot),"cancellation receipt prevents duplicate enemy re-adoption");
        check(CampaignCombat.cancelSavedEnemyShots(fixture).isEmpty(),"enemy cancellation is idempotent");
        System.out.println("PASS PAC lifecycle: "+checks+" checks");
    }
}
