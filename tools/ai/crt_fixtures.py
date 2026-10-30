"""javac fixture kit for the PL-008 D4 CRT tests (test_console_crt.py).

Compiles REAL client/display painters (SearchPpiPainter, PpiFx, PixelCanvas, PpiText, ...) and the D4 classes next to
explicit Minecraft / radar boundary stubs. NativeImage is an int[] (same ABGR packing as vanilla), so pixel dumps are
the exact bytes the painter would upload. Every `System.currentTimeMillis()` in the REAL display sources is rewritten
to `TestClock.now()` - the same rewrite for the old and the new tree - so two runs paint the same frame.
Nothing here starts Minecraft; results are "stub-harness passes", never "game verified".
"""
import console_fixtures as fx

# feat/pl008-int head this card started from (wall PPI reference for the pixel comparison).
LEGACY_REV = "adb5dfc6"

# REAL sources present before and after D4 (the legacy pixel comparison compiles these from both revisions).
DISPLAY_COMMON = [
    "client/display/PixelCanvas.java", "client/display/PpiFx.java", "client/display/PpiText.java",
    "client/display/PpiTrailStore.java", "client/display/PpiDetail.java", "client/display/PpiHudFlash.java",
    "client/display/OptClientSettings.java", "client/display/SearchPpiPainter.java",
    "RadarBand.java", "sensor/RadarSpan.java", "sensor/ClutterSample.java", "vs2/ShipScanResult.java",
]
# REAL D4 sources (new tree only).
DISPLAY_D4 = [
    "client/display/PpiPalette.java", "client/display/PpiPaintOpts.java", "client/display/CrtPhosphor.java",
    "client/display/CrtView.java", "client/display/CrtOverlay.java", "client/display/AScopeTrace.java",
    "client/display/AScopePainter.java", "client/display/BScopePainter.java", "client/display/DisplayTexturePool.java",
]
CONSOLE_D4 = [
    "client/console/ConsoleVideoKind.java", "client/console/ConsoleVideoRef.java", "client/console/ConsoleVideoSource.java",
    "client/console/ConsoleCoreDisplay.java", "client/console/ConsoleCoreDisplayCache.java",
    "client/console/ConsoleCrtParams.java", "client/console/ConsoleCrtGate.java",
]
# console/ classes ConsoleVideoSource needs (ConsolePart and its pure dependencies).
CONSOLE_PURE = [
    "console/ConsolePanelKind.java", "console/ConsoleFaceFrame.java", "console/ConsoleHit.java",
    "console/ConsolePartPortSpec.java", "console/ConsolePartField.java", "console/ConsoleAct.java",
    "console/ConsolePartType.java", "console/ConsolePartTypes.java", "console/ConsolePart.java", "console/ConsoleAntMsg.java",
    "console/ConsolePanelParts.java",
]
CLOCK = ("System.currentTimeMillis()", "com.yourname.radaraddon.client.display.TestClock.now()")
CLOCKED = set(DISPLAY_COMMON + DISPLAY_D4)

STUBS = {
    "com.yourname.radaraddon.client.display.TestClock":
        "public final class TestClock { public static long t = 1_000_000L; public static long now(){return t;} }",
    "net.minecraft.world.phys.Vec3": '''public class Vec3 { public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double length(){return Math.sqrt(x*x+y*y+z*z);} public double lengthSqr(){return x*x+y*y+z*z;}
 public double distanceTo(Vec3 o){double a=x-o.x,b=y-o.y,c=z-o.z;return Math.sqrt(a*a+b*b+c*c);} public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);} public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);} }''',
    "net.minecraft.util.Mth": '''public final class Mth { public static float sin(float v){return (float)Math.sin(v);}
 public static float clamp(float v,float a,float b){return v<a?a:(v>b?b:v);} public static int clamp(int v,int a,int b){return v<a?a:(v>b?b:v);}
 public static double clamp(double v,double a,double b){return v<a?a:(v>b?b:v);} }''',
    "net.minecraft.world.level.Level": "public class Level { public boolean isClientSide=true; public long getGameTime(){return 0L;} }",
    "net.minecraft.client.renderer.texture.TextureManager": '''public class TextureManager { public int registered, released;
 public void register(net.minecraft.resources.ResourceLocation l,Object t){registered++;} public void release(net.minecraft.resources.ResourceLocation l){released++;} }''',
    "net.minecraft.client.Minecraft": '''public class Minecraft { private static final Minecraft I=new Minecraft();
 public net.minecraft.world.level.Level level=null; public net.minecraft.client.player.LocalPlayer player=null;
 public final net.minecraft.client.renderer.texture.TextureManager tm=new net.minecraft.client.renderer.texture.TextureManager();
 public static Minecraft getInstance(){return I;} public float getFrameTime(){return 0f;}
 public net.minecraft.client.renderer.texture.TextureManager getTextureManager(){return tm;} }''',
    "net.minecraft.client.player.LocalPlayer": "public class LocalPlayer { public float getYRot(){return 0f;} }",
    "com.mojang.blaze3d.platform.NativeImage": '''public class NativeImage { public enum Format { RGBA }
 private final int w,h; private final int[] px;
 public NativeImage(Format f,int w,int h,boolean b){this.w=w;this.h=h;px=new int[w*h];}
 public int getWidth(){return w;} public int getHeight(){return h;}
 public void setPixelRGBA(int x,int y,int v){if(x<0||y<0||x>=w||y>=h)throw new IllegalArgumentException("pixel out of image "+x+","+y+" in "+w+"x"+h);px[y*w+x]=v;}
 public int getPixelRGBA(int x,int y){if(x<0||y<0||x>=w||y>=h)throw new IllegalArgumentException("pixel out of image "+x+","+y);return px[y*w+x];}
 public int[] raw(){return px;} }''',
    "net.minecraft.client.renderer.texture.DynamicTexture": '''public class DynamicTexture { public static int uploads; private final com.mojang.blaze3d.platform.NativeImage img;
 public DynamicTexture(com.mojang.blaze3d.platform.NativeImage i){img=i;} public com.mojang.blaze3d.platform.NativeImage getPixels(){return img;}
 public void upload(){uploads++;} public void close(){} }''',
    "com.mojang.blaze3d.systems.RenderSystem":
        "public final class RenderSystem { public static boolean isOnRenderThread(){return true;} public static void recordRenderCall(Runnable r){r.run();} }",
    "net.minecraft.resources.ResourceLocation": '''public class ResourceLocation { public final String ns,path;
 public ResourceLocation(String ns,String path){for(char c:path.toCharArray())if(!((c>='a'&&c<='z')||(c>='0'&&c<='9')||c=='/'||c=='.'||c=='_'||c=='-'))throw new IllegalArgumentException("Non [a-z0-9/._-] character in path of location: "+ns+":"+path);this.ns=ns;this.path=path;}
 public String toString(){return ns+":"+path;} }''',
    "com.yourname.radaraddon.RadarAddonMod": 'public final class RadarAddonMod { public static final String MOD_ID="radaraddon"; }',
    "com.yourname.radaraddon.client.ShaderPipelineCompat":
        "public final class ShaderPipelineCompat { public static void aroundTextureUpload(Runnable r){r.run();} }",
    "com.yourname.radaraddon.vs2.VS2ReflectionHelper": '''public final class VS2ReflectionHelper { public static boolean isVS2Present(){return false;}
 public static Object getShipManagingPos(Object l,net.minecraft.core.BlockPos p){return null;}
 public static net.minecraft.world.phys.Vec3 getShipForward(Object s){return null;} }''',
    "com.yourname.radaraddon.sensor.SensorMath":
        "public final class SensorMath { public static int clampi(int v,int a,int b){return v<a?a:(v>b?b:v);} }",
    "com.yourname.radaraddon.radar.RadarAntennaMotion": '''import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level;
public final class RadarAntennaMotion {
 public static float heading=Float.NaN, rate=1.2f; public static boolean staring=false;
 static double norm(double a){a%=360.0;if(a>180)a-=360;if(a<-180)a+=360;return a;}
 public static float wrap360(double d){double x=d%360.0;if(x<0)x+=360;return (float)x;}
 public static float spinHeading(long t){return wrap360(t*1.2f);}
 public static float sectorHeading(float c,float h,long t){int p=80;long k=Math.floorMod(t,(long)p);float u=k<40?k/40f:(p-k)/40f;return wrap360(c+(u*2f-1f)*h);}
 public static float liveOrPacket(Level l,BlockPos p,float pkt,float pt){return Float.isNaN(heading)?wrap360(pkt):wrap360(heading);}
 public static float liveInSector(Level l,BlockPos p,float c,float h,float pkt,float pt){float live=Float.isNaN(heading)?Float.NaN:wrap360(heading);if(!Float.isNaN(live)&&Math.abs(norm(live-c))<=h+1.5f)return live;return sectorHeading(wrap360(c),Math.max(1f,h),0L);}
 public static float liveRateDegPerTick(Level l,BlockPos p){return rate;}
 public static boolean isStaring(Level l,BlockPos p){return staring;}
 public static boolean onSweptArc(double b,float from,float to,float pad){float span=(float)norm(to-from);if(Math.abs(span)>=170f)return true;if(Math.abs(span)<0.35f)return Math.abs(norm(b-to))<=pad;float rel=(float)norm(b-from);if(span>0)return rel>=-pad&&rel<=span+pad;return rel<=pad&&rel>=span-pad;}
 public static float trailForRate(float base,float dpt){float dps=Math.abs(dpt)*20f;float extra=Math.max(0f,(dps-24f)*0.4f);return Math.min(170f,Math.max(base,base*0.5f+extra));}
 public static long sweepPeriodMs(float dpt){float dps=Math.max(8f,Math.abs(dpt)*20f);long rev=(long)(360f/dps*1000f);return Math.max(280L,Math.min(3000L,rev));}
 public static float signedTrail(float now,float prev,float t){return norm(now-prev)>=0?Math.abs(t):-Math.abs(t);} }''',
    "com.yourname.radaraddon.radar.SearchEchoQuality": '''import net.minecraft.util.Mth; import net.minecraft.world.phys.Vec3; import com.yourname.radaraddon.vs2.ShipScanResult;
public final class SearchEchoQuality {
 public record Echo(float snr,String tag,boolean beam,boolean seaClutter,boolean mask,boolean maneuver){
  public int alpha(int a,int b){float s=Mth.clamp(snr,0f,1f);return a+Math.round((b-a)*s);}
  public Echo scaled(float m){float k=Mth.clamp(m,0.12f,1f);return new Echo(Mth.clamp(snr*k,0.08f,1f),tag,beam,seaClutter,mask,maneuver);} }
 public static Echo of(Vec3 r,ShipScanResult s,Object level,Object band,int radius,boolean jam,boolean x){return new Echo(0.55f+(float)((s.shipId%5)*0.08),"",false,false,false,false);}
 public static Echo ofSpan(com.yourname.radaraddon.sensor.RadarSpan s){if(s==null)return new Echo(0.2f,"FADE",false,false,false,false);if(s.friend)return new Echo(1f,"",false,false,false,false);float snr=Mth.clamp(s.snr,0.08f,1f);return new Echo(snr,s.clutterMasked?"SEA":(snr<0.46f?"FADE":""),false,s.clutterMasked,s.clutterMasked,false);}
 public static float flicker(Echo q,long now,long id){float s=q==null?0.4f:q.snr();double depth=0.14+0.52*(1.0-Mth.clamp(s,0f,1f));double w=Math.sin(now/(72.0+(1.0-s)*48.0)+(id&1023)*0.017);float lo=s*(1f-(float)depth);float hi=Math.max(s,lo+0.04f);return Mth.clamp((float)(lo+(hi-lo)*(0.5+0.5*w)),0.08f,1f);}
 public static String listType(ShipScanResult s,Echo q){if(s==null)return "UNK";if(s.iffFriend)return "FND";if(q!=null&&q.tag()!=null&&!q.tag().isEmpty())return q.tag();return "MED";} }''',
    "com.yourname.radaraddon.radar.RadarWaveQuality":
        "public final class RadarWaveQuality { public static float txFromKnobs(float h,int a){return 0.9f;} public static float echoMul(float t){return 0.95f;} }",
    "com.yourname.radaraddon.radar.RadarTerrainLos":
        "public final class RadarTerrainLos { public static void forgetAll(){} public static float[] horizon(Object w,Object o,int r,int n){return new float[n];} }",
    "com.yourname.radaraddon.radar.RadarFeedFx":
        "public final class RadarFeedFx { public static int bandArgb(com.yourname.radaraddon.RadarBand b){return 0xFF000000|b.color;} }",
    "com.yourname.radaraddon.sensor.RadarKernel": "public final class RadarKernel { public static float unambRange(float prf){return 150000f/prf;} }",
    "com.yourname.radaraddon.radar.SensorScanOps":
        "public final class SensorScanOps { public static float prfHz(com.yourname.radaraddon.RadarBand b,boolean stt){return 1000f;} }",
    "com.yourname.radaraddon.block.entity.SearchRadarBlockEntity":
        "public class SearchRadarBlockEntity { public enum RadarMode { SCAN, TWS } public static final float TWS_HALF_ANGLE = 75f; }",
    "com.yourname.radaraddon.client.display.SensorDisplayClientInteract":
        "public final class SensorDisplayClientInteract { public static long selectedShipId; }",
    "com.yourname.radaraddon.client.display.PpiModeButtons": "public final class PpiModeButtons { public static final float STRIP_U0 = 0.90f; }",
    "com.yourname.radaraddon.client.display.PpiReplayBuffer": '''import net.minecraft.core.BlockPos; import java.util.*;
public final class PpiReplayBuffer { public static boolean replaying; public static Frame frame;
 public static final class SearchBlip { public final long shipId; public final double relX,relZ; public final int color;
  public SearchBlip(long id,double x,double z,int c){shipId=id;relX=x;relZ=z;color=c;} }
 public static final class Frame { public final long capturedAtMs; public final List<SearchBlip> searchBlips=new ArrayList<>(); public int searchRadius; public Frame(long t){capturedAtMs=t;} }
 public static boolean isReplaying(){return replaying;} public static float getScrubPos(){return 0.5f;}
 public static Frame scrub(BlockPos s,float t){return frame;} public static int scrubIndex(BlockPos s){return 3;} public static int frameCount(BlockPos s){return 8;} }''',
    "com.yourname.radaraddon.client.display.SensorFeedCache": '''import net.minecraft.core.BlockPos; import net.minecraft.world.phys.Vec3; import java.util.*;
import com.yourname.radaraddon.vs2.ShipScanResult; import com.yourname.radaraddon.RadarBand; import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
public final class SensorFeedCache {
 public static final class SearchFeed { public final BlockPos pos; public List<ShipScanResult> results=new ArrayList<>(); public int radius=100;
  public Vec3 radarWorldPos=Vec3.ZERO; public boolean jammed; public boolean powered=true; public boolean warmingUp; public int warmUpTicks; public boolean coolingDown; public int coolDownTicks;
  public RadarBand band=RadarBand.L; public SearchRadarBlockEntity.RadarMode mode=SearchRadarBlockEntity.RadarMode.SCAN; public float scanAngle; public int ownIffCode; public String channelShortName="";
  public boolean feedOk=true; public int aperture=9; public float beamHalfDeg=40f;
  public List<com.yourname.radaraddon.sensor.RadarSpan> spans=List.of(); public List<com.yourname.radaraddon.sensor.ClutterSample> clutter=List.of();
  public boolean budgetExhausted, lookDown, raining, ducting, thunderNoise; public float freqGHz=3.0f; public float feedHpbw=90f; public int apW=1, apH=1; public long generation, updatedAtMs;
  public SearchFeed(BlockPos p){pos=p.immutable();} }
 public static final class TrackingFeed { public long lockedShipId; public boolean echoComplete; }
 public static final Map<BlockPos,SearchFeed> SEARCH=new HashMap<>();
 public static SearchFeed getSearch(BlockPos p){return p==null?null:SEARCH.get(p);} public static TrackingFeed getTracking(BlockPos p){return null;}
 public static long ageMs(long t){return 0L;} }''',
    "com.yourname.radaraddon.display.SensorDisplayMode": '''public enum SensorDisplayMode { SEARCH, SONAR, TRACKING, AIRBORNE, AUTO, SPLIT, THREAT, HELM, PERISCOPE, LASER_POD;
 public String getSerializedName(){return name().toLowerCase();} }''',
    "com.yourname.radaraddon.client.display.SensorDisplayPainters": '''import net.minecraft.core.BlockPos; import com.yourname.radaraddon.display.SensorDisplayMode;
public final class SensorDisplayPainters { public static boolean hudGlass; public static BlockPos displayOverride, secondaryOverride, periscopeOverride; public static SensorDisplayMode activeModeOverride;
 public static void paint(PixelCanvas c,SensorDisplayMode m,BlockPos p){} }''',
    "com.yourname.radaraddon.client.display.ThreatDesktop": "public final class ThreatDesktop { public static boolean isInteracting(net.minecraft.core.BlockPos p){return false;} }",
    "com.yourname.radaraddon.client.display.PeriscopeFeedCapture":
        "public final class PeriscopeFeedCapture { public static boolean hasGpuFeed(net.minecraft.core.BlockPos p){return false;} public static boolean isMirroringPeri(net.minecraft.core.BlockPos p){return false;} }",
}


def tree(rev=None, d4=True, mutations=None):
    """Stubs + REAL display (from `rev`, default worktree). d4=False → only the classes that existed before D4."""
    t = fx.base_tree()
    # console_fixtures 的包层桩（ConsoleActServer 等）引用这里不编的类，去掉
    for k in [k for k in t.files if "/console/" in k or "ExistingBlockEntities" in k]:
        del t.files[k]
    for name, body in STUBS.items():
        t.add(name, body)
    mutations = mutations or {}
    rels = list(DISPLAY_COMMON)
    if d4:
        rels += DISPLAY_D4 + CONSOLE_D4 + CONSOLE_PURE
    for rel in rels:
        muts = list(mutations.get(rel, []))
        if rel in CLOCKED:
            muts.insert(0, CLOCK)
        text = fx.source(rel, rev)
        if text is None:
            raise FileNotFoundError(f"{rel} @ {rev or 'worktree'}")
        for old, new in muts:
            if (old, new) == CLOCK and old not in text:
                continue
            if old not in text:
                raise AssertionError(f"mutation anchor missing in {rel}: {old!r}")
            text = text.replace(old, new) if (old, new) == CLOCK else text.replace(old, new, 1)
        t.files[fx.PKG + rel] = text
    return t
