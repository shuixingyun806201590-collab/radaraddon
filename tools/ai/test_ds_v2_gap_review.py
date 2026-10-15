"""Production quote/payment entry and download store; only MC/currency/deployment boundaries are faked."""
from pathlib import Path
import os,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
def jdk_bin():
    home=os.environ.get('JAVA_HOME')
    if home:
        exe=Path(home)/'bin'/('javac.exe' if os.name=='nt' else 'javac')
        if exe.exists(): return exe.parent
    win=Path(r'C:\Program Files\BellSoft\LibericaJDK-17\bin')
    if win.exists(): return win
    return win
JAVA=jdk_bin()
B='com.yourname.radaraddon'
STUBS={
'net.minecraft.core.BlockPos':'public class BlockPos {}',
'net.minecraft.server.MinecraftServer':'''public class MinecraftServer {
 public java.nio.file.Path getWorldPath(Object resource){return java.nio.file.Path.of(System.getProperty("java.io.tmpdir"),"ds-pay-gap");}
 public net.minecraft.server.level.ServerLevel overworld(){return null;}
 public PlayerList getPlayerList(){return new PlayerList();}
 public static class PlayerList {
  public net.minecraft.server.level.ServerPlayer getPlayer(java.util.UUID id){
   if(id==null) return null;
   net.minecraft.server.level.ServerPlayer p=new net.minecraft.server.level.ServerPlayer();
   return p.getUUID().equals(id)?p:null;
  }
 }
}''',
'net.minecraft.world.level.storage.LevelResource':'public class LevelResource { public static final LevelResource ROOT=new LevelResource(); }',
'net.minecraft.server.level.ServerLevel':'''public class ServerLevel {
 public long getGameTime(){return 1L;}
 public net.minecraft.resources.ResourceKey dimension(){return new net.minecraft.resources.ResourceKey();}
 public net.minecraft.world.level.saveddata.DimensionDataStorage getDataStorage(){return null;} }''',
'net.minecraft.resources.ResourceLocation':'public class ResourceLocation { public String toString(){return "minecraft:overworld";} }',
'net.minecraft.resources.ResourceKey':'public class ResourceKey { public ResourceLocation location(){return new ResourceLocation();} }',
'net.minecraft.nbt.Tag':'public class Tag { public static final int TAG_COMPOUND=10; }',
'net.minecraft.nbt.CompoundTag':'''public class CompoundTag {
 public boolean getBoolean(String k){return false;} public int getInt(String k){return 0;} public long getLong(String k){return 0L;}
 public String getString(String k){return "";} public ListTag getList(String k,int t){return new ListTag();}
 public void putBoolean(String k,boolean v){} public void putInt(String k,int v){} public void putLong(String k,long v){}
 public void putString(String k,String v){} public void put(String k,Object v){} }''',
'net.minecraft.nbt.ListTag':'public class ListTag { public int size(){return 0;} public CompoundTag getCompound(int i){return new CompoundTag();} public void add(CompoundTag t){} }',
'net.minecraft.world.level.saveddata.SavedData':'''public class SavedData { public void setDirty(){}
 public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag){return tag;} }''',
'net.minecraft.world.level.saveddata.DimensionDataStorage':'''public class DimensionDataStorage {
 public <T extends SavedData> T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag,T> load, java.util.function.Supplier<T> factory, String name){return factory.get();} }''',
'net.minecraft.server.level.ServerPlayer':'''public class ServerPlayer {
 public final net.minecraft.server.MinecraftServer server=new net.minecraft.server.MinecraftServer();
 public java.util.UUID getUUID(){return new java.util.UUID(1,2);}
 public Object getInventory(){return this;}
 public boolean isCreative(){return false;}
 public boolean hasPermissions(int n){return false;}
 public net.minecraft.server.level.ServerLevel serverLevel(){return new net.minecraft.server.level.ServerLevel();} }''',
B+'.arena.ArenaOps':'public class ArenaOps {public static boolean blocksShipYard(net.minecraft.server.level.ServerPlayer p){return false;}}',
B+'.blueprint.AircraftBlueprint':'public class AircraftBlueprint {public java.util.List<Object> companions=java.util.List.of();}',
B+'.shipyard.BlueprintImportScan':'''public class BlueprintImportScan {public static class Result {
 public boolean passed=true; public java.util.List<String> reasons=java.util.List.of();public Object billable;
 } public static Result inspect(com.yourname.radaraddon.blueprint.AircraftBlueprint b){return new Result();}}''',
B+'.shipyard.TaovHarborPriceLookup':'''public class TaovHarborPriceLookup {public static class Quote {
 public java.util.List<String> rejects=java.util.List.of();public int total=10;
 } public static Quote price(net.minecraft.server.level.ServerPlayer p,Object b){return new Quote();}}''',
B+'.shipyard.PlayerYardProfile':'public class PlayerYardProfile {public static boolean room=true;public boolean canBindMore(){return room;}}',
B+'.shipyard.ShipYardSavedData':'''public class ShipYardSavedData {public static ShipYardSavedData get(Object server){return new ShipYardSavedData();}
 public PlayerYardProfile profile(java.util.UUID id){return new PlayerYardProfile();}}''',
B+'.shipyard.ShipYardOps':'public class ShipYardOps {public static void touchOnline(net.minecraft.server.level.ServerPlayer p){}}',
B+'.shipyard.ChequeCurrency':'''public class ChequeCurrency {public static int paid,refunded;
 public static boolean itemsPresent(){return true;} public static int balanceInInventory(Object i){return 1000;}
 public static boolean tryTake(net.minecraft.server.level.ServerPlayer p,int n){paid+=n;return true;}
 public static void giveChequePoints(net.minecraft.server.level.ServerPlayer p,int n){refunded+=n;}}''',
B+'.deadlystrike.DsRtbExchange':'''public class DsRtbExchange {
 public static String status="ABSENT",next="READY";public static boolean result=true;
 public static com.yourname.radaraddon.blueprint.AircraftBlueprint decodeHull(byte[] b){return new com.yourname.radaraddon.blueprint.AircraftBlueprint();}
 public static String spawnStatus(net.minecraft.server.level.ServerPlayer p,long n,com.yourname.radaraddon.deadlystrike.v2.DsAiAsset a,String r){return r==null||r.isBlank()?"CONFLICT":status;}
 public static String spawnPhase(net.minecraft.server.level.ServerPlayer p,String r){return r==null||r.isBlank()?"UNKNOWN":status;}
 public static boolean spawnCharged(net.minecraft.server.level.ServerPlayer p,long n,net.minecraft.core.BlockPos pos,Object near,byte[] b,com.yourname.radaraddon.deadlystrike.v2.DsAiAsset a,String r){status=next;return result;}
}''',
}
HARNESS=r'''
package com.yourname.radaraddon.deadlystrike;
import com.yourname.radaraddon.deadlystrike.v2.*;
import com.yourname.radaraddon.shipyard.*;
import java.nio.file.*;import java.util.*;
public class GapReview {
 static int n;static void check(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 static void reset(){DsSpawnQuote.clear();ChequeCurrency.paid=ChequeCurrency.refunded=0;DsRtbExchange.status="ABSENT";DsRtbExchange.next="READY";DsRtbExchange.result=true;PlayerYardProfile.room=true;}
 public static void main(String[] args)throws Exception {
  var p=new net.minecraft.server.level.ServerPlayer();byte[] hull={1,2};
  var a=new DsAiAsset(2,new DsAssetRef("radaraddon:test",1),"test",DsBrainSpec.bomber(),List.of(),"","FULL",DsBlueprintService.sha(hull));
  reset();check("QUOTE".equals(DsSpawnQuote.quote(p,a,hull).code),"quote available");
  check("OK".equals(DsSpawnQuote.pay(p,1,null,null,a,hull,"one").code)&&ChequeCurrency.paid==10,"first charge");
  DsSpawnQuote.quote(p,a,hull);
  check("OK".equals(DsSpawnQuote.pay(p,1,null,null,a,hull,"one").code)&&ChequeCurrency.paid==10,"replayed completed deployment does not charge twice");
  reset();DsSpawnQuote.quote(p,a,hull);DsRtbExchange.next="PENDING";DsRtbExchange.result=false;
  check("BLOCKED".equals(DsSpawnQuote.pay(p,1,null,null,a,hull,"two").code)&&ChequeCurrency.refunded==0,"uncertain created hull is not refunded");
  DsSpawnQuote.pay(p,1,null,null,a,hull,"two");check(ChequeCurrency.paid==10,"pending retry does not charge again");
  reset();DsSpawnQuote.quote(p,a,hull);DsRtbExchange.next="ABSENT";DsRtbExchange.result=false;
  DsSpawnQuote.pay(p,1,null,null,a,hull,"three");check(ChequeCurrency.paid==10&&ChequeCurrency.refunded==10,"definitely uncreated failure refunds");
  DsSpawnQuote.pay(p,1,null,null,a,hull,"three");check(ChequeCurrency.paid==10&&ChequeCurrency.refunded==10,"consumed quote cannot charge/refund twice");
  reset();DsSpawnQuote.quote(p,a,hull);PlayerYardProfile.room=false;
  check("BLOCKED".equals(DsSpawnQuote.pay(p,1,null,null,a,hull,"four").code)&&ChequeCurrency.paid==0,"quota rechecked at pay");
  reset();DsSpawnQuote.quote(p,a,hull);
  var changed=new DsAiAsset(2,new DsAssetRef("radaraddon:test",2),"changed",a.brain,List.of(),"","FULL",a.hullHash);
  check("REJECTED".equals(DsSpawnQuote.pay(p,1,null,null,changed,hull,"five").code)&&ChequeCurrency.paid==0,"same hull different asset cannot use old quote");
  check("BLOCKED".equals(DsSpawnQuote.pay(p,1,null,null,a,hull,"").code)&&ChequeCurrency.paid==0,"invalid request never charged");
  var store=new DsAssetDownloadStore();var dir=Files.createTempDirectory("ds-download");
  byte[] body="abcdef".getBytes();String hash=DsBlueprintService.sha(body);byte[] left={97,98,99},right={100,101,102};
  check(store.accept(dir,"r","a.dsai2",6,hash,0,2,left,0).equals("IGNORED"),"unsolicited download ignored");
  store.expect("r",0);
  check(store.accept(dir,"r","a.dsai2",6,hash,1,2,right,0).equals("PARTIAL"),"out of order chunk waits");
  check(store.accept(dir,"r","a.dsai2",6,hash,0,2,left,1).equals("OK")&&Arrays.equals(body,Files.readAllBytes(dir.resolve("a.dsai2"))),"hash verified body written");
  check(store.accept(dir,"r","a.dsai2",6,hash,0,2,left,2).equals("IGNORED"),"completed request cannot overwrite again");
  store.expect("x",3);store.accept(dir,"x","a.dsai2",6,hash,0,2,left,3);
  check(store.accept(dir,"x","b.dsai2",6,hash,1,2,right,4).equals("REJECTED"),"mixed download header rejected");
  store.expect("bad",5);store.accept(dir,"bad","a.dsai2",6,hash,0,2,left,5);
  check(store.accept(dir,"bad","a.dsai2",6,hash,0,2,new byte[]{9,9,9},5).equals("REJECTED"),"conflicting duplicate rejected");
  check(Arrays.equals(body,Files.readAllBytes(dir.resolve("a.dsai2"))),"failed download preserves old file");
  store.expect("old",0);check(store.accept(dir,"old","a.dsai2",6,hash,0,2,left,201).equals("IGNORED"),"download expires");
  store.expect("hash",201);check(store.accept(dir,"hash","a.dsai2",6,"0".repeat(64),0,1,body,201).equals("REJECTED"),"wrong content hash fails rather than waiting forever");
  store.expect("path",202);check(store.accept(dir,"path","../a.dsai2",6,hash,0,2,left,202).equals("REJECTED"),"path escape denied");
  store.expect("huge",203);check(store.accept(dir,"huge","a.dsai2",Integer.MAX_VALUE,hash,0,2,left,203).equals("REJECTED"),"oversize denied before allocation");
  store.expect("closed",204);store.clear();check(store.accept(dir,"closed","a.dsai2",6,hash,0,2,left,204).equals("IGNORED"),"disconnect clears expected requests");
  for(int i=0;i<5;i++)store.expect("many"+i,205);
  check(store.accept(dir,"many0","a.dsai2",6,hash,0,2,left,205).equals("IGNORED"),"concurrent request count bounded");
  store.clear();store.expect("io",206);Path blocked=Files.createFile(dir.resolve("blocked"));
  check(store.accept(blocked,"io","a.dsai2",6,hash,0,1,body,206).equals("IO"),"disk failure is not success");
  var graph=List.of(new DsLegacyNode(0,"START",1,-1,0),new DsLegacyNode(1,"WAIT",2,-1,20),new DsLegacyNode(2,"FIRE_GUN",-1,-1,0));
  var migrated=DsLegacyMigration.convertNodes(graph,List.of());
  check(migrated.spec!=null&&migrated.spec.airframe.maxSpeedMps==48,"WAIT graph keeps the bomber envelope");
  var waiting=DsLegacyGraph.step(graph,DsSituationSnapshot.cruise(0),false,-1,Long.MIN_VALUE,"");
  check(waiting.action==DsActionKind.GRAPH_WAIT&&waiting.cursor==1,"WAIT does not fire on the first tick");
  var module=new DsModuleInstance("legacy","radaraddon:legacy_graph",1,true,"MAIN",null,40,Map.of("graph",DsLegacyGraph.encode(graph),"frame","WING"),"");
  check(DsModuleCompiler.compile(new DsBrainSpec(a.brain.airframe,"legacy",List.of(module),List.of("legacy"))).ok(),"saved graph executor is enabled");
  var fighter=DsLegacyMigration.convert(List.of(),List.of("flag:dsFox2")).spec;
  var rt=new DsBrainRuntime(DsModuleCompiler.compile(fighter).brain);
  var cruise=rt.tick(DsSituationSnapshot.cruise(1),(proposal,snap)->DsExecutionReceipt.accepted(proposal));
  check(cruise.granted.size()==1&&cruise.granted.get(0).kind==DsActionKind.FLIGHT_MANEUVER&&cruise.granted.get(0).speedMps>0,"missile-only main keeps flying without target");
  var air=new DsTargetRef("minecraft:overworld","AIR","7",2,true,false);
  var contact=new DsSituationSnapshot(2,"minecraft:overworld",null,air,false,false,false,true,true,-1,0,0,0);
  var attack=rt.tick(contact,(proposal,snap)->DsExecutionReceipt.blocked(proposal,"empty rack"));
  check(attack.granted.get(0).resources.contains("LOCOMOTION")&&attack.granted.get(0).speedMps>0,"missile main keeps flight authority when rack is empty");
  reset();DsSpawnQuote.quote(p,a,hull);DsRtbExchange.next="PENDING";DsRtbExchange.result=false;
  check("BLOCKED".equals(DsSpawnQuote.pay(p,1,null,null,a,hull,"pend").code)&&ChequeCurrency.paid==10&&ChequeCurrency.refunded==0,"pending spawn stays charged");
  DsRtbExchange.status="READY";
  DsPaymentService.continueBinds(p.server,1L+DsPaymentTxn.BIND_LIMIT);
  var readyRow=DsPaymentSavedData.get(p.server).book.find("pend");
  check(readyRow!=null&&"SETTLED".equals(readyRow.phase)&&readyRow.price==10&&ChequeCurrency.refunded==0,"READY ledger settles past five minutes; the old always-wait check would leave it STUCK");
  reset();DsSpawnQuote.quote(p,a,hull);DsRtbExchange.next="PENDING";DsRtbExchange.result=false;
  DsSpawnQuote.pay(p,1,null,null,a,hull,"fail");
  DsRtbExchange.status="FAILED";
  DsPaymentService.continueBinds(p.server,1L+DsPaymentTxn.BIND_LIMIT);
  var failRow=DsPaymentSavedData.get(p.server).book.find("fail");
  check(failRow!=null&&"SETTLED".equals(failRow.phase)&&failRow.price==0&&ChequeCurrency.refunded==10,"FAILED ledger refunds online; dropping the check would stick it and keep the coupons");
  reset();DsSpawnQuote.quote(p,a,hull);DsRtbExchange.next="PENDING";DsRtbExchange.result=false;
  DsSpawnQuote.pay(p,1,null,null,a,hull,"gone");
  DsRtbExchange.status="ABSENT";
  DsPaymentService.continueBinds(p.server,1L+DsPaymentTxn.BIND_LIMIT);
  var goneRow=DsPaymentSavedData.get(p.server).book.find("gone");
  check(goneRow!=null&&"SETTLED".equals(goneRow.phase)&&goneRow.price==0&&ChequeCurrency.refunded==10,"ABSENT ledger refunds online the same way");
  reset();
  var off=new DsPaymentRecord("off","00000000-0000-0000-0000-000000000099","SPAWN");
  off.price=10;off.gameTime=0L;
  DsPaymentTxn.markPending(DsPaymentSavedData.get(p.server).book,off);
  DsRtbExchange.status="FAILED";
  DsPaymentService.continueBinds(p.server,DsPaymentTxn.BIND_LIMIT);
  check("BIND_PENDING".equals(DsPaymentSavedData.get(p.server).book.find("off").phase)&&ChequeCurrency.refunded==0,"an offline player is skipped and not refunded");
  System.out.println("PASS "+n+" V2 gap regressions");
 }
}
'''
def main():
 # The harness journals into a fixed tmp folder; a previous run's SETTLED receipts made reruns fail.
 import shutil;shutil.rmtree(Path(tempfile.gettempdir())/'ds-pay-gap',ignore_errors=True)
 with tempfile.TemporaryDirectory(prefix='ds-gap-') as t:
  work=Path(t);files=[]
  for name,body in STUBS.items():
   p=work/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
   p.write_text('package '+name.rsplit('.',1)[0]+';\n'+body,encoding='utf-8');files.append(p)
  p=work/'GapReview.java';p.write_text(HARNESS,encoding='utf-8');files.append(p)
  files.extend((SRC/'deadlystrike/v2').glob('*.java'));files.extend((SRC/'deadlystrike/v2/blocks').glob('*.java'))
  for name in ['DsSpawnQuote.java','DsPaymentService.java','DsPaymentSavedData.java','DsPaymentTxn.java','DsPaymentRecord.java','DsPaymentBook.java','DsPaymentFiles.java','DsSpawnOutcome.java','DsPaymentResume.java']:
   files.append(SRC/'deadlystrike'/name)
  subprocess.run([str(JAVA/'javac.exe'),'-encoding','UTF-8','-d',str(work),*map(str,files)],check=True)
  subprocess.run([str(JAVA/'java.exe'),'-cp',str(work),B+'.deadlystrike.GapReview'],check=True)
if __name__=='__main__':main()
