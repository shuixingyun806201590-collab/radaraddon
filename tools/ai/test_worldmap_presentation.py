"""Production map projection, painter and physical-display raster; Minecraft/GPU are bounded fixtures."""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
BASE = "com/yourname/radaraddon/client/worldmap/"


def tree():
    files = {}
    for name in ("WorldMapCoords", "WorldMapView", "WorldMapPainter", "WorldMapRaster", "WorldMapPresentation"):
        files[BASE + name + ".java"] = (ROOT / "src/main/java" / BASE / (name + ".java")).read_text(encoding="utf-8-sig")
    def add(name, body):
        pkg, _, cls = name.rpartition(".")
        files[name.replace(".", "/") + ".java"] = "package " + pkg + ";\n" + body
    add("net.minecraft.util.Mth", "public class Mth { public static int floor(double v){return (int)Math.floor(v);} public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));} }")
    add("net.minecraft.world.phys.Vec3", "public class Vec3 { public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;} }")
    add("net.minecraft.resources.ResourceLocation", "public record ResourceLocation(int lod,int tx,int tz){}")
    add("com.mojang.blaze3d.systems.RenderSystem", "public class RenderSystem {public static void setShaderColor(float a,float b,float c,float d){} public static void enableBlend(){} public static void defaultBlendFunc(){} }")
    add("com.yourname.radaraddon.client.worldmap.WorldMapTile", r'''public class WorldMapTile {
 public final int lod,tx,tz;public final int[] colors=new int[65536];public int reads;public boolean fail;
 public WorldMapTile(int l,int x,int z,int color){lod=l;tx=x;tz=z;java.util.Arrays.fill(colors,color);}
 public boolean hasContent(){return true;}public int displayColor(int i){reads++;return colors[i];}
 public net.minecraft.resources.ResourceLocation ensureGpu(){if(fail)throw new IllegalStateException("GPU fixture");return new net.minecraft.resources.ResourceLocation(lod,tx,tz);}
}''')
    add("com.yourname.radaraddon.client.worldmap.WorldMapEngine", r'''public class WorldMapEngine {
 public static final WorldMapEngine INSTANCE=new WorldMapEngine();public final java.util.Map<Long,WorldMapTile> data=new java.util.HashMap<>();public int probes;public long version;
 public WorldMapTile peekResident(int l,int x,int z){probes++;return data.get(WorldMapCoords.key(l,x,z));}
 public long revision(){return version;}public int heightAt(int x,int z){return 64;}
 public void put(WorldMapTile tile){data.put(WorldMapCoords.key(tile.lod,tile.tx,tile.tz),tile);version++;}
 public void reset(){data.clear();probes=0;version++;}
}''')
    add("net.minecraft.client.gui.GuiGraphics", r'''public class GuiGraphics {
 public int depth=1,pixel=0;public int targetX=64,targetY=64;public final java.util.List<Integer> order=new java.util.ArrayList<>();public int fills;
 public void enableScissor(int a,int b,int c,int d){depth++;}public void disableScissor(){depth--;}
 public void fill(int a,int b,int c,int d,int color){fills++;if((color>>>24)==255&&targetX>=a&&targetX<c&&targetY>=b&&targetY<d)pixel=color;}
 public void blit(net.minecraft.resources.ResourceLocation id,int x,int y,int w,int h,float u,float v,int tw,int th,int sw,int sh){
  order.add(id.lod());if(targetX<x||targetX>=x+w||targetY<y||targetY>=y+h)return;
  var t=com.yourname.radaraddon.client.worldmap.WorldMapEngine.INSTANCE.data.get(com.yourname.radaraddon.client.worldmap.WorldMapCoords.key(id.lod(),id.tx(),id.tz()));
  int px=(targetX-x)*256/w,py=(targetY-y)*256/h;int color=t.displayColor(py*256+px);if((color>>>24)!=0)pixel=color;
 }
}''')
    files["MapPresentationHarness.java"] = HARNESS
    return files


HARNESS = r'''
import com.yourname.radaraddon.client.worldmap.*;
import net.minecraft.client.gui.GuiGraphics;
public class MapPresentationHarness {
 static int checks;
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
 static void near(double a,double b,String why){check(Math.abs(a-b)<1e-7,why+": "+a+" != "+b);}
 public static void main(String[] args){
  var v=new WorldMapView();v.center(-350.25,-812.75);v.pxPerBlock=.37;
  float[] xy=new float[2];v.worldToScreenF(-300,-750,20,30,800,500,xy);
  var hit=v.screenToWorld(xy[0],xy[1],20,30,800,500);
  check(Math.abs(hit.x+300)<.001&&Math.abs(hit.z+750)<.001,"negative-coordinate round trip");
  check(hit.y==64,"legacy GPS hit height fallback retained");
  var before=v.screenToWorld(277,188,20,30,800,500);v.zoomAt(277,188,20,30,800,500,1.25);
  var after=v.screenToWorld(277,188,20,30,800,500);near(before.x,after.x,"cursor anchored x");near(before.z,after.z,"cursor anchored z");
  v.panPixels(10,-8);near(v.camX,after.x-(277-(20+400))/v.pxPerBlock-10/v.pxPerBlock,"pan x");
  check(v.screenToWorld(820,188,20,30,800,500)==null,"right edge exclusive");
  check(v.screenToWorld(Double.NaN,188,20,30,800,500)==null,"invalid cursor rejected");
  v.center(Double.NaN,0);check(v.valid(),"bad center cannot poison camera");
  double scale=v.pxPerBlock;v.zoomAt(300,200,0,0,800,500,Double.NaN);near(scale,v.pxPerBlock,"bad zoom ignored");
  v.pxPerBlock=0;check(!v.valid()&&v.screenToWorld(1,1,0,0,100,100)==null,"zero scale rejected");
  for(double zoom:new double[]{.008,.01,.025,.1,.5,1,4,8}){
   v.pxPerBlock=zoom;int lod=v.chooseLod(3840,2160);double size=WorldMapCoords.span(lod)*zoom;
   check((Math.ceil(3840/size)+1)*(Math.ceil(2160/size)+1)<=48||lod==WorldMapCoords.MAX_LOD,"large viewport LOD bounded");
   double meters=WorldMapPresentation.rulerMeters(zoom,112);check(meters>0&&meters*zoom<=112.00001,"ruler fits at "+zoom);
  }
  check(WorldMapPresentation.elevation(64,false,0).equals("地高未知"),"unknown is never displayed as 64");
  check(WorldMapPresentation.elevation(80,true,2).contains("预测"),"predicted height identified");
  check(WorldMapPresentation.elevation(80,true,4).contains("实测"),"observed height identified");
  check(WorldMapCoords.pixel(-1,3)==255&&WorldMapCoords.tile(-1,3)==-1,"negative LOD pixel uses floor division");
  var e=WorldMapEngine.INSTANCE;e.reset();v.center(64,64);v.pxPerBlock=1;
  var coarse=new WorldMapTile(1,0,0,0xFF225577);var fine=new WorldMapTile(0,0,0,0);e.put(coarse);e.put(fine);
  var g=new GuiGraphics();WorldMapPainter.draw(g,0,0,128,128,v);
  check(g.depth==1,"painter preserves caller scissor");check(g.pixel==0xFF225577,"fine unknown preserves coarse map");
  check(g.order.size()==2&&g.order.get(0)==1&&g.order.get(1)==0,"coarse drawn before fine");
  check(e.probes<=96,"normal viewport tile probes bounded");
  fine.colors[64*256+64]=0xFF77AA44;g=new GuiGraphics();WorldMapPainter.draw(g,0,0,128,128,v);
  check(g.pixel==0xFF77AA44,"known fine pixel overlays parent");
  fine.fail=true;g=new GuiGraphics();try{WorldMapPainter.draw(g,0,0,128,128,v);throw new AssertionError("expected fixture failure");}catch(IllegalStateException expected){}
  check(g.depth==1,"exception also preserves caller scissor");fine.fail=false;
  e.probes=0;g=new GuiGraphics();v.pxPerBlock=.008;WorldMapPainter.draw(g,0,0,100000,100000,v);
  check(e.probes<=96,"oversized viewport hard tile limit");check(g.fills<=193,"oversized viewport hard grid limit");
  e.reset();v.center(32,48);v.pxPerBlock=.1;var l3=new WorldMapTile(3,0,0,0);l3.colors[6*256+4]=0xFF123456;e.put(l3);
  WorldMapRaster raster=new WorldMapRaster();raster.prepare(v,1,1);
  check(raster.pixel(0,0)==0xFF123456,"physical display uses LOD 3 pixel coordinates");
  int probes=e.probes,reads=l3.reads;raster.prepare(v,1,1);check(e.probes==probes&&l3.reads==reads,"unchanged view avoids sampling");
  l3.colors[6*256+4]=0xFFABCDEF;e.version++;raster.prepare(v,1,1);
  check(raster.pixel(0,0)==0xFFABCDEF,"stationary display refreshes after terrain publication");
  e.reset();raster.prepare(v,1,1);check(raster.pixel(0,0)==WorldMapRaster.UNKNOWN_COLOR,"world reset clears former terrain");
  e.probes=0;raster.prepare(v,100000,100000);check(e.probes<=96,"CPU raster bounded resident probes");
  check(raster.pixel(-1,0)==WorldMapRaster.UNKNOWN_COLOR,"raster outside remains unknown");
  System.out.println("PASS map presentation "+checks+" assertions (production View/Painter/Raster; graphics/world are fixtures)");
 }
}
'''


def run(files):
    with tempfile.TemporaryDirectory(prefix="map-presentation-") as directory:
        root = Path(directory)
        for name, content in files.items():
            path = root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
        sources = [str(p) for p in root.rglob("*.java")]
        build = subprocess.run([shutil.which("javac"), "-encoding", "UTF-8", "-d", str(root / "classes"), *sources], capture_output=True, text=True, encoding="utf-8", errors="replace")
        if build.returncode:
            raise AssertionError(build.stderr)
        return subprocess.run([shutil.which("java"), "-cp", str(root / "classes"), "MapPresentationHarness"], capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=30)


if __name__ == "__main__":
    result = run(tree())
    print(result.stdout, result.stderr)
    assert result.returncode == 0
    for old, new, label in [("&& nextRevision == revision", "", "terrain revision"), ("WorldMapCoords.pixel(wx, lod)", "WorldMapCoords.pixel(wx, 0)", "LOD sampling")]:
        files = tree()
        key = BASE + "WorldMapRaster.java"
        assert old in files[key]
        files[key] = files[key].replace(old, new)
        result = run(files)
        assert result.returncode != 0, label
        print("PASS counterexample rejects removed " + label + ": " + result.stderr.splitlines()[0])
