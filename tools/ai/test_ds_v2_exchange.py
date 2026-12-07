"""Run the production deployment adapter with world/VS boundary fakes and injected failures."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java'
BASE = 'com.yourname.radaraddon'
JAVA = Path(r'C:\Program Files\BellSoft\LibericaJDK-17\bin')
STUBS = {
'net.minecraft.core.BlockPos': """public record BlockPos(int x,int y,int z) {
 public static final BlockPos ZERO=new BlockPos(0,0,0);
 public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
 public BlockPos offset(int a,int b,int c){return new BlockPos(x+a,y+b,z+c);}
 public BlockPos offset(BlockPos p){return offset(p.x,p.y,p.z);}
 public static BlockPos containing(double x,double y,double z){return new BlockPos((int)Math.floor(x),(int)Math.floor(y),(int)Math.floor(z));}
 public long asLong(){return ((long)x & 0x3ffffffL)<<38 | ((long)z & 0x3ffffffL)<<12 | ((long)y & 4095);}
 public static BlockPos of(long p){return new BlockPos((int)(p>>38),(int)(p<<52>>52),(int)(p<<26>>38));}
}""",
'net.minecraft.resources.ResourceLocation': """public record ResourceLocation(String namespace,String path) {
 public String getNamespace(){return namespace;} public String getPath(){return path;}
 public ResourceLocation location(){return this;} public String toString(){return namespace+":"+path;}
}""",
'net.minecraft.core.registries.BuiltInRegistries': """public final class BuiltInRegistries {
 public static final BuiltInRegistries BLOCK=new BuiltInRegistries();
 public net.minecraft.resources.ResourceLocation getKey(Object b){return new net.minecraft.resources.ResourceLocation("radaraddon","bvr_air_brain");}
}""",
'net.minecraft.nbt.CompoundTag': """public class CompoundTag {
 private final java.util.Map<String,String> m=new java.util.HashMap<>();
 public void putString(String k,String v){m.put(k,v);} public String getString(String k){return m.getOrDefault(k,"");}
 public void remove(String k){m.remove(k);} public CompoundTag copy(){var c=new CompoundTag();c.m.putAll(m);return c;}
}""",
'net.minecraft.nbt.NbtAccounter': 'public class NbtAccounter { public NbtAccounter(long n){} }',
'net.minecraft.nbt.NbtIo': """public class NbtIo {
 public static CompoundTag read(java.io.DataInput in,NbtAccounter a){return new CompoundTag();}
}""",
'net.minecraft.world.phys.Vec3': 'public class Vec3 {public final double x,y,z; public Vec3(double a,double b,double c){x=a;y=b;z=c;}}',
'net.minecraft.world.phys.AABB': 'public class AABB {public double getXsize(){return 3;} public double getZsize(){return 3;}}',
'net.minecraft.world.level.block.entity.BlockEntity': 'public class BlockEntity {}',
'net.minecraft.world.level.block.Rotation': 'public enum Rotation {NONE}',
'net.minecraft.world.level.block.state.BlockState': 'public class BlockState {public Object getBlock(){return this;} public boolean isAir(){return !test.World.occupied;}}',
'net.minecraft.world.level.storage.LevelResource': 'public class LevelResource {public static final LevelResource ROOT=new LevelResource();}',
'net.minecraft.server.MinecraftServer': """public class MinecraftServer {
 public java.nio.file.Path getWorldPath(net.minecraft.world.level.storage.LevelResource ignored){return test.World.root;}
}""",
'net.minecraft.server.level.ServerLevel': """public class ServerLevel {
 public String dim="world"; public long time=20;
 public net.minecraft.server.MinecraftServer getServer(){return new net.minecraft.server.MinecraftServer();}
 public long getGameTime(){return time;}
 public net.minecraft.resources.ResourceLocation dimension(){return new net.minecraft.resources.ResourceLocation("test",dim);}
 public boolean isInWorldBounds(net.minecraft.core.BlockPos p){return true;}
 public ServerLevel getWorldBorder(){return this;} public boolean isWithinBounds(net.minecraft.core.BlockPos p){return true;}
 public boolean hasChunkAt(net.minecraft.core.BlockPos p){return true;} public boolean hasChunk(int x,int z){return true;}
 public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return new net.minecraft.world.level.block.state.BlockState();}
}""",
'net.minecraft.server.level.ServerPlayer': """public class ServerPlayer {
 public final ServerLevel level; public boolean creative=true;
 public ServerPlayer(ServerLevel l){level=l;} public boolean isCreative(){return creative;}
 public ServerLevel serverLevel(){return level;} public java.util.UUID getUUID(){return new java.util.UUID(1,2);}
}""",
BASE+'.blueprint.AircraftBlueprint': """public class AircraftBlueprint {
 public java.util.List<BlockEntry> blocks=new java.util.ArrayList<>();
 public java.util.List<Object> companions=new java.util.ArrayList<>();
 public record BlockEntry(int x,int y,int z,net.minecraft.world.level.block.state.BlockState state,net.minecraft.nbt.CompoundTag beTag){}
 public net.minecraft.nbt.CompoundTag save(){return new net.minecraft.nbt.CompoundTag();}
 public static AircraftBlueprint load(net.minecraft.nbt.CompoundTag t){
   var b=new AircraftBlueprint();b.blocks.add(new BlockEntry(1,0,1,new net.minecraft.world.level.block.state.BlockState(),new net.minecraft.nbt.CompoundTag()));
   if(test.World.withCompanions)b.companions.add(new Object());
   return b;
 }
}""",
BASE+'.blueprint.BlueprintBlockNbt': """public class BlueprintBlockNbt {
 public static net.minecraft.core.BlockPos toShipyardPos(Object ship,net.minecraft.core.BlockPos center,net.minecraft.core.BlockPos world){return world.offset(10000,0,10000);}
}""",
BASE+'.shipyard.BlueprintImportScan': """public class BlueprintImportScan {
 public boolean passed=true; public static BlueprintImportScan inspect(com.yourname.radaraddon.blueprint.AircraftBlueprint b){return new BlueprintImportScan();}
 public static com.yourname.radaraddon.blueprint.AircraftBlueprint sanitize(com.yourname.radaraddon.blueprint.AircraftBlueprint b){return b;}
}""",
BASE+'.shipyard.FullShipIO': """public class FullShipIO {
 public static com.yourname.radaraddon.blueprint.AircraftBlueprint snapshotKeepItems(net.minecraft.server.level.ServerLevel l,Object ship,String name){return com.yourname.radaraddon.blueprint.AircraftBlueprint.load(null);}
 public static Object deployKeepItems(net.minecraft.server.level.ServerLevel l,com.yourname.radaraddon.blueprint.AircraftBlueprint b,net.minecraft.core.BlockPos o,net.minecraft.world.level.block.Rotation r){
  test.World.deploys++; if(test.World.returnOld)return 10L;
  test.World.ships.add(11L);
  var e=b.blocks.get(0);test.World.host=o.offset(e.x(),e.y(),e.z()).offset(10000,0,10000);
  test.World.marker=e.beTag().getString("dsDeploy");
  return 11L;
 }
}""",
BASE+'.vs2.VS2ReflectionHelper': """public class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(Object l){return true;}
 public static long getShipId(Object s){return s==null?0:((Number)s).longValue();}
 public static net.minecraft.world.phys.Vec3 getShipPos(Object s){return new net.minecraft.world.phys.Vec3(0,64,0);}
 public static double getShipYawRadians(Object s){return 0;}
 public static net.minecraft.world.phys.AABB getShipAABB(Object s){return new net.minecraft.world.phys.AABB();}
 public static Object getShipById(net.minecraft.server.level.ServerLevel l,long id){return test.World.ships.contains(id)?id:null;}
 public static Object getLoadedShipById(net.minecraft.server.level.ServerLevel l,long id){return getShipById(l,id);}
 public static net.minecraft.server.level.ServerLevel resolveShipyardLevel(Object s,net.minecraft.server.level.ServerLevel l){return l;}
}""",
BASE+'.vs2.VS2ShipOps': """public class VS2ShipOps {
 public static boolean deleteShip(net.minecraft.server.level.ServerLevel l,Object s){
  if(com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.get(11L)==null)throw new AssertionError("delete before binding");
  if(!com.yourname.radaraddon.deadlystrike.v2.DsStagingGate.blocks(11L))throw new AssertionError("new ship escaped before commit");
  if(test.World.failDelete)return false;test.World.deletes++;test.World.ships.remove(((Number)s).longValue());return true;
 }
 public static boolean teleportShipPose(net.minecraft.server.level.ServerLevel l,Object s,net.minecraft.world.phys.Vec3 p,double yaw){return !test.World.failTeleport;}
}""",
BASE+'.deadlystrike.DsConsoleOps': """public class DsConsoleOps {
 public static long shipOf(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return p.equals(test.World.host)?11L:0;}
}""",
BASE+'.deadlystrike.DsWorkbenchAccess': 'public class DsWorkbenchAccess {public static boolean allowed(net.minecraft.server.level.ServerPlayer p,long id){return true;}}',
BASE+'.deadlystrike.DsHooks': 'public class DsHooks {public static void clear(long id){com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.unbind(id);}}',
BASE+'.deadlystrike.DsCompanionGroup': '''public class DsCompanionGroup {
 public static boolean attach(net.minecraft.server.level.ServerLevel level, Object parent, java.util.List extras){return !test.World.failCompanions;}
}''',
BASE+'.world.ExistingBlockEntities': """public class ExistingBlockEntities {
 public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){
  if(!p.equals(test.World.host))return null;
  return new com.yourname.radaraddon.block.entity.BvrAirBrainBlockEntity();
 }
}""",
BASE+'.block.entity.BvrAirBrainBlockEntity': """public class BvrAirBrainBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public String deployMarker(){return test.World.badMarker?"wrong":test.World.marker;}
}""",
BASE+'.block.entity.DsConsoleBlockEntity': 'public class DsConsoleBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public String deployMarker(){return "";}}',
'test.World': """public class World {
 public static java.nio.file.Path root; public static java.util.Set<Long> ships=new java.util.HashSet<>();
 public static net.minecraft.core.BlockPos host=net.minecraft.core.BlockPos.ZERO; public static String marker="";
 public static boolean returnOld,badMarker,failDelete,failTeleport,occupied,withCompanions,failCompanions; public static int deletes,deploys;
 public static net.minecraft.server.level.ServerLevel reset() throws Exception {
  root=java.nio.file.Files.createTempDirectory("ds-exchange-world"); ships.clear();ships.add(10L);
  host=net.minecraft.core.BlockPos.ZERO;marker="";returnOld=badMarker=failDelete=failTeleport=occupied=withCompanions=failCompanions=false;deletes=deploys=0;
  com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.clear();com.yourname.radaraddon.deadlystrike.v2.DsStagingGate.clear();
  com.yourname.radaraddon.deadlystrike.DsRtbExchange.clear();
  var asset=new com.yourname.radaraddon.deadlystrike.v2.DsAiAsset(2,new com.yourname.radaraddon.deadlystrike.v2.DsAssetRef("radaraddon:test",1),"test",com.yourname.radaraddon.deadlystrike.v2.DsBrainSpec.bomber(),java.util.List.of(),"");
  com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.remember(10L,asset);
  return new net.minecraft.server.level.ServerLevel();
 }
}""",
}
HARNESS = r"""
package test;
import com.yourname.radaraddon.deadlystrike.*;
import com.yourname.radaraddon.deadlystrike.v2.*;
import net.minecraft.server.level.*;
import net.minecraft.core.BlockPos;
public class ExchangeHarness {
 static int n;
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);n++;}
 static boolean start(ServerLevel l){return DsRtbExchange.start(l,10,BlockPos.ZERO,10L);}
 public static void main(String[] args)throws Exception {
  var l=World.reset();
  check(start(l),"production adapter finds relocated shipyard host");
  check(World.deletes==1 && !World.ships.contains(10L) && World.ships.contains(11L),"only old ship removed after successful bind");
  check(DsV2Bindings.get(11L)!=null && !DsStagingGate.blocks(11L),"new brain active after durable READY");
  check(start(l)&&World.deploys==1,"completed RTB replays");
  l=World.reset();World.returnOld=true;
  check(!start(l)&&World.deletes==0&&World.ships.contains(10L),"wrong adapter return never deletes source");
  l=World.reset();World.badMarker=true;
  check(!start(l)&&World.deletes==0&&DsStagingGate.blocks(11L),"bad marker preserves old and quarantines new");
  DsStagingGate.clear();DsRtbExchange.clear();DsRtbExchange.prepare(l);
  check(DsStagingGate.blocks(11L),"failed claim is still quarantined after restart");
  l=World.reset();World.occupied=true;
  check(!start(l)&&World.deploys==0,"occupied staging footprint is never overwritten");
  l=World.reset();World.failDelete=true;
  check(!start(l)&&World.ships.contains(10L)&&DsStagingGate.blocks(11L),"failed delete does not release clone");
  var other=new ServerLevel();other.dim="other";World.failDelete=false;DsRtbExchange.resume(other);
  check(World.deletes==0,"other dimension cannot resume this transaction");
  DsV2Bindings.clear();DsStagingGate.clear();DsRtbExchange.clear();
  check(!DsRtbExchange.hostReady(l,World.host,World.marker),"pending marked host cannot activate on load");
  DsRtbExchange.resume(l);
  check(World.deploys==1&&World.deletes==1&&DsV2Bindings.get(11L)!=null,"resume binds persisted brain without old in-memory asset");
  check(DsRtbExchange.hostReady(l,World.host,World.marker),"ready host may activate");
  l=World.reset();World.failTeleport=true;
  check(!start(l)&&World.ships.contains(11L)&&DsStagingGate.blocks(11L),"pose failure keeps bound new hull quarantined");
  World.failTeleport=false;DsRtbExchange.resume(l);
  check(World.deploys==1&&!DsStagingGate.blocks(11L),"pose retry does not generate another ship");
  l=World.reset();var player=new ServerPlayer(l);player.creative=false;
  check(!DsRtbExchange.spawnStored(player,10,BlockPos.ZERO,10L,new byte[]{1},DsV2Bindings.asset(10),"request")&&World.deploys==0,"survival cannot bypass payment");
  var raw=new java.io.ByteArrayOutputStream();try(var gz=new java.util.zip.GZIPOutputStream(raw)){gz.write(1);}
  byte[] hull=raw.toByteArray();var a=DsV2Bindings.asset(10);
  var full=new DsAiAsset(2,a.ref,"full",a.brain,java.util.List.of(),"","FULL",DsBlueprintService.sha(hull));
  player.creative=true;
  check("ABSENT".equals(DsRtbExchange.spawnStatus(player,10,full,"request")),"payment status before side effect");
  check(DsRtbExchange.spawnStored(player,10,BlockPos.ZERO,10L,hull,full,"request"),"creative exact spawn");
  check("READY".equals(DsRtbExchange.spawnStatus(player,10,full,"request")),"payment replay sees durable completed result");
  check(World.deletes==0&&World.ships.contains(10L),"ordinary spawn keeps source");
  l.time++;
  check(DsRtbExchange.spawnStored(player,10,BlockPos.ZERO,10L,hull,full,"request")&&World.deploys==1,"network replay across ticks spawns once");
  var changed=new DsAiAsset(2,a.ref,"changed",a.brain,java.util.List.of(),"","FULL",DsBlueprintService.sha(hull));
  check("CONFLICT".equals(DsRtbExchange.spawnStatus(player,10,changed,"request")),"payment request binds exact asset");
  check(!DsRtbExchange.spawnStored(player,10,BlockPos.ZERO,10L,hull,changed,"request")&&World.deploys==1,"request payload collision rejected");
  var ledger=new DsDeploymentLedger(World.root.resolve("ds-deploy-v2").resolve(DsAssetCodec.hash(l.dimension().location().toString())+".txt"));
  check(ledger.findOldShip(10L)==null,"ordinary spawn does not mask future RTB");
  l=World.reset();player=new ServerPlayer(l);World.withCompanions=true;World.failCompanions=true;
  raw=new java.io.ByteArrayOutputStream();try(var gz=new java.util.zip.GZIPOutputStream(raw)){gz.write(1);}
  hull=raw.toByteArray();a=DsV2Bindings.asset(10);
  full=new DsAiAsset(2,a.ref,"group",a.brain,java.util.List.of(),"","FULL",DsBlueprintService.sha(hull));
  check(!DsRtbExchange.spawnStored(player,10,BlockPos.ZERO,10L,hull,full,"group")&&World.ships.contains(10L)&&World.deletes==0&&World.deploys==1,"failed companion group keeps the source");
  check("PENDING".equals(DsRtbExchange.spawnStatus(player,10,full,"group")),"companion failure stays pending");
  l.time+=20;DsRtbExchange.resume(l);
  check(World.deploys==1,"companion failure is not deployed again");
  System.out.println("PASS "+n+" production ds exchange");
 }
}
"""

def main():
    work=Path(tempfile.mkdtemp(prefix='ds-exchange-'))
    files=[]
    for name,body in {**STUBS,'test.ExchangeHarness':HARNESS}.items():
        p=work/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
        content=body if name=='test.ExchangeHarness' else 'package '+name.rsplit('.',1)[0]+';\n'+body
        p.write_text(content,encoding='utf-8');files.append(p)
    files.extend((SRC/'com/yourname/radaraddon/deadlystrike/v2').glob('*.java'))
    files.extend((SRC/'com/yourname/radaraddon/deadlystrike/v2'/'blocks').glob('*.java'))
    files.append(SRC/'com/yourname/radaraddon/ai/acm/maneuver/FighterCombatEnvelope.java')
    files.append(SRC/'com/yourname/radaraddon/deadlystrike/DsRtbExchange.java')
    subprocess.run([str(JAVA/'javac.exe'),'-encoding','UTF-8','-d',str(work),*map(str,files)],check=True)
    subprocess.run([str(JAVA/'java.exe'),'-cp',str(work),'test.ExchangeHarness'],check=True)

if __name__=='__main__':main()
