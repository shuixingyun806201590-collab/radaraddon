"""ECS-2 E1 engagement core: REAL Ecs2Station / EcsPlanner / ledger / queue / doctrine driven by a fake EcsWorld.

Covers: allocation (VLS pool vs fleet SAM vs CIWS vs RCWS by threat class), the three mode gates
(auto / semi / manual + observe-only), semi-auto confirm / veto / reassign / timeout, "CIWS always auto",
shoot-look-shoot vs ripple, shots-per-threat, ammunition reserve and its emergency override, zones,
weapons hold (guns held) / tight, radar loss (guns released, never held), disappearance = LOST (no kill),
receipts = HIT, other-console dedupe, per-scan budget, doctrine save/load clamps, opportunities, intercept math.

--old compiles the same harness against ddd81f49 and requires it to fail (the core did not exist).
Fake world only: no Minecraft, VS or Forge code runs here.
"""
import sys
import ecs2_fixtures as fx

PURE = ['Ecs2Station', 'EcsWorld', 'EcsPlanner', 'EcsPlan', 'EcsPlanItem', 'EcsGunPolicy', 'EcsBudget', 'EcsDoctrine',
        'EcsResponse', 'EcsPriority', 'EcsWeaponsStatus', 'EcsShooterKind', 'EcsShooterState', 'EcsTrackView',
        'EcsShotLedger', 'EcsShot', 'EcsShotState', 'EcsConfirmQueue', 'EcsPending', 'EcsEventLog', 'EcsLogEntry',
        'EcsLogCode', 'EcsFlash', 'EcsRejectReason', 'EcsRejectTally', 'EcsHitReceipt', 'EcsHitReceipts', 'EcsRcwsJob',
        'EcsGeometry', 'EcsAntennaOption', 'EcsAntennaPick', 'EcsFrameTrack', 'EcsFrameCard', 'EcsFrameInterceptor', 'EcsHullPlan',
        'Ecs2Frame', 'Ecs2Hud', 'EcsHudThreat', 'EcsThreatClass', 'EcsThreatClassifier', 'EcsThreatProbe',
        'EcsThreatVerdict']

HARNESS = r'''
import com.yourname.radaraddon.ecs2.*;import com.yourname.radaraddon.aps.ApsMode;import java.util.*;
public class CoreChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static final class Fake implements EcsWorld {
  long now=100;List<EcsShooterState> sh=new ArrayList<>();Set<UUID> dead=new HashSet<>();Set<Integer> icptDead=new HashSet<>();
  Map<UUID,EcsHitReceipt> receipts=new HashMap<>();Set<UUID> elsewhere=new HashSet<>();int nextIcpt=10;
  List<String> fired=new ArrayList<>();EcsGunPolicy policy;List<UUID> gunTargets=new ArrayList<>();List<String> rcws=new ArrayList<>();boolean failFire;
  public long now(){return now;}
  public List<EcsShooterState> shooters(Set<Long> d){List<EcsShooterState> o=new ArrayList<>();for(var s:sh)o.add(new EcsShooterState(s.index(),s.kind(),s.key(),s.label(),s.x(),s.y(),s.z(),s.ready(),s.loaded(),s.cooldown(),s.inFlight(),s.health(),s.enabled()&&!d.contains(s.key()),s.yawDeg(),s.firing(),s.minRange(),s.maxRange(),s.target()));return o;}
  public boolean threatAlive(UUID id,long ship){return !dead.contains(id);}
  public boolean interceptorFlying(int id){return !icptDead.contains(id);}
  public EcsHitReceipt receipt(UUID id){return receipts.get(id);}
  public boolean engagedElsewhere(UUID id){return elsewhere.contains(id);}
  public int fire(EcsPlanItem i,EcsTrackView t,EcsShooterState s){if(failFire)return -1;fired.add(i.kind()+":"+t.id().getLeastSignificantBits()+":"+i.origin());return i.kind()==EcsShooterKind.VLS?nextIcpt++:0;}
  public long expectedFlightTicks(EcsShooterState s,EcsTrackView t){return 200;}
  public void guns(EcsGunPolicy p,List<EcsTrackView> t){policy=p;gunTargets=new ArrayList<>();for(var v:t)gunTargets.add(v.id());}
  public void rcws(EcsShooterState s,EcsTrackView t,int age){rcws.add(s.index()+":"+t.id().getLeastSignificantBits());}
  public double vlsSpeedBpt(){return 7.9;}public double samSpeedBpt(){return 16;}
  public double[] interceptorState(int id){return new double[]{10,70,0,5,0,0};}
  public void diag(String c,String m){}
 }
 static EcsShooterState vls(int i,int rounds,int cd){return new EcsShooterState(i,EcsShooterKind.VLS,100+i,"VLS",0,70,0,cd>0?0:rounds,rounds,cd,0,100,true,0,false,30,400,null);}
 static EcsShooterState sam(int i,int rounds,double min,double max){return new EcsShooterState(i,EcsShooterKind.FLEET_SAM,200+i,"SAM",0,70,0,rounds,rounds,0,0,100,true,0,false,min,max,null);}
 static EcsShooterState rcws(int i){return new EcsShooterState(i,EcsShooterKind.RCWS,300+i,"RCWS",0,70,0,100,100,0,0,100,true,0,false,0,200,null);}
 static EcsTrackView t(long id,EcsThreatClass c,double dist,double tti,boolean inbound,boolean auth){
  return new EcsTrackView(new UUID(c.platform()?Ecs2Station.AIR_UUID_MSB:1,id),c,EcsThreatClassifier.value(c,false,inbound,tti,8),dist,tti,inbound,true,5,8,8,0,auth,!c.platform(),!c.platform(),c.platform()?id:0,dist,70,0,-8,0,0);}
 static int count(Fake w,String prefix){int k=0;for(var f:w.fired)if(f.startsWith(prefix))k++;return k;}
 public static void main(String[] a){
  // ---- doctrine
  EcsDoctrine d=new EcsDoctrine();req(d.preset==EcsDoctrine.PRESET_STANDARD&&d.encode().length==EcsDoctrine.LENGTH,"standard preset by default");
  req(EcsDoctrine.decode(d.encode()).equals(d),"doctrine round trip");
  int[] bad=d.encode();bad[10]=999999;bad[11]=99999;bad[12]=1;bad[13]=9;bad[15]=-4;bad[19]=99;bad[9]=EcsResponse.SALVO.code;
  var c=EcsDoctrine.decode(bad);req(c.midR<=EcsDoctrine.VLS_SEEK_LIMIT&&c.innerR>=40&&c.outerR>c.midR&&c.shots==3&&c.reserve==0&&c.autoConfirmSec==30,"clamped zones/counts");
  req(c.response(EcsThreatClass.FRIENDLY)==EcsResponse.IGNORE,"friendly can never be engaged by doctrine edit");
  req(EcsDoctrine.decode(new int[3]).equals(new EcsDoctrine())&&EcsDoctrine.decode(null).equals(new EcsDoctrine()),"wrong length -> standard");
  for(int p=0;p<3;p++){var x=EcsDoctrine.preset(p);req(x.midR<=EcsDoctrine.VLS_SEEK_LIMIT&&x.innerR<x.midR&&x.midR<x.outerR,"preset zones nest "+p);}
  req(EcsDoctrine.preset(EcsDoctrine.PRESET_MAX).shots>EcsDoctrine.preset(EcsDoctrine.PRESET_CONSERVE).shots,"max uses more rounds");

  // ---- AUTO: VLS for an inbound anti-ship missile in the mid zone, CIWS when inside the inner zone
  Ecs2Station st=new Ecs2Station();Fake w=new Fake();w.sh.add(vls(0,6,0));w.sh.add(vls(1,6,0));
  var m=t(1,EcsThreatClass.ANTI_SHIP,300,4,true,true);
  st.scan(w,ApsMode.AUTO,List.of(m),0,70,0);
  req(count(w,"VLS:1:AUTO_FIRE")==1,"auto fires one VLS round (shoot-look-shoot)");
  req(w.policy==EcsGunPolicy.DISPATCH&&w.gunTargets.isEmpty(),"outside the inner zone the guns are not given it");
  st.scan(w,ApsMode.AUTO,List.of(m),0,70,0);
  req(count(w,"VLS")==1&&st.lastPlan().reasons().get(m.id())==EcsRejectReason.WAIT_RESULT,"look: no second round while the first flies");
  // interceptor dies without a receipt -> MISS, then the second chance is NOT available with shots=1
  w.icptDead.add(10);w.now=110;st.scan(w,ApsMode.AUTO,List.of(m),0,70,0);
  req(st.ledger().misses()==1&&st.lastPlan().reasons().get(m.id())==EcsRejectReason.SHOTS_DONE,"one shot per threat by default; miss counted");
  // shots=2 gives the follow-up
  var d2=st.doctrine().copy();d2.shots=2;st.setDoctrine(d2.encode(),w.now);w.now=115;st.scan(w,ApsMode.AUTO,List.of(m),0,70,0);
  req(count(w,"VLS")==2,"second chance after the first result");
  // inner zone: guns get it as well (missile-then-gun)
  var close=t(1,EcsThreatClass.ANTI_SHIP,150,1.5,true,true);w.now=120;st.scan(w,ApsMode.AUTO,List.of(close),0,70,0);
  req(w.gunTargets.contains(close.id()),"inner zone hands the threat to the CIWS");
  // disappearance with rounds live -> LOST, not a kill
  w.dead.add(close.id());w.now=125;st.scan(w,ApsMode.AUTO,List.of(),0,70,0);
  req(st.ledger().lost()==1&&st.ledger().hits()==0,"vanished threat is lost (unconfirmed), never a hit");
  // receipt -> HIT
  Ecs2Station st2=new Ecs2Station();Fake w2=new Fake();w2.sh.add(vls(0,6,0));var m2=t(2,EcsThreatClass.CRUISE,250,5,true,true);
  st2.scan(w2,ApsMode.AUTO,List.of(m2),0,70,0);w2.receipts.put(m2.id(),new EcsHitReceipt(EcsShooterKind.VLS,10,w2.now+3));w2.dead.add(m2.id());w2.now=104;
  st2.scan(w2,ApsMode.AUTO,List.of(),0,70,0);req(st2.ledger().hits()==1&&st2.ledger().hitRatePct()==100,"hit receipt counts as a hit");
  req(st2.log().recent(32).stream().anyMatch(e->e.code()==EcsLogCode.HIT),"hit in the engagement log");
  // another weapon's receipt: superseded, not our hit
  Ecs2Station st3=new Ecs2Station();Fake w3=new Fake();w3.sh.add(vls(0,6,0));var m3=t(3,EcsThreatClass.ANTI_SHIP,250,5,true,true);
  st3.scan(w3,ApsMode.AUTO,List.of(m3),0,70,0);w3.receipts.put(m3.id(),new EcsHitReceipt(EcsShooterKind.CIWS,0,w3.now+2));w3.dead.add(m3.id());w3.now=103;
  st3.scan(w3,ApsMode.AUTO,List.of(),0,70,0);req(st3.ledger().hits()==0&&st3.ledger().superseded()==1,"CIWS kill supersedes the interceptor");

  // ---- zones / fit
  Ecs2Station z=new Ecs2Station();Fake wz=new Fake();wz.sh.add(vls(0,6,0));
  var far=t(4,EcsThreatClass.ANTI_SHIP,900,20,true,true);z.scan(wz,ApsMode.AUTO,List.of(far),0,70,0);
  req(wz.fired.isEmpty()&&z.lastPlan().reasons().get(far.id())==EcsRejectReason.OUT_OF_ZONE,"VLS waits for the 400 m seeker window");
  var tooClose=t(5,EcsThreatClass.ANTI_SHIP,20,0.2,true,true);z.scan(wz,ApsMode.AUTO,List.of(tooClose),0,70,0);
  req(z.lastPlan().reasons().get(tooClose.id())==EcsRejectReason.TOO_CLOSE&&wz.gunTargets.contains(tooClose.id()),"inside VLS minimum: guns only");
  var stale=t(6,EcsThreatClass.ANTI_SHIP,300,4,true,false);z.scan(wz,ApsMode.AUTO,List.of(stale),0,70,0);
  req(z.lastPlan().reasons().get(stale.id())==EcsRejectReason.STALE&&wz.gunTargets.isEmpty(),"coasting track: no missile, no gun");
  var passing=t(7,EcsThreatClass.ANTI_SHIP,300,4,false,true);z.scan(wz,ApsMode.AUTO,List.of(passing),0,70,0);
  req(z.lastPlan().reasons().get(passing.id())==EcsRejectReason.NOT_INBOUND,"weapons tight ignores a missile not pointed at us");
  var free=z.doctrine().copy();free.status=EcsWeaponsStatus.FREE;z.setDoctrine(free.encode(),wz.now);z.scan(wz,ApsMode.AUTO,List.of(passing),0,70,0);
  req(count(wz,"VLS:7")==1,"weapons free engages it");
  var bomb=new EcsTrackView(new UUID(1,8),EcsThreatClass.GUIDED_BOMB,60,300,4,true,true,5,8,8,0,true,false,true,0,300,70,0,-8,0,0);
  z.scan(wz,ApsMode.AUTO,List.of(bomb),0,70,0);req(z.lastPlan().reasons().get(bomb.id())==EcsRejectReason.INCOMPATIBLE,"VLS interceptor cannot lock this kind -> no wasted round");

  // ---- reserve and its emergency override
  Ecs2Station r=new Ecs2Station();Fake wr=new Fake();wr.sh.add(vls(0,2,0));
  var notUrgent=new EcsTrackView(new UUID(1,9),EcsThreatClass.ANTI_SHIP,90,350,20,true,true,5,8,8,0,true,true,true,0,350,70,0,-8,0,0);
  r.scan(wr,ApsMode.AUTO,List.of(notUrgent),0,70,0);req(wr.fired.isEmpty()&&r.lastPlan().reasons().get(notUrgent.id())==EcsRejectReason.RESERVE,"last 2 rounds kept for self defence");
  var urgent=t(10,EcsThreatClass.ANTI_SHIP,200,3,true,true);r.scan(wr,ApsMode.AUTO,List.of(urgent),0,70,0);
  req(count(wr,"VLS:10")==1,"an inbound threat inside 8 s may use the reserve");

  // ---- SEMI: card, confirm, veto, reassign, timeout; guns stay automatic
  Ecs2Station s=new Ecs2Station();Fake ws=new Fake();ws.sh.add(vls(0,6,0));
  EcsTrackView q1=t(11,EcsThreatClass.ANTI_SHIP,300,4,true,true),q2=t(12,EcsThreatClass.CRUISE,320,5,true,true),q3=t(13,EcsThreatClass.ANTI_SHIP,150,1,true,true);
  s.scan(ws,ApsMode.SEMI,List.of(q1,q2,q3),0,70,0);
  req(ws.fired.isEmpty()&&s.queue().size()==3,"semi-auto recommends, does not fire");
  req(ws.gunTargets.contains(q3.id()),"CIWS always automatic in semi mode");
  req(s.lastPlan().reasons().get(q1.id())==EcsRejectReason.PENDING,"card reason pending");
  s.confirm(q1.id(),ws.now);ws.now=105;s.scan(ws,ApsMode.SEMI,List.of(q1,q2,q3),0,70,0);
  req(count(ws,"VLS:11:CONFIRMED")==1&&count(ws,"VLS:12")==0,"confirmed card fires, the other waits");
  s.veto(q2.id(),ws.now);ws.now=110;s.scan(ws,ApsMode.SEMI,List.of(q2,q3),0,70,0);
  req(s.lastPlan().reasons().get(q2.id())==EcsRejectReason.REJECTED&&count(ws,"VLS:12")==0,"vetoed threat stays unengaged");
  s.reassign(q3.id(),EcsShooterKind.CIWS.code);ws.now=115;s.scan(ws,ApsMode.SEMI,List.of(q3),0,70,0);
  req(count(ws,"VLS:13")==0&&ws.gunTargets.contains(q3.id())&&s.lastPlan().reasons().get(q3.id())==EcsRejectReason.GUN_LAYER,"reassigned to guns: no missile");
  var timed=s.doctrine().copy();timed.autoConfirmSec=2;s.setDoctrine(timed.encode(),ws.now);
  var q4=t(14,EcsThreatClass.ANTI_SHIP,330,6,true,true);ws.now=200;s.scan(ws,ApsMode.SEMI,List.of(q4),0,70,0);
  req(count(ws,"VLS:14")==0,"timeout not yet");ws.now=240;s.scan(ws,ApsMode.SEMI,List.of(q4),0,70,0);
  req(count(ws,"VLS:14:TIMEOUT_FIRE")==1,"unanswered card fires after N seconds");
  EcsTrackView all1=t(15,EcsThreatClass.ANTI_SHIP,300,4,true,true),all2=t(16,EcsThreatClass.ANTI_SHIP,310,4,true,true);
  var noTimeout=s.doctrine().copy();noTimeout.autoConfirmSec=0;s.setDoctrine(noTimeout.encode(),ws.now);
  ws.now=300;s.scan(ws,ApsMode.SEMI,List.of(all1,all2),0,70,0);req(s.confirmAll(ws.now)==2,"confirm all");
  ws.now=305;s.scan(ws,ApsMode.SEMI,List.of(all1,all2),0,70,0);req(count(ws,"VLS:15:CONFIRMED")+count(ws,"VLS:16:CONFIRMED")==1,"one ready cell: one confirmed card fires this scan");
  req(s.queue().size()==1,"the other confirmed card survives the cell cooldown");
  ws.now=310;s.scan(ws,ApsMode.SEMI,List.of(all1,all2),0,70,0);req(count(ws,"VLS:15:CONFIRMED")==1&&count(ws,"VLS:16:CONFIRMED")==1,"both confirmed cards fire without re-confirming");
  // CIWS not always auto: guns need a card too
  Ecs2Station g=new Ecs2Station();Fake wg=new Fake();var gd=g.doctrine().copy();gd.ciwsAlwaysAuto=false;g.setDoctrine(gd.encode(),wg.now);
  var shell=t(17,EcsThreatClass.SHELL,120,1,true,true);g.scan(wg,ApsMode.SEMI,List.of(shell),0,70,0);
  req(wg.gunTargets.isEmpty()&&g.queue().size()==1,"guns wait for confirmation when the operator turns 'CIWS always auto' off");
  g.confirm(shell.id(),wg.now);wg.now=105;g.scan(wg,ApsMode.SEMI,List.of(shell),0,70,0);req(wg.gunTargets.contains(shell.id()),"confirmed gun card");

  // ---- MANUAL / OFF
  Ecs2Station mm=new Ecs2Station();Fake wm=new Fake();wm.sh.add(vls(0,6,0));var mt=t(18,EcsThreatClass.ANTI_SHIP,300,4,true,true);
  mm.scan(wm,ApsMode.MANUAL,List.of(mt),0,70,0);req(wm.fired.isEmpty()&&mm.lastPlan().reasons().get(mt.id())==EcsRejectReason.MANUAL,"manual mode does not fire by itself");
  mm.manual(mt.id(),wm.now);mm.scan(wm,ApsMode.MANUAL,List.of(mt),0,70,0);req(count(wm,"VLS:18:MANUAL_FIRE")==1,"explicit order fires once");
  wm.now=110;mm.scan(wm,ApsMode.MANUAL,List.of(mt),0,70,0);req(count(wm,"VLS:18")==1,"the order is consumed");
  Ecs2Station off=new Ecs2Station();Fake wo=new Fake();wo.sh.add(vls(0,6,0));var ot=t(19,EcsThreatClass.ANTI_SHIP,150,1,true,true);
  off.manual(ot.id(),wo.now);off.scan(wo,ApsMode.OFF,List.of(ot),0,70,0);
  req(wo.fired.isEmpty()&&wo.policy==EcsGunPolicy.RELEASE,"observe-only: no shot, guns on their own (not held)");
  // HOLD holds the guns, radar loss releases them
  var hold=off.doctrine().copy();hold.status=EcsWeaponsStatus.HOLD;off.setDoctrine(hold.encode(),wo.now);off.scan(wo,ApsMode.AUTO,List.of(ot),0,70,0);
  req(wo.policy==EcsGunPolicy.HOLD&&wo.fired.isEmpty(),"weapons hold occupies the guns");
  off.noRadar(wo);req(wo.policy==EcsGunPolicy.RELEASE,"radar lost / unbound: guns released, never held silent");

  // ---- air platforms: fleet SAM (smallest range that covers), never VLS; RCWS for slow drones
  Ecs2Station air=new Ecs2Station();Fake wa=new Fake();wa.sh.add(vls(0,6,0));wa.sh.add(sam(1,4,800,9000));wa.sh.add(sam(2,4,400,4800));wa.sh.add(rcws(3));
  var jet=t(20,EcsThreatClass.AIRCRAFT,3000,30,true,true);air.scan(wa,ApsMode.AUTO,List.of(jet),0,70,0);
  req(count(wa,"FLEET_SAM:20")==1&&count(wa,"VLS:20")==0,"aircraft gets a fleet SAM, not a VLS interceptor");
  var near=t(21,EcsThreatClass.DRONE,150,10,true,true);air.scan(wa,ApsMode.AUTO,List.of(near),0,70,0);
  req(air.lastPlan().rcws().size()==1,"slow drone in RCWS range gets the station");air.tick(wa);req(!wa.rcws.isEmpty(),"RCWS serviced between scans");
  var close2=t(22,EcsThreatClass.AIRCRAFT,600,8,true,true);air.scan(wa,ApsMode.AUTO,List.of(close2),0,70,0);
  req(air.lastPlan().reasons().get(close2.id())==null||air.lastPlan().reasons().get(close2.id())!=EcsRejectReason.TOO_CLOSE,"short-range SAM covers 600 m");
  req(wa.fired.stream().filter(f->f.startsWith("FLEET_SAM:22")).count()==1,"600 m aircraft engaged");
  // minimum range
  Ecs2Station mr=new Ecs2Station();Fake wmr=new Fake();wmr.sh.add(sam(0,4,800,9000));var heli=t(23,EcsThreatClass.AIRCRAFT,500,8,true,true);
  mr.scan(wmr,ApsMode.AUTO,List.of(heli),0,70,0);req(mr.lastPlan().reasons().get(heli.id())==EcsRejectReason.TOO_CLOSE,"inside the SAM minimum safe range");

  // ---- other console, budget, disabled weapon, fire failure
  Ecs2Station b=new Ecs2Station();Fake wb=new Fake();for(int i=0;i<8;i++)wb.sh.add(vls(i,6,0));
  var bd=b.doctrine().copy();bd.reserve=0;b.setDoctrine(bd.encode(),wb.now);
  List<EcsTrackView> swarm=new ArrayList<>();for(int i=0;i<20;i++)swarm.add(t(100+i,EcsThreatClass.ANTI_SHIP,200+i,3+i*0.01,true,true));
  wb.elsewhere.add(swarm.get(0).id());b.scan(wb,ApsMode.AUTO,swarm,0,70,0);
  req(wb.fired.size()==EcsBudget.MAX_LAUNCH_PER_SCAN,"per-scan launch budget");
  req(b.lastPlan().reasons().get(swarm.get(0).id())==EcsRejectReason.OTHER_STATION,"another console's live interceptor is respected");
  req(b.lastPlan().reasons().get(swarm.get(19).id())==EcsRejectReason.BUDGET,"tracks beyond 16 per scan wait for the next scan");
  Ecs2Station dis=new Ecs2Station();Fake wd=new Fake();wd.sh.add(vls(0,6,0));dis.toggleShooter(100);
  dis.scan(wd,ApsMode.AUTO,List.of(t(30,EcsThreatClass.ANTI_SHIP,300,4,true,true)),0,70,0);
  req(wd.fired.isEmpty(),"switched-off launcher is not used");dis.toggleShooter(100);
  wd.failFire=true;var ft=t(31,EcsThreatClass.ANTI_SHIP,300,4,true,true);dis.scan(wd,ApsMode.AUTO,List.of(ft),0,70,0);
  req(dis.lastPlan().reasons().get(ft.id())==EcsRejectReason.FIRE_FAILED&&dis.ledger().fired(ft.id())==0,"a refused launch is reported, not booked");
  var cool=new Ecs2Station();Fake wc=new Fake();wc.sh.add(vls(0,6,30));var ct=t(32,EcsThreatClass.ANTI_SHIP,300,4,true,true);
  cool.scan(wc,ApsMode.AUTO,List.of(ct),0,70,0);req(cool.lastPlan().reasons().get(ct.id())==EcsRejectReason.COOLDOWN,"cooling cell reported");
  var empty=new Ecs2Station();Fake we=new Fake();var et=t(33,EcsThreatClass.ANTI_SHIP,300,4,true,true);empty.scan(we,ApsMode.AUTO,List.of(et),0,70,0);
  req(empty.lastPlan().reasons().get(et.id())==EcsRejectReason.NO_AMMO,"no VLS round reported");
  req(empty.tally().count(EcsRejectReason.NO_AMMO)==1,"tally counts a reason once per change");
  empty.scan(we,ApsMode.AUTO,List.of(et),0,70,0);req(empty.tally().count(EcsRejectReason.NO_AMMO)==1,"not again while unchanged");

  // ---- ripple / salvo
  Ecs2Station rp=new Ecs2Station();Fake wp=new Fake();for(int i=0;i<3;i++)wp.sh.add(vls(i,6,0));
  rp.applyPreset(EcsDoctrine.PRESET_MAX,wp.now);var rt=t(40,EcsThreatClass.ANTI_SHIP,300,4,true,true);rp.scan(wp,ApsMode.AUTO,List.of(rt),0,70,0);
  req(count(wp,"VLS:40")==2,"salvo / ripple launches two at once");

  // ---- opportunities and geometry
  var dd=new EcsDoctrine();
  req(EcsPlanner.opportunities(t(50,EcsThreatClass.ANTI_SHIP,380,10,true,true),dd,7.9)>=1,"chances before the inner zone");
  req(EcsPlanner.opportunities(t(51,EcsThreatClass.ANTI_SHIP,150,1,true,true),dd,7.9)==0,"none left inside the inner zone");
  var receding=new EcsTrackView(new UUID(1,52),EcsThreatClass.ANTI_SHIP,10,300,-1,false,false,999,-3,3,0,true,true,true,0,300,70,0,3,0,0);
  req(EcsPlanner.opportunities(receding,dd,7.9)==-1,"not closing");
  double[] pip=EcsGeometry.intercept(0,0,0,10,100,0,0,-5,0,0);req(pip!=null&&Math.abs(pip[0]-100.0/15)<1e-6,"head-on intercept time");
  req(EcsGeometry.intercept(0,0,0,1,100,0,0,5,0,0)==null,"cannot catch a faster receding target");
  req(Math.abs(EcsGeometry.bearingDeg(0,0,0,-10))<1e-9&&Math.abs(EcsGeometry.bearingDeg(0,0,10,0)-90)<1e-9,"compass bearing north / east");

  // ---- persistence and HUD / frame views
  Ecs2Station p=new Ecs2Station();p.applyPreset(EcsDoctrine.PRESET_CONSERVE,0);p.saveCustom(1);p.toggleShooter(77L);
  Ecs2Station p2=new Ecs2Station();p2.load(p.doctrineArray(),p.customArray(),p.disabledArray());
  req(p2.doctrine().equals(p.doctrine())&&p2.isDisabled(77L)&&p2.customArray()!=null,"doctrine, custom preset and disabled weapons survive save/load");
  Ecs2Station old=new Ecs2Station();old.load(null,null,null);req(old.doctrine().equals(new EcsDoctrine()),"old console: standard preset");
  var hud=s.hud(ws.now);req(hud.threats().size()<=Ecs2Hud.MAX_THREATS&&hud.alert()>=0,"HUD bounded");
  var frame=st.frame(w,ApsMode.AUTO,List.of());req(frame.doctrine().length==EcsDoctrine.LENGTH&&frame.stats().length==Ecs2Frame.STATS,"frame shape");
  System.out.println("PASS ECS-2 core "+n+" assertions (real station/planner/ledger/queue with a fake world)");
 }
}
'''


def tree(rev):
    t = fx.base_tree()
    t.real("aps/ApsMode.java", rev)
    for name in PURE:
        try:
            t.real("ecs2/" + name + ".java", rev)
        except FileNotFoundError:
            pass
    t.raw("CoreChecks.java", HARNESS)
    return t


def main():
    old = "--old" in sys.argv
    ok, out = fx.compile_run(tree(fx.OLD_REV if old else None), "CoreChecks")
    lines = [x for x in out.strip().splitlines() if "Picked up" not in x]
    if old:
        print(("EXPECTED-FAIL" if not ok else "UNEXPECTED-PASS") + " ECS-2 core on " + fx.OLD_REV + " :: " + (lines[0][:160] if lines else ""))
        sys.exit(1 if not ok else 2)
    print("\n".join(lines[-3:]) if ok else out[-3000:])
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
