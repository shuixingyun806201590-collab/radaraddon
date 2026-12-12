package com.yourname.radaraddon.campaign;
import java.util.UUID;
import com.yourname.radaraddon.campaign.road.*;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
public class ConvoyChecks {
 static CompoundTag invalidImage(){CompoundTag t=new CompoundTag();t.putInt("schema",1);return t;}
 static int count;static void check(boolean b,String msg){count++;if(!b)throw new AssertionError(msg);}
 public static void main(String[] args){
  RoadGraph graph=new RoadGraph();
  for(int i=1;i<=2;i++){
   RoadEdge e=new RoadEdge();e.id=i;e.a=0;e.b=i;e.px=new int[]{0,128};e.py=new int[]{64,64};e.pz=new int[]{0,64*i};e.kind=new byte[2];graph.edges.add(e);
  }
  RoadVerifier verifier=new RoadVerifier(new RoadParams(),0);
  verifier.reset(graph);
  RoadGroundProbe missing=new RoadGroundProbe(){
   public int minY(){return -64;}
   public int maxY(){return 320;}
   public int floor(int x,int z){return 64;}
   public int classify(int x,int y,int z){return 0;}
   public boolean loaded(int x,int z){return false;}
  };
  check(verifier.step(i->true,null,missing)==RoadVerifier.WAIT && verifier.current().id==1,"loaded graph starts verification");
  check(!verifier.prefer(2,i->i!=2) && verifier.current().id==1,"unsettled route cannot interrupt");
  check(verifier.prefer(2,i->true) && verifier.current().id==2,"convoy interrupts background verification");
  check(!verifier.prefer(2,i->true) && verifier.step(i->true,null,missing)==RoadVerifier.WAIT,"retain lease on repeated priority");
  check(!verifier.allowed(graph.edge(2)),"priority cannot skip ground check");
  check(CampaignConvoyRules.quietSince(100,-1,4500,false)==-1,"boundary player retains hull");
  check(CampaignConvoyRules.quietSince(100,-1,5000,true)==-1,"incoming round retains hull");
  check(CampaignConvoyRules.quietSince(100,-1,Double.NaN,false)==-1,"bad distance fails closed");
  long since=CampaignConvoyRules.quietSince(100,-1,5000,false);
  check(since==100,"timer starts after leaving");check(!CampaignConvoyRules.maySleep(6099,since,-1000),"not early");
  check(CampaignConvoyRules.maySleep(6100,since,-1000),"five minute boundary");
  check(!CampaignConvoyRules.maySleep(6100,since,6000),"new hit extends keep");
  check(CampaignConvoyRules.quietSince(6000,since,3000,false)==-1,"return resets timer");
  check(!CampaignConvoyRules.maySleep(6100,-1,0),"unset timer cannot reclaim");
  check(CampaignConvoyRules.advance(254,256,true)==255,"route endpoint remains");
  check(CampaignConvoyRules.advance(42,256,false)==42,"disabled truck cannot virtually drive");
  check(CampaignConvoyRules.readyStart(new long[]{32767},256)==176,"initial built corridor");
  check(CampaignConvoyRules.readyStart(new long[]{32767L<<18},600)==464,"skip missing start");
  check(CampaignConvoyRules.readyStart(new long[]{32767L^8},256)==-1,"gap blocks corridor");
  check(CampaignConvoyRules.readyStart(new long[]{-1L<<60,2047},1300)==1136,"window across word boundary");
  check(CampaignConvoyRules.readyStart(new long[]{16383},256)==-1,"short window rejected");
  check(CampaignConvoyRules.LEAD-2*CampaignConvoyRules.GAP>=16,"rear margin");
  check(!CampaignConvoyRules.separated(Vec3.ZERO,new Vec3(40,100,0)),"bend or height cannot hide overlap");
  check(CampaignConvoyRules.separated(Vec3.ZERO,new Vec3(56,0,0)),"allow exact separation");
  check(CampaignConvoyRules.follow(60,64,132)==60,"stationary lead");
  check(CampaignConvoyRules.follow(60,64,133)==61,"preserve headway");
  check(CampaignConvoyRules.follow(60,64,80)==60,"compressed save never reverses");
  CampaignConvoy c=new CampaignConvoy();c.zone=0;c.edge=9;c.x=new int[256];c.y=new int[256];c.z=new int[256];
  for(int i=0;i<256;i++){c.x[i]=i;c.y[i]=80;}
  for(int i=0;i<3;i++){CampaignUnit u=new CampaignUnit(UUID.randomUUID(),1000+i,0,0,CampaignKind.TRUCK,c.point(100-i*30));c.vehicles.add(new CampaignConvoyVehicle(u,100-i*30));}
  CampaignConvoy old=new CampaignConvoy();old.x=new int[1024];old.y=new int[1024];old.z=new int[1024];
  for(int i=0;i<3;i++)old.vehicles.add(new CampaignConvoyVehicle(c.vehicles.get(i).unit,520-32*i));
  check(CampaignConvoyRules.firstSection(old)==27,"e6 starts at rear buffer, not section zero");
  check(CampaignConvoyRules.lastSection(old)==44,"e6 extends beyond lead");
  for(var v:old.vehicles){
   check((v.sample-16)/16>=CampaignConvoyRules.firstSection(old),"rear fully covered");
   check((v.sample+52)/16<=CampaignConvoyRules.lastSection(old),"forward fully covered");
  }
  RoadLine line=new RoadLine();line.n=1024;line.x=old.x.clone();line.y=old.y.clone();line.z=old.z.clone();
  check(CampaignConvoyRules.matches(line,old),"unchanged e6 accepted");
  line.y[488]++;
  check(!CampaignConvoyRules.matches(line,old),"same id with changed profile cannot be used");
  check(CampaignConvoyRules.lastSection(c)==15,"window clipped to endpoint");
  var first=c.vehicles.get(0);first.unit.hp=23;first.unit.damage.put(UUID.randomUUID(),77.0);first.phase="LIVE";first.unit.shipId=44;first.anchor=1234;first.hull.putInt("schema",1);
  c.vehicles.get(1).unit.destroyed=true;c.vehicles.get(1).unit.settled=true;c.vehicles.get(1).unit.hp=0;
  CompoundTag saved=c.save();CampaignConvoy copy=CampaignConvoy.load(saved);
  check(copy.alive()==2,"dead member stays dead");check(copy.vehicles.get(0).unit.hp==23,"partial HP retained");
  check(copy.vehicles.get(0).unit.id.equals(first.unit.id),"persistent identity");check(copy.vehicles.get(0).unit.damage.equals(first.unit.damage),"contributions retained");
  check(copy.vehicles.get(0).unit.shipId==44,"restart attaches original hull");check(copy.vehicles.get(0).anchor==1234,"damage anchor retained");
  check(copy.vehicles.get(1).unit.settled,"payment receipt retained");check(copy.vehicles.get(0).hull.equals(first.hull),"structural image retained");
  first.hull.putBoolean("changed",true);check(!copy.vehicles.get(0).hull.contains("changed"),"image not aliased");
  check(copy.point(9999).x==255.5,"endpoint clamped");
  CompoundTag bad=saved.copy();bad.putIntArray("y",new int[0]);try{CampaignConvoy.load(bad);throw new AssertionError("bad route accepted");}catch(IllegalArgumentException expected){count++;}
  bad=saved.copy();bad.put("vehicles",new ListTag());try{CampaignConvoy.load(bad);throw new AssertionError("empty convoy accepted");}catch(IllegalArgumentException expected){count++;}
  CompoundTag image=new CompoundTag();image.putInt("schema",1);ListTag cells=new ListTag();
  for(int i=0;i<432;i++){CompoundTag cell=new CompoundTag();cell.putString("Name",i==0?"radaraddon:ground_ai_core":i<7?"radaraddon:car_tire_medium":"minecraft:air");cells.add(cell);}image.put("cells",cells);
  check(CampaignConvoyHull.movable(image),"six wheels can virtually move");
  cells.getCompound(1).putString("Name","minecraft:air");cells.getCompound(2).putString("Name","minecraft:air");
  check(CampaignConvoyHull.movable(image),"four wheels threshold");cells.getCompound(3).putString("Name","minecraft:air");check(!CampaignConvoyHull.movable(image),"major wheel loss stays immobilized");
  check(!CampaignConvoyHull.movable(invalidImage()),"incomplete structural image fails closed");
  CampaignSavedData ledger=new CampaignSavedData();CampaignUnit victim=copy.vehicles.get(0).unit;
  CampaignRewards.destroyed(null,ledger,victim);int payments=ledger.rewards.size();CampaignRewards.destroyed(null,ledger,victim);
  check(payments==1&&ledger.rewards.size()==1,"one reward per contributor despite duplicate kill");
  CampaignUnit victimAgain=CampaignUnit.load(victim.save());CampaignRewards.destroyed(null,ledger,victimAgain);check(ledger.rewards.size()==1,"reloaded settled truck cannot pay twice");
  System.out.println("PASS convoy state/lifecycle: "+count+" checks; no live Forge/VS claim");
 }
}
