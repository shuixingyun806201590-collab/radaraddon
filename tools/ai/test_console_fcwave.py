#!/usr/bin/env python3
"""PL-008 FC-3 wave simulation: REAL client/display/FcSignalModel + FcScopePainter in the CRT stub harness.

  A  beam pattern: main lobe cos^2 (-3 dB at HPBW/2, first null at 2x), sidelobes <= SIDELOBE, nothing past SIDELOBE_SPAN.
  B  amplitude follows the kernel SNR only (monotonic, 0 for no SNR); raster sums lobes; clutter band sits at 0 deg elevation.
  C  A-scope trace: main bang, echo spike at its range only when the beam points at it, clutter cells along the pointing azimuth.
  D  noise floor: calm < rain < jam; burn-through halves the jam floor; noise deterministic per frame/pixel.
  E  painter: echoes come from the console core's search feed (spans/results) + FCR queue, one per ship; the jammed
     scope is noisier than the clean one; LOW detail still paints; standby texts.
--mutate: each source mutation must make the harness fail.  --preview DIR: FC scope PNGs (az-el clean / jammed / green, range clean / jammed).
Stub harness only ("替身通过"); nothing here starts Minecraft.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import console_fixtures as fx  # noqa: E402
import crt_fixtures as cf  # noqa: E402
from test_console_crt import run_with_args  # noqa: E402

EXTRA_REAL = ["client/display/FcSignalModel.java", "client/display/FcScopePainter.java"]

STUBS = {
    "com.yourname.radaraddon.client.display.SensorFeedCache": cf.STUBS["com.yourname.radaraddon.client.display.SensorFeedCache"].replace(
        " public static final class TrackingFeed { public long lockedShipId; public boolean echoComplete; }",
        " public static final class TrackingFeed { public long lockedShipId; public boolean echoComplete, powered=true, warmingUp, jamHint, burnThrough;"
        " public float lockRelX, lockRelY, lockRelZ, trackQuality; public double distance; public List<com.yourname.radaraddon.network.FcrSaContact> queueContacts=new ArrayList<>();"
        " public RadarBand band=RadarBand.X; public float freqGHz=9.5f; public int apW=3, apH=3; public long generation; }"),
    "com.yourname.radaraddon.network.FcrSaContact":
        "public final class FcrSaContact { public final long id; public final float relX, relY, relZ;"
        " public FcrSaContact(long id,float x,float y,float z){this.id=id;relX=x;relY=y;relZ=z;} }",
    "com.yourname.radaraddon.radar.RadarAperture":
        "public final class RadarAperture { public static float halfDeg(com.yourname.radaraddon.RadarBand b,double a,float lam,boolean spill){"
        "float raw=(float)(40.0*(lam/0.10)/Math.sqrt(Math.max(1,a)/9.0))*0.75f;return Math.max(6f,Math.min(75f,raw));} }",
    "com.yourname.radaraddon.client.console.ConsoleFcDisplayCache":
        "public final class ConsoleFcDisplayCache { public record FcDisplay(net.minecraft.core.BlockPos fcr, boolean manual, boolean inGate, float az, float el, float gateM) {} }",
}

HARNESS = r'''
import com.yourname.radaraddon.client.display.*; import com.yourname.radaraddon.client.console.ConsoleFcDisplayCache;
import com.yourname.radaraddon.sensor.*; import com.yourname.radaraddon.vs2.ShipScanResult; import com.yourname.radaraddon.network.FcrSaContact;
import net.minecraft.core.BlockPos; import net.minecraft.world.phys.Vec3; import java.util.*; import java.awt.image.BufferedImage; import javax.imageio.ImageIO; import java.io.File;
public class FcWave {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static RadarSpan span(long id,double ox,double oy,double oz,double az,double el,double r,float snr){double a=Math.toRadians(az),e=Math.toRadians(el);
  double x=ox+Math.cos(a)*Math.cos(e)*r,y=oy+Math.sin(e)*r,z=oz+Math.sin(a)*Math.cos(e)*r;
  return new RadarSpan(id,(float)az-1,(float)az+1,(float)r-20,(float)r+20,snr*100,snr,x,y,z,0,0,0,10,5,10,500,"T",false,true,false);}
 static SensorFeedCache.SearchFeed scene(boolean jam){SensorFeedCache.SearchFeed f=new SensorFeedCache.SearchFeed(new BlockPos(0,64,0));
  f.radius=6000;f.radarWorldPos=new Vec3(0,64,0);f.jammed=jam;
  f.spans=new ArrayList<>(List.of(span(1,0,64,0,100,8,2400,6f),span(2,0,64,0,92,3,3600,1.5f),span(3,0,64,0,250,10,2000,8f)));
  f.results=new ArrayList<>(List.of(new ShipScanResult(1,new Vec3(0,0,0),Vec3.ZERO,1,1,1,1,1,1,null,false),new ShipScanResult(9,new Vec3(Math.cos(Math.toRadians(112))*1500,90,Math.sin(Math.toRadians(112))*1500),Vec3.ZERO,1,1,1,1,1,1500,null,false)));
  List<ClutterSample> cl=new ArrayList<>();for(int a=0;a<48;a++)for(int r=0;r<5;r++)cl.add(new ClutterSample(a,r,(a*37+r*91)%200+40));f.clutter=cl;return f;}
 static void png(PixelCanvas c,String path,int scale)throws Exception{BufferedImage im=new BufferedImage(c.width*scale,c.height*scale,BufferedImage.TYPE_INT_RGB);
  for(int y=0;y<c.height*scale;y++)for(int x=0;x<c.width*scale;x++)im.setRGB(x,y,c.get(x/scale,y/scale)&0xFFFFFF);ImageIO.write(im,"png",new File(path));}
 static long lit(PixelCanvas c){long s=0;for(int y=0;y<c.height;y++)for(int x=0;x<c.width;x++){int p=c.get(x,y);s+=((p>>16)&255)+((p>>8)&255)+(p&255);}return s;}
 public static void main(String[] a)throws Exception{
  // ---- A beam
  float h=3f;req(Math.abs(FcSignalModel.beam(0,h)-1f)<1e-6&&Math.abs(FcSignalModel.beam(h,h)-0.5f)<1e-4,"main lobe: 1 on axis, -3 dB at HPBW/2");
  req(FcSignalModel.beam(2*h,h)<1e-4,"first null at 2x half");
  float sl=0;for(double o=2*h;o<FcSignalModel.SIDELOBE_SPAN*h;o+=0.05)sl=Math.max(sl,FcSignalModel.beam(o,h));req(sl>0.01f&&sl<=FcSignalModel.SIDELOBE+1e-6,"sidelobes present, <= SIDELOBE: "+sl);
  req(FcSignalModel.beam(FcSignalModel.SIDELOBE_SPAN*h+0.1,h)==0f&&FcSignalModel.beam(-h,h)==FcSignalModel.beam(h,h),"no far lobes; symmetric");
  boolean mono=true;for(double o=0;o+0.1<2*h-1e-6;o+=0.1)mono&=FcSignalModel.beam(o,h)>=FcSignalModel.beam(o+0.1,h)-1e-6;req(mono,"main lobe monotonic");
  req(Math.abs(FcSignalModel.beam2(359,0,h)-FcSignalModel.beam2(-1,0,h))<1e-6,"azimuth wraps");
  // ---- B amplitude / raster
  req(FcSignalModel.amplitude(0)==0f&&FcSignalModel.amplitude(Float.NaN)==0f&&FcSignalModel.amplitude(4)==0.5f&&FcSignalModel.amplitude(8)>FcSignalModel.amplitude(4),"amplitude = snr/(snr+4), only from SNR");
  List<FcSignalModel.Echo> one=List.of(new FcSignalModel.Echo(100,10,2000,8f));
  float on=FcSignalModel.raster(one,null,100,10,h),off=FcSignalModel.raster(one,null,100+2*h,10,h),side=FcSignalModel.raster(one,null,100+3*h,10,h);
  req(Math.abs(on-FcSignalModel.amplitude(8))<1e-5&&off<1e-3&&side>0f&&side<on*0.1f,"raster: peak on target, null, then a weak sidelobe");
  List<FcSignalModel.Echo> two=List.of(new FcSignalModel.Echo(100,10,2000,4f),new FcSignalModel.Echo(101,10,2100,4f));
  req(FcSignalModel.raster(two,null,100.5,10,h)>FcSignalModel.raster(List.of(two.get(0)),null,100.5,10,h),"lobes add up");
  float[] cba=new float[48];cba[FcSignalModel.azBin(100,48)]=1f;
  req(FcSignalModel.raster(List.of(),cba,100,0,h)>0.35f&&FcSignalModel.raster(List.of(),cba,100,30,h)==0f&&FcSignalModel.raster(List.of(),cba,100,20,h)<0.05f,"clutter band at 0 deg elevation");
  float[] byAz=FcSignalModel.clutterByAz(List.of(new ClutterSample(5,1,255),new ClutterSample(5,20,100),new ClutterSample(6,23,200)),2400,1000);
  req(byAz[5]==1f&&byAz[6]==0f,"clutter beyond the scope range ignored: "+byAz[6]);
  // ---- C trace
  float[] tr=FcSignalModel.trace(one,null,1,100,10,h,4000,400);int peak=20;for(int i=20;i<400;i++)if(tr[i]>tr[peak])peak=i;
  req(tr[0]>0.9f,"main bang at 0 m");req(Math.abs(peak-200)<=4&&tr[peak]>0.5f,"echo spike at 2000/4000 m: "+peak);
  float[] miss=FcSignalModel.trace(one,null,1,100+2*h,10,h,4000,400);req(miss[200]<0.01f,"beam pointed away: no spike");req(FcSignalModel.trace(one,null,1,100,10+2*h,h,4000,400)[200]<0.01f,"beam above the target: no spike");
  float[] ct=FcSignalModel.trace(List.of(),List.of(new ClutterSample(FcSignalModel.azBin(100,48),2,255)),2400,100,0,h,2400,240);
  req(ct[25]>0.25f&&ct[200]<0.01f,"clutter cell along the pointing azimuth, at its range");
  float[] ctHigh=FcSignalModel.trace(List.of(),List.of(new ClutterSample(FcSignalModel.azBin(100,48),2,255)),2400,100,25,h,2400,240);req(ctHigh[25]<0.01f,"pointing up: clutter gone");
  // ---- D noise
  float calm=FcSignalModel.noiseFloor(false,false,false,false),rain=FcSignalModel.noiseFloor(false,false,true,false),jam=FcSignalModel.noiseFloor(true,false,false,false),bt=FcSignalModel.noiseFloor(true,true,false,false);
  req(calm<rain&&rain<jam&&Math.abs(bt-jam*0.5f)<1e-6&&bt>calm,"noise floor calm < rain < jam, burn-through halves the jam");
  req(FcSignalModel.noise(7,3,4)==FcSignalModel.noise(7,3,4)&&FcSignalModel.noise(7,3,4)!=FcSignalModel.noise(8,3,4),"deterministic per frame");
  double mean=0;for(int i=0;i<4000;i++)mean+=FcSignalModel.noise(1,i,i*3);mean/=4000;req(mean>0.25&&mean<0.42,"noise mean ~1/3: "+mean);
  // ---- E painter
  SensorFeedCache.SearchFeed sf=scene(false);SensorFeedCache.TrackingFeed tf=new SensorFeedCache.TrackingFeed();
  tf.queueContacts.add(new FcrSaContact(1,0,0,0));tf.queueContacts.add(new FcrSaContact(77,(float)(Math.cos(Math.toRadians(104))*1800),300,(float)(Math.sin(Math.toRadians(104))*1800)));
  List<FcSignalModel.Echo> ec=FcScopePainter.echoes(tf,sf);req(ec.size()==5,"3 spans + 1 extra result + 1 FCR-only contact, one per ship: "+ec.size());
  req(Math.abs(ec.get(0).az()-100)<1e-3&&Math.abs(ec.get(0).el()-8)<1e-3&&Math.abs(ec.get(0).range()-2400)<1e-3&&ec.get(0).snr()==64f,"span echo keeps kernel az/el/range; SNR = linear peak power (clamped 64), not the 0..1 normalised snr: "+ec.get(0).snr());
  {SensorFeedCache.TrackingFeed tl=new SensorFeedCache.TrackingFeed();long sid=((RadarSpan)sf.spans.get(0)).shipId;tl.lockedShipId=sid;tl.trackQuality=0.8f;
   tl.lockRelX=(float)(Math.cos(Math.toRadians(100))*2400);tl.lockRelZ=(float)(Math.sin(Math.toRadians(100))*2400);tl.lockRelY=0;tl.distance=2400;
   List<FcSignalModel.Echo> el=FcScopePainter.echoes(tl,sf);
   req(el.get(0).snr()>=12f&&Math.abs(el.get(0).az()-100)<1e-3&&el.size()==4,
    "locked ship also in the search spans: the FCR's own strong echo wins (10-31 black FC scope), still one echo per ship");}
  req(FcScopePainter.beamHalf(tf)>=1.5f&&FcScopePainter.beamHalf(tf)<=6f,"beam half from aperture, clamped");
  ConsoleFcDisplayCache.FcDisplay d=new ConsoleFcDisplayCache.FcDisplay(new BlockPos(1,64,1),true,true,100f,8f,2400f);
  CrtView v=new CrtView(PpiPalette.AMBER,Float.NaN,0.74f,false,true,CrtPhosphor.level(0.8f));
  PixelCanvas clean=new PixelCanvas(256,192),jamc=new PixelCanvas(256,192),noFeed=new PixelCanvas(256,192),low=new PixelCanvas(256,192),green=new PixelCanvas(256,192);
  PpiDetail.set(PpiDetail.HIGH);FcScopePainter.paint(clean,tf,sf,d,v,5000);
  SensorFeedCache.TrackingFeed tj=new SensorFeedCache.TrackingFeed();tj.queueContacts=tf.queueContacts;tj.jamHint=true;FcScopePainter.paint(jamc,tj,scene(true),d,v,5000);
  FcScopePainter.paint(noFeed,tf,null,d,v,5000);
  req(lit(jamc)>lit(clean)*1.15,"jammed scope visibly noisier: "+lit(jamc)+" vs "+lit(clean));
  req(lit(clean)>lit(noFeed),"core search feed adds echoes/clutter over FCR-only");
  PpiDetail.set(PpiDetail.LOW);FcScopePainter.paint(low,tf,sf,d,v,5000);req(lit(low)>lit(noFeed)/2,"LOW detail still paints");PpiDetail.set(PpiDetail.HIGH);
  SensorFeedCache.TrackingFeed tOff=new SensorFeedCache.TrackingFeed();tOff.powered=false;PixelCanvas oc=new PixelCanvas(128,96);FcScopePainter.paint(oc,tOff,sf,d,v,5000);
  FcScopePainter.paint(oc,tf,sf,null,v,5000);
  FcScopePainter.paint(green,tf,sf,new ConsoleFcDisplayCache.FcDisplay(new BlockPos(1,64,1),true,false,96f,4f,3600f),new CrtView(PpiPalette.CRT_GREEN,Float.NaN,0.74f,false,true,CrtPhosphor.level(0.8f)),5000);
  // split screens: range scope on the A-scope frame
  PixelCanvas rc=new PixelCanvas(256,128),rj=new PixelCanvas(256,128),rn=new PixelCanvas(256,128);
  FcScopePainter.paintRange(rc,tf,sf,d,v,5000);FcScopePainter.paintRange(rj,tj,scene(true),d,v,5000);FcScopePainter.paintRange(rn,tf,null,d,v,5000);
  req(lit(rj)>lit(rc),"jammed range trace noisier: "+lit(rj)+" vs "+lit(rc));
  req(lit(rc)>lit(rn),"range trace gains core-feed echoes: "+lit(rc)+" vs "+lit(rn));
  {double rmax=FcScopePainter.rangeScale(tf,sf,d);int m=Math.max(3,128/16),pw=256-2*m;int ex=m+(int)Math.round(2400/rmax*(pw-1));
   long sOn=0,sOff=0;for(int y=0;y<128;y++){sOn+=rc.get(ex,y)&0xFF00;sOff+=rc.get(ex+30,y)&0xFF00;}req(sOn>sOff,"echo spike column at 2400 m brighter than empty range: "+sOn+" vs "+sOff);}
  {PixelCanvas sc=new PixelCanvas(256,192);FcScopePainter.paint(sc,tf,sf,d,v,5000);long bottom=0;for(int x=20;x<236;x++)bottom+=sc.get(x,170)&0xFF00;
   PixelCanvas blank=new PixelCanvas(256,192);FcScopePainter.paint(blank,tf,null,new ConsoleFcDisplayCache.FcDisplay(new BlockPos(1,64,1),true,false,100f,40f,2400f),v,5000);
   req(bottom>0,"az-el screen uses the full height (no strip)");}
  {PixelCanvas zc=new PixelCanvas(512,384);PpiText.setZoom(2);FcScopePainter.paint(zc,tf,sf,d,v,5000);PpiText.setZoom(1);
   req(lit(zc)>3*lit(clean),"close tier: 4x the pixels, same picture (lit "+lit(zc)+" vs "+lit(clean)+")");}
  if(a.length>0){CrtPhosphor ph=PpiPalette.AMBER.phosphor;ph.finish(clean,v.level(),PpiDetail.HIGH);ph.finish(jamc,v.level(),PpiDetail.HIGH);PpiPalette.CRT_GREEN.phosphor.finish(green,v.level(),PpiDetail.HIGH);
   png(clean,a[0]+"/fc3_scope_clean.png",3);png(jamc,a[0]+"/fc3_scope_jammed.png",3);png(green,a[0]+"/fc3_scope_green.png",3);
   PixelCanvas zc=new PixelCanvas(512,384),zr=new PixelCanvas(512,192);PpiText.setZoom(2);FcScopePainter.paint(zc,tf,sf,d,v,5000);FcScopePainter.paintRange(zr,tf,sf,d,v,5000);PpiText.setZoom(1);
   ph.finish(zc,v.level(),PpiDetail.HIGH);ph.finish(zr,v.level(),PpiDetail.HIGH);png(zc,a[0]+"/fc3_scope_close.png",1);png(zr,a[0]+"/fc3_range_close.png",1);
   ph.finish(rc,v.level(),PpiDetail.HIGH);ph.finish(rj,v.level(),PpiDetail.HIGH);png(rc,a[0]+"/fc3_range_clean.png",3);png(rj,a[0]+"/fc3_range_jammed.png",3);System.out.println("previews -> "+a[0]);}
  System.out.println("FCWAVE OK "+n+" checks");
 }
}
'''

MUTATIONS = {
    "no -3 dB main lobe": ("client/display/FcSignalModel.java", "double c = Math.cos(Math.PI * u / 4.0);", "double c = Math.cos(Math.PI * u / 2.0);"),
    "no sidelobes": ("client/display/FcSignalModel.java", "return (float) (SIDELOBE * s * s / (u - 1.0));", "return 0f;"),
    "max instead of sum": ("client/display/FcSignalModel.java", "if (g > 0f) s += amplitude(e.snr()) * g;", "if (g > 0f) s = Math.max(s, amplitude(e.snr()) * g);"),
    "clutter at all elevations": ("client/display/FcSignalModel.java", "s += clutterByAz[bin] * CLUTTER_GAIN * beam(el - CLUTTER_EL, half);", "s += clutterByAz[bin] * CLUTTER_GAIN;"),
    "trace ignores elevation": ("client/display/FcSignalModel.java", "float a = amplitude(e.snr()) * beam2(az - e.az(), el - e.el(), half);", "float a = amplitude(e.snr()) * beam(norm(az - e.az()), half);"),
    "jam floor ignored": ("client/display/FcSignalModel.java", "if (jammed) k = Math.max(k, burnThrough ? NOISE_JAM * 0.5f : NOISE_JAM);", ""),
    "search feed dropped": ("client/display/FcScopePainter.java", "if (sf != null && sf.radarWorldPos != null) {", "if (false) {"),
    "range screen drops feed": ("client/display/FcScopePainter.java", "float[] amp = FcSignalModel.trace(echoes, sf == null ? null : sf.clutter, sf == null ? 1 : sf.radius, gAz, gEl, half, rangeMax, pw);", "float[] amp = new float[pw];"),
    "duplicate ships": ("client/display/FcScopePainter.java", "if (r == null || r.center == null || !seen.add(r.shipId)) continue;", "if (r == null || r.center == null) continue;"),
}


def tree(mutations=None):
    t = cf.tree()
    for name, body in STUBS.items():
        t.add(name, body)
    mutations = mutations or {}
    for rel in EXTRA_REAL:
        t.real(rel, None, mutations.get(rel))
    t.add("FcWave", HARNESS)
    return t


def main():
    if "--mutate" in sys.argv:
        killed = 0
        for label, (rel, old, new) in MUTATIONS.items():
            ok, out = run_with_args(tree({rel: (old, new)}), "FcWave", [])
            killed += not ok
            tail = [ln for ln in out.strip().splitlines() if "AssertionError" in ln or "COMPILE" in ln][:1]
            print(f"  mutation {label}: {'KILLED' if not ok else 'SURVIVED'} {' '.join(tail)[:150]}")
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    args = []
    if "--preview" in sys.argv:
        dest = Path(sys.argv[sys.argv.index("--preview") + 1]).resolve()
        dest.mkdir(parents=True, exist_ok=True)
        args = [str(dest)]
    ok, out = run_with_args(tree(), "FcWave", args)
    print(out.strip()[-3000:])
    if not ok:
        sys.exit(1)
    print("PASS fc wave (beam/amplitude/raster/clutter/trace/noise/painter; live Minecraft NOT_RUN)")


if __name__ == "__main__":
    main()
