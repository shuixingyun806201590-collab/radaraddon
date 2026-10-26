"""Run the production public-atlas client bridge with connection/transport doubles."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import test_gps_seed_preview as seed

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java"


def tree():
    files = {k: v for k, v in seed.STUBS.items() if k.startswith(("net/minecraft/client/", "net/minecraft/resources/", "net/minecraft/network/", "net/minecraft/server/"))
             or k in {"net/minecraftforge/network/NetworkEvent.java", "com/yourname/radaraddon/network/SafeClientDispatch.java"}}
    files["com/yourname/radaraddon/gps/GpsMapNetwork.java"] = r'''package com.yourname.radaraddon.gps;
public class GpsMapNetwork { public static boolean fail;public static final java.util.List<GpsAtlasRequestPacket> sent=new java.util.ArrayList<>();
 public static boolean present(net.minecraft.network.Connection c){return c!=null&&c.present;}
 public static void send(GpsAtlasRequestPacket packet){if(fail)throw new IllegalStateException("disconnect");sent.add(packet);}
}'''
    files["com/yourname/radaraddon/gps/GpsAtlasService.java"] = "package com.yourname.radaraddon.gps;public class GpsAtlasService{public static void request(net.minecraft.server.level.ServerPlayer player,GpsAtlasRequestPacket packet){}}"
    for name in ("GpsAtlasRequestPacket", "GpsAtlasResponsePacket", "GpsAtlasRules", "GpsMapRules", "GpsMapTileKey", "GpsTileData"):
        key = "com/yourname/radaraddon/gps/" + name + ".java"
        files[key] = (SRC / key).read_text(encoding="utf-8-sig")
    for name in ("WorldMapSharedAtlas", "GpsAtlasSample", "WorldMapAtlasPending", "WorldMapAtlasCache"):
        key = "com/yourname/radaraddon/client/worldmap/" + name + ".java"
        files[key] = (SRC / key).read_text(encoding="utf-8-sig")
    files["SharedClientProbe.java"] = JAVA
    return files


JAVA = r'''
package com.yourname.radaraddon.client.worldmap;
import com.yourname.radaraddon.gps.*;import net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.*;import java.util.*;
public class SharedClientProbe {
 static int checks;
 static void ok(boolean result,String why){if(!result)throw new AssertionError(why);checks++;}
 static Object field(String name)throws Exception{var f=WorldMapSharedAtlas.class.getDeclaredField(name);f.setAccessible(true);return f.get(null);}
 static void set(String name,Object value)throws Exception{var f=WorldMapSharedAtlas.class.getDeclaredField(name);f.setAccessible(true);f.set(null,value);}
 @SuppressWarnings("unchecked") static Map<GpsMapTileKey,WorldMapAtlasPending> pending()throws Exception{return (Map<GpsMapTileKey,WorldMapAtlasPending>)field("PENDING");}
 @SuppressWarnings("unchecked") static Map<GpsMapTileKey,WorldMapAtlasCache> cache()throws Exception{return (Map<GpsMapTileKey,WorldMapAtlasCache>)field("CACHE");}
 static GpsAtlasRequestPacket sent(){return GpsMapNetwork.sent.get(GpsMapNetwork.sent.size()-1);}
 static int ready()throws Exception{return ((ArrayDeque<?>)field("READY")).size();}
 static int drain(){int n=0;while(WorldMapSharedAtlas.poll()!=null)n++;return n;}
 static GpsMapTileKey key(GpsAtlasRequestPacket p){return new GpsMapTileKey(p.x(),p.z(),p.step());}
 static GpsAtlasResponsePacket reply(GpsAtlasRequestPacket request,String dimension,byte status,long revision,boolean known){
  int n=status==GpsMapRules.OK?GpsAtlasRules.SAMPLES:0;int[] c=new int[n];short[] h=new short[n];byte[] q=new byte[n];
  Arrays.fill(c,known?0xff337744:0);Arrays.fill(h,known?(short)80:Short.MIN_VALUE);Arrays.fill(q,known?(byte)4:0);
  return new GpsAtlasResponsePacket(request.session(),dimension,request.x(),request.z(),request.step(),status,revision,c,h,q);
 }
 static void reset(Minecraft mc,ClientLevel level){WorldMapSharedAtlas.onLogout();mc.level=level;mc.connection=new ClientPacketListener();GpsMapNetwork.sent.clear();GpsMapNetwork.fail=false;}
 public static void main(String[] args)throws Exception{
  var mc=Minecraft.getInstance();var level=new ClientLevel();reset(mc,level);
  ok(WorldMapSharedAtlas.request(mc,level,-1,-1,1),"new patch queued");var first=sent();ok(first.x()==-32&&first.z()==-32,"negative patch alignment");
  ok(first.knownRevision()==0,"first request has no claimed revision");
  int calls=GpsMapNetwork.sent.size();ok(WorldMapSharedAtlas.request(mc,level,-1,-1,1)&&GpsMapNetwork.sent.size()==calls,"same pending patch deduplicates");
  WorldMapSharedAtlas.accept(reply(first,"minecraft:the_nether",GpsMapRules.OK,11,true));ok(ready()==0&&pending().size()==1,"wrong dimension cannot consume pending request");
  var wrong=new GpsAtlasRequestPacket(first.session()+1,first.x(),first.z(),first.step(),0);
  WorldMapSharedAtlas.accept(reply(wrong,"minecraft:overworld",GpsMapRules.OK,11,true));ok(ready()==0&&pending().size()==1,"unrequested token rejected");
  WorldMapSharedAtlas.accept(reply(first,"minecraft:overworld",GpsMapRules.OK,11,true));
  ok(ready()==1024&&pending().isEmpty(),"32x32 full public patch received");var sample=WorldMapSharedAtlas.poll();
  ok(sample.wx()==-32&&sample.wz()==-32&&sample.quality()==4&&sample.y()==80,"server observed sample correctly addressed");
  ok(drain()==1023,"bounded queue yields every observed cell once");
  WorldMapSharedAtlas.accept(reply(first,"minecraft:overworld",GpsMapRules.OK,11,true));ok(ready()==0,"duplicate delivery ignored");
  ok(WorldMapSharedAtlas.request(mc,level,-1,-1,1)&&ready()==0&&GpsMapNetwork.sent.size()==calls,"fresh cache replay debounce");
  var cached=cache().get(key(first));cached.queuedAt-=2_000_000_000L;
  ok(WorldMapSharedAtlas.request(mc,level,-1,-1,1)&&ready()==1024&&GpsMapNetwork.sent.size()==calls,"fresh full cache repopulates evicted engine tiles without network");drain();
  cached.checkedAt-=6_000_000_000L;cached.queuedAt-=2_000_000_000L;
  ok(WorldMapSharedAtlas.request(mc,level,-1,-1,1),"expired patch rechecks revision");var second=sent();
  ok(second.session()!=first.session()&&second.knownRevision()==11,"retry has unique token plus known revision");
  WorldMapSharedAtlas.accept(reply(first,"minecraft:overworld",GpsMapRules.OK,3,true));ok(ready()==0&&pending().size()==1,"late old same-key response cannot overwrite newer request");
  WorldMapSharedAtlas.accept(reply(second,"minecraft:overworld",GpsAtlasRules.UNCHANGED,11,false));
  ok(ready()==1024&&pending().isEmpty(),"unchanged revision replays full retained patch");drain();
  cached=cache().get(key(first));cached.checkedAt-=6_000_000_000L;WorldMapSharedAtlas.request(mc,level,-1,-1,1);
  WorldMapSharedAtlas.accept(reply(sent(),"minecraft:overworld",GpsMapRules.OK,12,true));ok(cache().get(key(first)).revision==12,"building changes replace old cached revision");drain();
  reset(mc,level);WorldMapSharedAtlas.request(mc,level,0,0,1);first=sent();
  WorldMapSharedAtlas.accept(reply(first,"minecraft:overworld",GpsAtlasRules.UNCHANGED,14,false));ok(cache().isEmpty()&&ready()==0,"unsolicited unchanged cannot invent cache");
  ok(WorldMapSharedAtlas.request(mc,level,0,0,1)&&sent().knownRevision()==0,"unknown unchanged retries full patch");
  reset(mc,level);for(int i=0;i<4;i++)ok(WorldMapSharedAtlas.request(mc,level,i*32,0,1),"pending slot "+i);
  ok(!WorldMapSharedAtlas.request(mc,level,128,0,1)&&pending().size()==4,"pending cap four");
  var old=sent();pending().replaceAll((k,v)->new WorldMapAtlasPending(v.token(),System.nanoTime()-16_000_000_000L,v.knownRevision()));
  WorldMapSharedAtlas.tick(mc,level);ok(pending().isEmpty()&&WorldMapSharedAtlas.status().contains("超时"),"timeout frees slots");
  WorldMapSharedAtlas.accept(reply(old,"minecraft:overworld",GpsMapRules.OK,1,true));ok(ready()==0,"timed out reply dropped");
  set("cooldownUntil",0L);WorldMapSharedAtlas.request(mc,level,old.x(),old.z(),1);ok(sent().session()!=old.session(),"same-key timeout retry changes token");
  WorldMapSharedAtlas.accept(reply(old,"minecraft:overworld",GpsMapRules.OK,1,true));ok(pending().size()==1&&ready()==0,"old retry token cannot steal replacement");
  first=sent();mc.connection=new ClientPacketListener();WorldMapSharedAtlas.accept(reply(first,"minecraft:overworld",GpsMapRules.OK,1,true));
  ok(WorldMapSharedAtlas.poll()==null&&pending().isEmpty()&&cache().isEmpty(),"same-level new server connection revokes pending and cached data");
  reset(mc,level);WorldMapSharedAtlas.request(mc,level,0,0,1);first=sent();WorldMapSharedAtlas.accept(reply(first,"minecraft:overworld",GpsMapRules.OK,1,true));
  mc.level=new ClientLevel();ok(WorldMapSharedAtlas.poll()==null&&ready()==0&&cache().isEmpty(),"world switch removes already queued old samples");
  reset(mc,level);WorldMapSharedAtlas.request(mc,level,0,0,1);first=sent();level.dim="minecraft:the_nether";
  WorldMapSharedAtlas.accept(reply(first,"minecraft:overworld",GpsMapRules.OK,1,true));ok(WorldMapSharedAtlas.poll()==null,"dimension mutation rejects old response even on same object");level.dim="minecraft:overworld";
  reset(mc,level);mc.connection.connection.present=false;WorldMapSharedAtlas.tick(mc,level);
  ok(WorldMapSharedAtlas.unavailable()&&GpsMapNetwork.sent.isEmpty(),"absent server channel enables idle legacy mapping without opening a map");
  ok(!WorldMapSharedAtlas.request(mc,level,0,0,1)&&WorldMapSharedAtlas.unavailable(),"optional unsupported channel explicit");
  reset(mc,level);GpsMapNetwork.fail=true;ok(!WorldMapSharedAtlas.request(mc,level,0,0,1)&&pending().isEmpty(),"send failure releases pending slot");
  reset(mc,level);for(int i=0;i<8;i++){ok(WorldMapSharedAtlas.request(mc,level,i*32,0,1),"queue patch "+i);WorldMapSharedAtlas.accept(reply(sent(),"minecraft:overworld",GpsMapRules.OK,i+1,true));}
  ok(ready()==8192&&!WorldMapSharedAtlas.request(mc,level,256,0,1),"ready cap eight patches applies backpressure");drain();
  reset(mc,level);for(int i=0;i<7;i++){WorldMapSharedAtlas.request(mc,level,i*32,0,1);WorldMapSharedAtlas.accept(reply(sent(),"minecraft:overworld",GpsMapRules.OK,i+1,true));}
  var late=new ArrayList<GpsAtlasRequestPacket>();for(int i=7;i<11;i++){WorldMapSharedAtlas.request(mc,level,i*32,0,1);late.add(sent());}
  for(var request:late)WorldMapSharedAtlas.accept(reply(request,"minecraft:overworld",GpsMapRules.OK,99,true));
  ok(ready()==8192&&cache().size()==11,"late replies cannot overflow ready and their complete payload remains cached");drain();
  ok(WorldMapSharedAtlas.request(mc,level,320,0,1)&&ready()==1024,"queue-blocked patch replays after engine catches up");drain();
  reset(mc,level);for(int i=0;i<260;i++){WorldMapSharedAtlas.request(mc,level,i*32,0,1);WorldMapSharedAtlas.accept(reply(sent(),"minecraft:overworld",GpsMapRules.OK,i+1,false));}
  ok(cache().size()==256&&ready()==0,"full-patch cache bounded and unexplored pixels never emitted");
  ok(WorldMapSharedAtlas.status().contains("尚未探索"),"unknown public region is explicit");
  WorldMapSharedAtlas.onLogout();ok(cache().isEmpty()&&pending().isEmpty()&&ready()==0&&!WorldMapSharedAtlas.unavailable(),"logout clears connection-scoped state");
  System.out.println("PASS shared atlas client "+checks+" checks (production bridge and packets; transport/Minecraft doubles)");
 }
}
'''


def run(files):
    with tempfile.TemporaryDirectory(prefix="gps-shared-client-") as directory:
        root = Path(directory)
        for name, content in files.items():
            path = root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
        sources = [str(path) for path in root.rglob("*.java")]
        build = subprocess.run([shutil.which("javac"), "-encoding", "UTF-8", "-d", str(root / "classes"), *sources], capture_output=True, text=True, encoding="utf-8", errors="replace")
        if build.returncode:
            raise AssertionError(build.stderr)
        return subprocess.run([shutil.which("java"), "-Xmx256m", "-cp", str(root / "classes"), "com.yourname.radaraddon.client.worldmap.SharedClientProbe"], capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=30)


if __name__ == "__main__":
    result = run(tree())
    print(result.stdout, result.stderr)
    assert result.returncode == 0
    files = tree()
    key = "com/yourname/radaraddon/client/worldmap/WorldMapSharedAtlas.java"
    files[key] = files[key].replace(" || pending.token() != reply.session()", "")
    result = run(files)
    assert result.returncode != 0, "request token guard must be necessary"
    print("PASS counterexample rejects missing request token check: " + result.stderr.splitlines()[0])
