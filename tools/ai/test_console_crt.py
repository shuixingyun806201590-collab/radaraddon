"""PL-008 D4: CRT display parts (TK-007 §6) + the "old wall PPI pixels unchanged" guarantee.

1. LEGACY PIXELS: the wall/GUI search PPI (SearchPpiPainter + PpiFx + PixelCanvas, old 3-arg API) is painted for 19
   scenarios (sizes 256-640, LOD HIGH/MED/LOW, SCAN/TWS, jammed/look-down, 5 standby states, GUI narrow, replay,
   staring/fast antenna, RF flash, sea clutter, raw canvas ops) from the REAL sources at feat/pl008-int (adb5dfc6) and
   from the worktree; every scenario's pixel dump must be byte-identical.
2. CRT CHECKS: PpiPalette (GREEN = extracted literals, AMBER = A2 α), CrtPhosphor curve + finish (peak cap, scanlines,
   glass, monochrome), amber PPI (no green left, MTI hides clutter, IFF off), A/B-scope geometry and persistence,
   "no video", V-port stub, display-param fallback table (wired > core > neutral), gate (96 / back / off-view 16 /
   LOD 3 tiers / texture sizes), DisplayTexturePool CRT pool (sharing, repaint rules, budget, LRU cap, rect canvas).
3. --preview DIR: writes PNGs (PPI / A / B amber, no-video, CRT green, wall green) and prints per-paint timings.
--old: D4 classes absent at adb5dfc6 → CRT checks must fail.  --mutate: every listed mutation must be KILLED.
Nothing starts Minecraft: "stub-harness passes", not "game verified".
"""
import os
import sys
import tempfile
from pathlib import Path

import console_fixtures as fx
import crt_fixtures as cf

SCENE = r'''
import com.yourname.radaraddon.client.display.*; import com.yourname.radaraddon.vs2.ShipScanResult; import com.yourname.radaraddon.sensor.*;
import com.yourname.radaraddon.radar.RadarAntennaMotion; import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import net.minecraft.core.BlockPos; import net.minecraft.world.phys.Vec3; import java.util.*;
public class Scene {
 static ShipScanResult ship(long id,double dx,double dz,double vx,double vz,double vol,double dim,boolean fr){
  Vec3 o=new Vec3(100,64,100);return new ShipScanResult(id,new Vec3(o.x+dx,70,o.z+dz),new Vec3(vx,0,vz),dim,dim/3,dim/2,vol,dim,Math.hypot(dx,dz),null,fr);}
 static double az(double dx,double dz){double a=Math.toDegrees(Math.atan2(dz,dx));return a<0?a+360:a;}
 static RadarSpan span(long id,double dx,double dz,float w,float depth,float snr,boolean pass,boolean sea,boolean fr){
  float a=(float)az(dx,dz);float r=(float)Math.hypot(dx,dz);
  return new RadarSpan(id,a-w,a+w,r-depth,r+depth,snr*100f,snr,100+dx,70,100+dz,0,0,0,10,5,10,500,"T",fr,pass,sea);}
 /** 回波 + 杂波都在的标准场景（量程 3000） */
 static SensorFeedCache.SearchFeed rich(BlockPos p,boolean tws){
  SensorFeedCache.SearchFeed f=new SensorFeedCache.SearchFeed(p);
  f.radius=3000;f.radarWorldPos=new Vec3(100,64,100);f.band=com.yourname.radaraddon.RadarBand.S;f.freqGHz=3.0f;f.feedHpbw=12f;f.beamHalfDeg=8f;
  f.mode=tws?SearchRadarBlockEntity.RadarMode.TWS:SearchRadarBlockEntity.RadarMode.SCAN;f.scanAngle=300f;f.generation=7;
  f.results=new ArrayList<>(List.of(ship(1,800,300,2,1,40,12,false),ship(2,-1200,-900,0,-1,60,20,true),ship(3,200,-2200,-1,0,900,90,false),
   ship(4,-500,1500,1,1,200,40,false),ship(5,1800,1800,-2,0,90,30,false),ship(6,5000,0,0,0,50,20,false)));
  f.spans=new ArrayList<>(List.of(span(3,200,-2200,3f,40f,0.8f,true,false,false),span(4,-500,1500,1f,15f,0.3f,false,true,false),span(2,-1200,-900,2f,20f,1f,true,false,true)));
  List<ClutterSample> cl=new ArrayList<>();for(int i=0;i<40;i++)cl.add(new ClutterSample((i*7)%48,(i*5)%6,40+(i*37)%200));
  f.clutter=cl;return f;}
}
'''

LEGACY = r'''
import com.yourname.radaraddon.client.display.*; import com.yourname.radaraddon.radar.RadarAntennaMotion; import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import net.minecraft.core.BlockPos; import java.io.*; import java.util.*;
public class LegacyPixels {
 static String out; static int n;
 static void dump(String name,PixelCanvas c)throws IOException{c.upload();int[] px=c.texture().getPixels().raw(); // the bytes the GPU gets (painted into the heap buffer, synced at upload)
  try(DataOutputStream d=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(out+"/"+name+".bin")))){for(int v:px)d.writeInt(v);}n++;}
 static void run(String name,int size,PpiDetail lod,SensorFeedCache.SearchFeed f,BlockPos key,int frames)throws IOException{
  PixelCanvas c=new PixelCanvas(size);
  for(int i=0;i<frames;i++){TestClock.t=2_000_000L+n*10_000L+i*110L;RadarAntennaMotion.heading=20f+i*35f;PpiDetail.set(lod);SearchPpiPainter.paint(c,f,key);}
  dump(name,c);}
 public static void main(String[] a)throws Exception{
  out=a[0];SensorDisplayClientInteract.selectedShipId=5;
  BlockPos src=new BlockPos(10,64,-20);
  run("scan512_high",512,PpiDetail.HIGH,Scene.rich(src,false),new BlockPos(1,2,3),3);
  run("scan384_med",384,PpiDetail.MED,Scene.rich(src,false),new BlockPos(1,2,4),3);
  run("scan256_low",256,PpiDetail.LOW,Scene.rich(src,false),new BlockPos(1,2,5),3);
  run("scan640_high",640,PpiDetail.HIGH,Scene.rich(src,false),new BlockPos(1,2,6),2);
  run("tws512",512,PpiDetail.HIGH,Scene.rich(src,true),new BlockPos(1,2,7),3);
  SensorFeedCache.SearchFeed j=Scene.rich(src,false);j.jammed=true;j.lookDown=true;j.raining=true;run("jam_lookdown",512,PpiDetail.HIGH,j,new BlockPos(1,2,8),2);
  run("standby_null",256,PpiDetail.HIGH,null,new BlockPos(1,2,9),1);
  SensorFeedCache.SearchFeed s=Scene.rich(src,false);s.powered=false;run("standby_off",256,PpiDetail.HIGH,s,new BlockPos(1,2,10),1);
  s=Scene.rich(src,false);s.warmingUp=true;run("standby_warm",256,PpiDetail.MED,s,new BlockPos(1,2,11),1);
  s=Scene.rich(src,false);s.coolingDown=true;run("standby_cool",256,PpiDetail.LOW,s,new BlockPos(1,2,12),1);
  s=Scene.rich(src,false);s.feedOk=false;run("standby_nofeed",384,PpiDetail.HIGH,s,new BlockPos(1,2,13),1);
  PpiDetail.pushGui();SearchPpiPainter.setGuiNarrow(true,45);run("gui_narrow",512,PpiDetail.HIGH,Scene.rich(src,false),new BlockPos(1,2,14),3);SearchPpiPainter.clearGuiNarrow();PpiDetail.pop();
  PpiReplayBuffer.replaying=true;PpiReplayBuffer.frame=new PpiReplayBuffer.Frame(5);PpiReplayBuffer.frame.searchRadius=2500;
  for(int i=0;i<6;i++)PpiReplayBuffer.frame.searchBlips.add(new PpiReplayBuffer.SearchBlip(i,-900+i*400,700-i*250,0xFF00FF00+i*0x110000));
  run("replay",384,PpiDetail.HIGH,Scene.rich(src,false),new BlockPos(1,2,15),2);PpiReplayBuffer.replaying=false;
  RadarAntennaMotion.rate=6f;run("fast_spin",384,PpiDetail.HIGH,Scene.rich(src,false),new BlockPos(1,2,16),3);
  RadarAntennaMotion.staring=true;run("staring",384,PpiDetail.HIGH,Scene.rich(src,false),new BlockPos(1,2,17),2);RadarAntennaMotion.staring=false;RadarAntennaMotion.rate=1.2f;
  SensorFeedCache.SearchFeed rf=Scene.rich(src,false);PixelCanvas c=new PixelCanvas(384);BlockPos k=new BlockPos(1,2,18);
  TestClock.t=3_000_000L;PpiDetail.set(PpiDetail.HIGH);SearchPpiPainter.paint(c,rf,k);rf.freqGHz=5.6f;rf.band=com.yourname.radaraddon.RadarBand.C;TestClock.t+=120;SearchPpiPainter.paint(c,rf,k);dump("rf_flash",c);
  SensorFeedCache.SearchFeed sea=Scene.rich(src,false);sea.clutter=List.of();run("sea_clutter",256,PpiDetail.HIGH,sea,new BlockPos(1,2,19),2);
  // 画布原语（含越界），矩形支持改的是边界判断
  PixelCanvas o=new PixelCanvas(200);o.clear(0xFF102030);o.fill(-20,-5,60,40,0xFF3CFF6A);o.fill(150,150,260,230,0x80FF0000);
  o.set(-1,5,0xFFFFFFFF);o.set(199,199,0xFFFFFFFF);o.set(200,10,0xFFFFFFFF);o.blend(5,5,0x80FFFFFF);o.blend(205,5,0x80FFFFFF);
  o.blendLine(-30,-30,230,190,0x993CFF9A);o.line(190,-10,-10,210,0xFFFFEE66);o.softDisk(195,100,30,0x66FF00FF);o.softDisk(5,195,25,0xCC00F4FF);
  o.hLine(-5,250,199,0xFF123456);o.hLine(0,10,200,0xFF654321);o.vLine(0,-10,300,0xFFABCDEF);o.vLine(200,0,10,0xFFABCDEF);
  o.circle(100,100,120,0xFF00FF00);o.filledCircle(190,10,30,0xFF0000FF);PixelCanvas sm=new PixelCanvas(64);sm.clear(0xFFAA5500);sm.fill(10,10,30,30,0xFF00AAFF);
  o.blitFrom(sm,170,-20);o.blitScaled(sm,-10,150,90,70);dump("canvas_ops",o);
  PixelCanvas fx=new PixelCanvas(160);fx.clear(0xFF000000);PpiFx.drawBezel(fx,8,140,0xFF3CFF6A);PpiFx.drawSweepFan(fx,80,80,60,30,90,0xFF3CFF6A);PpiFx.drawSweepFan(fx,80,80,60,200,-60,0xFFFFAA00);dump("ppifx_direct",fx);
  System.out.println("DUMPED "+n);
 }
}
'''

CHECKS = r'''
import com.yourname.radaraddon.client.display.*; import com.yourname.radaraddon.client.console.*; import com.yourname.radaraddon.console.*;
import com.yourname.radaraddon.radar.RadarAntennaMotion; import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity; import com.yourname.radaraddon.sensor.*;
import net.minecraft.core.BlockPos; import net.minecraft.nbt.CompoundTag; import java.util.*; import java.util.function.Function;
public class CrtChecks {
 static int n; static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static boolean near(double a,double b,double e){return Math.abs(a-b)<=e;}
 static int R(int p){return (p>>16)&255;} static int G(int p){return (p>>8)&255;} static int B(int p){return p&255;}
 static int lum(int p){return Math.max(R(p),Math.max(G(p),B(p)));}
 static int diff(PixelCanvas a,PixelCanvas b){int d=0;for(int y=0;y<a.height;y++)for(int x=0;x<a.width;x++)if(a.get(x,y)!=b.get(x,y))d++;return d;}
 static Function<String,Float> none=p->null;
 public static void main(String[] args){
  BlockPos src=new BlockPos(10,64,-20);
  // ---- PpiPalette: GREEN = 抽取前字面量；AMBER = A2 α
  PpiPalette g=PpiPalette.GREEN;
  req(g.bg==0xFF030A08&&g.diskEdge==0xFF061610&&g.disk==0xFF081C14&&g.diskCore==0xFF0C2820&&g.grid==0xFF1A4A32&&g.accent==0xFF3CFF6A
   &&g.text==0xFFC8FFE0&&g.muted==0xFF4A8870&&g.warn==0xFFFF6644,"GREEN = old C_* constants");
  req(g.ringRgb==0x3CFF9A&&g.shipHeading==0xFF6688AA&&g.friend==0xFF00F4FF&&g.twsAccent==0xFF66FFCC&&g.select==0xFFFFEE66&&g.gateRgb==0x66FFAA
   &&g.stubRgb==0xAAFFEE&&g.tagTitle==0xFFE8FFEE&&g.tagBg==0xCC020805&&g.lookDownClutterRgb==0x9A8866&&g.terrainShadow==0x2A1A1408
   &&g.prfRing==0x883CFFFF&&g.prfText==0xFF88EEFF&&g.hudBgRgb==0x04100A&&g.bezelOuter==0xFF010604&&g.bezelMid==0xFF06140E&&g.bezelInner==0xFF0A1C14,"GREEN = old inline literals");
  req(g.phosphor==null&&g.bandSweep&&g.shipColors&&g.trailMs==2500L,"GREEN keeps legacy drawing");
  CrtPhosphor am=PpiPalette.AMBER.phosphor;
  req(am!=null&&am.phosphorRgb==0xFFA826&&am.bgRgb==0x0E0B07&&am.a==0.35f&&am.tau1==0.08f&&am.tau2==1.6f&&am.tailMax==0.55f&&am.peak==0.85f
   &&am.scanline==0.12f&&am.glass==0.06f&&am.bloom==1,"AMBER = A2 alpha set");
  req(PpiPalette.AMBER.bg==0xFF0E0B07&&PpiPalette.AMBER.accent==0xFFFFA826&&!PpiPalette.AMBER.bandSweep&&!PpiPalette.AMBER.shipColors,"AMBER bg/accent/monochrome");
  CrtPhosphor gp=PpiPalette.CRT_GREEN.phosphor;
  req(gp.phosphorRgb==0x5CE87A&&gp.bgRgb==0x060B07&&gp.tau2==am.tau2&&gp.tailMax==am.tailMax,"CRT green alternative keeps alpha curve");
  req(PpiPaintOpts.LEGACY.palette()==g&&PpiPaintOpts.LEGACY.clutter()&&PpiPaintOpts.LEGACY.iffMarks(),"LEGACY opts");
  // ---- 余辉曲线
  req(near(am.persist(0),1,1e-6),"I(0)=1");
  float prev=2f;for(int i=0;i<=200;i++){float v=am.persist(i*0.05);req(v<prev,"I monotone at "+i);prev=v;}
  req(near(am.ageAt(0.10),2.99,0.05),"to 10% ~2.99 s: "+am.ageAt(0.10));
  req(near(am.ageAt(0.02),5.57,0.08),"to 2% ~5.57 s: "+am.ageAt(0.02));
  req(am.tailAlpha(0)==140&&am.tailAlpha(1.0)<am.tailAlpha(0.2),"tailAlpha = 255*tailMax*I");
  req(near(CrtPhosphor.level(0),0.4,1e-6)&&near(CrtPhosphor.level(1),1,1e-6)&&near(CrtPhosphor.level(0.5f),0.7,1e-6)&&near(CrtPhosphor.level(Float.NaN),0.4,1e-6),"level 0.4..1");
  // ---- 成像
  PixelCanvas w=new PixelCanvas(64,64);w.clear(0xFFFFFFFF);am.finish(w,1f,PpiDetail.LOW);
  int e0=w.get(10,10),e1=w.get(10,11);
  req(R(e0)==230&&G(e0)==155&&B(e0)==44,"white -> bg + 0.85 phosphor + 25% hot: "+Integer.toHexString(e0));
  req(R(e0)<255&&B(e0)<80,"peak capped, no white");
  req(near(R(e1),R(e0)*0.88,1.01)&&near(G(e1),G(e0)*0.88,1.01),"odd row scanline -12%: "+Integer.toHexString(e1));
  PixelCanvas bgc=new PixelCanvas(64,64);bgc.clear(0xFF0E0B07);am.finish(bgc,1f,PpiDetail.LOW);
  req((bgc.get(4,4)&0xFFFFFF)==0x0E0B07,"bg stays bg (not black)");
  PixelCanvas cy=new PixelCanvas(8,8);cy.clear(0xFF00F4FF);am.finish(cy,1f,PpiDetail.LOW);int cp=cy.get(2,2);
  req(R(cp)>G(cp)&&G(cp)>B(cp),"monochrome: cyan becomes amber "+Integer.toHexString(cp));
  PixelCanvas lv=new PixelCanvas(8,8);lv.clear(0xFFFFFFFF);am.finish(lv,0.4f,PpiDetail.LOW);
  req(R(lv.get(2,2))<R(e0)&&R(lv.get(2,2))>14,"level scales brightness");
  PixelCanvas gl=new PixelCanvas(128,128);gl.clear(0xFF0E0B07);am.finish(gl,1f,PpiDetail.HIGH);
  int tl=gl.get(36,32),br=gl.get(110,110);
  req(R(tl)>R(br)&&R(tl)-14<=16&&G(tl)-G(br)==R(tl)-R(br),"glass: soft neutral top-left glow <= 6%: "+Integer.toHexString(tl));
  // ---- 余辉扫描扇
  PixelCanvas fan=new PixelCanvas(128);fan.clear(0xFF000000);PpiDetail.set(PpiDetail.HIGH);
  PpiFx.drawSweepFanPhosphor(fan,64,64,60,0,120,0xFFFFA826,am,36,0.28f);
  int f5=lum(fan.get(64+(int)(50*Math.cos(Math.toRadians(-6))),64+(int)(50*Math.sin(Math.toRadians(-6)))));
  int f40=lum(fan.get(64+(int)(50*Math.cos(Math.toRadians(-40))),64+(int)(50*Math.sin(Math.toRadians(-40)))));
  int f100=lum(fan.get(64+(int)(50*Math.cos(Math.toRadians(-100))),64+(int)(50*Math.sin(Math.toRadians(-100)))));
  req(f5>f40&&f40>f100&&f100>0,"fan fades by two-stage persistence: "+f5+" "+f40+" "+f100);
  // ---- 琥珀 PPI
  SensorDisplayClientInteract.selectedShipId=5;RadarAntennaMotion.heading=40f;TestClock.t=5_000_000L;
  SensorFeedCache.SearchFeed rich=Scene.rich(src,false);
  PixelCanvas ap=new PixelCanvas(256);SearchPpiPainter.paint(ap,rich,new BlockPos(9,1,1),new PpiPaintOpts(PpiPalette.AMBER,true,true));
  int greenish=0,lit=0;for(int y=0;y<256;y++)for(int x=0;x<256;x++){int p=ap.get(x,y);if(G(p)>R(p)+16)greenish++;if(lum(p)>120)lit++;}
  req(greenish==0,"amber PPI has no green pixels: "+greenish);req(lit>200,"amber PPI draws something: "+lit);
  PixelCanvas mtiOn=new PixelCanvas(256),mtiOff=new PixelCanvas(256);
  TestClock.t=5_100_000L;SearchPpiPainter.paint(mtiOff,rich,new BlockPos(9,1,2),new PpiPaintOpts(PpiPalette.AMBER,true,true));
  TestClock.t=5_100_000L;SearchPpiPainter.paint(mtiOn,rich,new BlockPos(9,1,3),new PpiPaintOpts(PpiPalette.AMBER,false,true));
  req(diff(mtiOn,mtiOff)>20,"MTI on hides clutter: "+diff(mtiOn,mtiOff));
  PixelCanvas iffOn=new PixelCanvas(256),iffOff=new PixelCanvas(256);
  TestClock.t=5_200_000L;SearchPpiPainter.paint(iffOn,rich,new BlockPos(9,1,4),new PpiPaintOpts(PpiPalette.AMBER,true,true));
  TestClock.t=5_200_000L;SearchPpiPainter.paint(iffOff,rich,new BlockPos(9,1,5),new PpiPaintOpts(PpiPalette.AMBER,true,false));
  req(diff(iffOn,iffOff)>10,"IFF off draws friend as plain echo: "+diff(iffOn,iffOff));
  PixelCanvas l3=new PixelCanvas(256),l4=new PixelCanvas(256);TestClock.t=5_300_000L;SearchPpiPainter.paint(l3,rich,new BlockPos(9,1,6));
  TestClock.t=5_300_000L;SearchPpiPainter.paint(l4,rich,new BlockPos(9,1,7),PpiPaintOpts.LEGACY);req(diff(l3,l4)==0,"3-arg == LEGACY opts");
  req(SearchPpiPainter.scanAngleOf(rich)==40,"scanAngleOf follows antenna");
  // ---- A 显
  SensorFeedCache.SearchFeed af=new SensorFeedCache.SearchFeed(src);af.radius=1000;af.radarWorldPos=new net.minecraft.world.phys.Vec3(0,64,0);af.feedHpbw=12f;af.beamHalfDeg=40f;
  RadarSpan sp=new RadarSpan(1,28,32,400,420,400f,4f,0,0,0,0,0,0,1,1,1,10,"T",false,true,false);
  af.spans=List.of(sp);af.clutter=List.of(new ClutterSample(16,12,200));
  req(near(AScopePainter.beamHalf(af),6,1e-6),"beam half = HPBW/2 capped");
  float[] on=AScopePainter.echoes(af,201,30,6f,false),off=AScopePainter.echoes(af,201,120,6f,false);
  req(near(on[0],1,1e-6),"main bang at range 0");
  req(on[82]>0.45f&&on[82]<=1f,"target at 410/1000 within beam: "+on[82]);
  req(off[82]<0.01f,"target off-beam absent: "+off[82]);
  float clutAz=(16+0.5f)*7.5f;float[] cOn=AScopePainter.echoes(af,201,clutAz,6f,false),cMti=AScopePainter.echoes(af,201,clutAz,6f,true);
  req(cOn[104]>0.2f&&cMti[104]<0.01f,"clutter in beam, removed by MTI: "+cOn[104]+"/"+cMti[104]);
  req(AScopePainter.beamGain(0,6)==1f&&AScopePainter.beamGain(6,6)==0f&&AScopePainter.beamGain(9,6)==0f&&AScopePainter.beamGain(3,6)>0.4f,"beam gain cos^2 inside, 0 outside");
  PixelCanvas ac=new PixelCanvas(256,96);CrtView av=new CrtView(PpiPalette.AMBER,30f,0.5f,false,false,1f);
  TestClock.t=6_000_000L;AScopePainter.paint(ac,af,new BlockPos(9,2,1),av,TestClock.t);
  boolean mark=false;for(int y=0;y<96;y++){int p=ac.get(3+Math.round(0.5f*(256-3-3-1-1)),y);if((p&0xFFFFFF)==(PpiPalette.AMBER.select&0xFFFFFF)||R(p)>200)mark=true;}
  req(mark,"range mark line drawn at 50%");
  PixelCanvas an=new PixelCanvas(256,96);AScopePainter.paint(an,null,new BlockPos(9,2,2),av,TestClock.t);req(lum(an.get(128,48))>0,"A-scope null feed -> NO SIGNAL");
  // ---- B 显
  SensorFeedCache.SearchFeed bf=Scene.rich(src,true);CrtView bv=new CrtView(PpiPalette.AMBER,Float.NaN,Float.NaN,false,true,1f);
  float[] win=BScopePainter.window(bf,bv);req(win[0]==300f&&win[1]==75f,"TWS window = sector");
  bf.mode=SearchRadarBlockEntity.RadarMode.SCAN;win=BScopePainter.window(bf,bv);req(win[0]==270f&&win[1]==180f,"SCAN window centred north");
  win=BScopePainter.window(bf,new CrtView(PpiPalette.AMBER,100f,Float.NaN,false,true,1f));req(win[0]==100f,"SCAN window centred on az mark");
  req(BScopePainter.column(300,300,75,10,101)==60&&BScopePainter.column(225,300,75,10,101)==10&&BScopePainter.column(100,300,75,10,101)==-1&&BScopePainter.column(10,300,75,10,101)==10+(int)Math.round(145.0/150*100),"az -> column");
  req(near(BScopePainter.ageBehind(64,100,1,36),1,1e-9)&&near(BScopePainter.ageBehind(136,100,-1,36),1,1e-9)&&near(BScopePainter.ageBehind(101,100,1,36),359/36.0,1e-9),"age behind sweep");
  // 回波刚扫过 vs 扫过 150° 后
  SensorFeedCache.SearchFeed b2=Scene.rich(src,false);
  double ea=Scene.az(200,-2200);int bx=BScopePainter.column(ea,270,180,256/20,256-2*(256/20));
  RadarAntennaMotion.heading=(float)ea;PixelCanvas bNew=new PixelCanvas(256);BScopePainter.paint(bNew,b2,new BlockPos(9,3,1),bv,TestClock.t);
  RadarAntennaMotion.heading=(float)(ea+150);PixelCanvas bOld=new PixelCanvas(256);BScopePainter.paint(bOld,b2,new BlockPos(9,3,2),bv,TestClock.t);
  int yb=256-256/20-(PpiText.lineHeight()+2);int ytop=256/20+PpiText.lineHeight()+2;int ey=yb-(int)(2210.0/3000*(yb-ytop));
  req(lum(bNew.get(bx,ey))>lum(bOld.get(bx,ey)),"B echo fades after sweep: "+lum(bNew.get(bx,ey))+" > "+lum(bOld.get(bx,ey)));
  RadarAntennaMotion.heading=40f;
  // ---- 无视频 / 标线
  PixelCanvas nv=new PixelCanvas(128);CrtOverlay.noVideo(nv,PpiPalette.AMBER,1000,7);
  int mutedPx=0;for(int y=0;y<128;y++)for(int x=0;x<128;x++)if(nv.get(x,y)==PpiPalette.AMBER.muted)mutedPx++;
  req(mutedPx>10,"NO VIDEO text");PixelCanvas nv2=new PixelCanvas(128);CrtOverlay.noVideo(nv2,PpiPalette.AMBER,1000,7);req(diff(nv,nv2)==0,"no-video deterministic");
  PixelCanvas nv3=new PixelCanvas(128);CrtOverlay.noVideo(nv3,PpiPalette.AMBER,1200,7);req(diff(nv,nv3)>0,"no-video noise animates");
  PixelCanvas mk=new PixelCanvas(256);mk.clear(0xFF000000);CrtOverlay.ppiMarks(mk,new CrtView(PpiPalette.AMBER,0f,0.5f,false,false,1f));
  int pad=Math.max(4,256/40),cx0=pad+(256-2*pad)/2;req(mk.get(cx0+10,cx0)!=0xFF000000||mk.get(cx0+11,cx0)!=0xFF000000||mk.get(cx0+12,cx0)!=0xFF000000,"az mark along 0 deg");
  PixelCanvas mk2=new PixelCanvas(256);mk2.clear(0xFF000000);CrtOverlay.ppiMarks(mk2,new CrtView(PpiPalette.AMBER,Float.NaN,Float.NaN,false,false,1f));
  int any=0;for(int y=0;y<256;y++)for(int x=0;x<256;x++)if(mk2.get(x,y)!=0xFF000000)any++;req(any==0,"no marks when unset");
  // ---- V 端口桩 / 句柄
  req(ConsoleVideoKind.nativeOf("crt_ppi")==ConsoleVideoKind.PPI&&ConsoleVideoKind.nativeOf("crt_a")==ConsoleVideoKind.A&&ConsoleVideoKind.nativeOf("crt_b")==ConsoleVideoKind.B&&ConsoleVideoKind.nativeOf("knob")==null,"native kinds");
  req(ConsoleVideoKind.ofCorePort("out.video_b")==ConsoleVideoKind.B&&ConsoleVideoKind.ofCorePort("out.video_x")==null,"core video port ids (TK-007 4.2)");
  BlockPos core=new BlockPos(-12,70,33);ConsoleVideoRef ref=new ConsoleVideoRef(core,ConsoleVideoKind.A);
  req(ref.animKey().getY()==70+1024&&ref.animKey().getX()==-12&&ref.animKey().getZ()==33,"anim key y+1024");
  ConsolePart crtA=new ConsolePart(0,ConsolePartTypes.CRT_A,2,1,new CompoundTag(),null),knob=new ConsolePart(3,ConsolePartTypes.KNOB,1,1,new CompoundTag(),null);
  ConsoleVideoSource.Resolver r=ConsoleVideoSource.resolver();
  req(r==ConsoleVideoSource.STUB,"default resolver = stub");
  req(r.video(src,crtA,null)==null,"no core -> no video");
  req(r.video(src,crtA,core).equals(ref),"stub -> {corePos, A}");req(r.video(src,knob,core)==null,"non-CRT -> null");req(r.wired(src,crtA,"az_mark")==null,"stub: nothing wired");
  ConsoleVideoSource.setResolver(null);req(ConsoleVideoSource.resolver()==ConsoleVideoSource.STUB,"setResolver(null) -> stub");
  // ---- 显示参数：接线 > 核心 > 中性
  CompoundTag st=new CompoundTag();ConsolePartTypes.CRT_PPI.initState(st);
  CrtView v0=ConsoleCrtParams.resolve(st,none,null,100,PpiPalette.AMBER);
  req(!v0.hasAzMark()&&!v0.hasRngMark()&&!v0.mti()&&!v0.iff()&&near(v0.level(),CrtPhosphor.level(0.8f),1e-6),"unknown core + unwired = neutral");
  st.putFloat("Bright",0.5f);req(near(ConsoleCrtParams.resolve(st,none,null,0,PpiPalette.AMBER).level(),CrtPhosphor.level(0.5f),1e-6),"local bright (scroll) when core unknown");
  CompoundTag rs=new CompoundTag();rs.putFloat("Gain",0.5f);rs.putFloat("Bright",0.6f);rs.putBoolean("Mti",true);rs.putFloat("AzM",90f);rs.putFloat("RngM",0.3f);rs.putLong("IffU",200L);
  ConsoleCoreDisplay cd=ConsoleCoreDisplay.of(rs);
  CrtView v1=ConsoleCrtParams.resolve(st,none,cd,100,PpiPalette.AMBER);
  req(v1.azMark()==90f&&near(v1.rngMark(),0.3,1e-6)&&v1.mti()&&v1.iff()&&near(v1.level(),CrtPhosphor.level(0.3f),1e-6),"unwired -> core state");
  req(!ConsoleCrtParams.resolve(st,none,cd,300,PpiPalette.AMBER).iff(),"IFF display ends at IffU");
  CrtView v2=ConsoleCrtParams.resolve(st,none,ConsoleCoreDisplay.of(new CompoundTag()),0,PpiPalette.AMBER);
  req(!v2.hasAzMark()&&!v2.hasRngMark()&&!v2.mti()&&!v2.iff()&&near(v2.level(),0.4,1e-6),"core all-zero: no marks, dim floor 0.4 (never black)");
  Map<String,Float> wv=new HashMap<>();wv.put("az_mark",405f);wv.put("mti",0f);wv.put("bright",1f);wv.put("iff",1f);wv.put("rng_mark",2f);
  CrtView v3=ConsoleCrtParams.resolve(st,wv::get,cd,300,PpiPalette.AMBER);
  req(v3.azMark()==45f&&!v3.mti()&&v3.iff()&&v3.rngMark()==1f&&near(v3.level(),CrtPhosphor.level(0.5f),1e-6),"wired values win (bright*core gain)");
  ConsoleCoreDisplayCache.put(core,rs);req(ConsoleCoreDisplayCache.get(core).equals(cd),"cache put/get");ConsoleCoreDisplayCache.clear();req(ConsoleCoreDisplayCache.get(core)==null,"cache clear");
  // ---- 门控
  req(!ConsoleCrtGate.decide(97*97,true,true,2,2).draw(),"> 96 blocks: not drawn");
  req(ConsoleCrtGate.decide(95*95,true,true,2,2).draw(),"95 blocks: drawn");
  req(!ConsoleCrtGate.decide(4,false,true,2,2).draw(),"back face: not drawn even at 2 blocks");
  ConsoleCrtGate g15=ConsoleCrtGate.decide(15*15,true,false,2,2);req(g15.draw()&&!g15.animate(),"off-view <= 16: static only");
  req(!ConsoleCrtGate.decide(17*17,true,false,2,2).draw(),"off-view > 16: not drawn");
  req(!ConsoleCrtGate.decide(Double.NaN,true,true,2,2).draw(),"NaN distance: not drawn");
  ConsoleCrtGate h=ConsoleCrtGate.decide(10*10,true,true,2,2),m=ConsoleCrtGate.decide(30*30,true,true,2,2),l=ConsoleCrtGate.decide(60*60,true,true,2,2);
  req(h.lod()==PpiDetail.HIGH&&m.lod()==PpiDetail.MED&&l.lod()==PpiDetail.LOW,"LOD 3 tiers (18/48)");
  req(h.texW()==256&&h.texH()==256&&m.texW()==192&&l.texW()==128,"2x2 tex 256/192/128");
  ConsoleCrtGate h3=ConsoleCrtGate.decide(10*10,true,true,3,3),ha=ConsoleCrtGate.decide(10*10,true,true,2,1),la=ConsoleCrtGate.decide(60*60,true,true,2,1);
  req(h3.texW()==384&&h3.texH()==384&&ha.texW()==256&&ha.texH()==96&&la.texH()==48,"3x3 = 384, A 2x1 = 256x96 (rect)");
  req(h.repaintMs()==100&&m.repaintMs()==150&&l.repaintMs()==300,"repaint 100/150/300 ms");
  // FC-3 close tier: in view and <= 5 blocks -> zoom 2, 320 px/cell, <= 640
  ConsoleCrtGate z2=ConsoleCrtGate.decide(4*4,true,true,2,2),z3=ConsoleCrtGate.decide(1,true,true,3,3),zo=ConsoleCrtGate.decide(4*4,true,false,2,2),z6=ConsoleCrtGate.decide(6*6,true,true,2,2),za=ConsoleCrtGate.decide(1,true,true,2,1);
  req(z2.zoom()==2&&z2.texW()==512&&z3.texW()==640&&za.texW()==512&&za.texH()==192,"close tier: 2x2 = 512, 3x3 capped 640, A 2x1 = 512x192: "+z2.texW()+"/"+z3.texW()+"/"+za.texW()+"x"+za.texH());
  req(zo.zoom()==1&&zo.texW()==256&&z6.zoom()==1&&z6.texW()==256&&h.zoom()==1,"off-view or > 5 blocks: normal tier");
  {ConsoleCrtGate side=ConsoleCrtGate.decide(4*4,true,true,false,2,2),look=ConsoleCrtGate.decide(4*4,true,true,true,2,2);
   req(side.zoom()==1&&side.texW()==256&&side.animate()&&look.zoom()==2&&look.texW()==512,"close tier only for the screen looked at; neighbours stay normal but still animate");
   req(ConsoleCrtGate.decide(4*4,true,false,true,2,2).zoom()==1,"gazed but outside the view cone: normal tier");
   CrtPhosphor bp=PpiPalette.AMBER.phosphor;PixelCanvas bl=new PixelCanvas(32,32);bl.clear(0xFF0E0B07);bl.set(16,16,0xFFFFFFFF);bp.finish(bl,1f,PpiDetail.LOW);int lowN=bl.get(17,16);
   PixelCanvas bh=new PixelCanvas(32,32);bh.clear(0xFF0E0B07);bh.set(16,16,0xFFFFFFFF);bp.finish(bh,1f,PpiDetail.HIGH);int highN=bh.get(17,16);
   req(bp.bloom>0&&lum(highN)>lum(lowN),"HIGH bloom lights the dark neighbour of a bright dot (fast path must not skip glow): "+Integer.toHexString(lowN)+" -> "+Integer.toHexString(highN));}
  {int s1;PpiText.setZoom(1);PpiText.begin(new PixelCanvas(256));s1=PpiText.lineHeight();PpiText.setZoom(2);PpiText.begin(new PixelCanvas(512));
   req(PpiText.lineHeight()==2*s1&&PpiText.zoom()==2,"zoom 2: glyphs twice the pixels on a twice-as-big canvas (same physical size)");
   java.util.function.IntSupplier tiny=()->{PixelCanvas tc=new PixelCanvas(64);tc.clear(0xFF000000);PpiText.drawTiny(tc,"I",4,4,0xFFFFFFFF);int k=0;for(int y=0;y<64;y++)for(int x=0;x<64;x++)if((tc.get(x,y)&0xFF)>0x80)k++;return k;};
   int t2=tiny.getAsInt();PpiText.setZoom(1);int t1=tiny.getAsInt();req(t1>0&&t2==4*t1,"drawTiny scales with zoom: "+t1+" -> "+t2);}
  // ---- CRT 贴图池
  int[] paints={0};java.util.function.Consumer<PixelCanvas> p=c->{paints[0]++;};
  TestClock.t=10_000_000L;DisplayTexturePool.crtTexture("k1",256,256,1,100,false,p);req(paints[0]==1,"first paint even if not visible");
  DisplayTexturePool.crtTexture("k1",256,256,1,100,true,p);req(paints[0]==1,"same gen, interval not due: no repaint");
  TestClock.t+=101;DisplayTexturePool.crtTexture("k1",256,256,1,100,true,p);req(paints[0]==2,"interval due while visible: repaint");
  TestClock.t+=101;DisplayTexturePool.crtTexture("k1",256,256,2,100,false,p);req(paints[0]==2,"not visible: keep last frame");
  TestClock.t+=1;DisplayTexturePool.crtTexture("k1",256,256,3,0,true,p);req(paints[0]==3,"gen change while visible: repaint");
  int[] dims=new int[2];DisplayTexturePool.crtTexture("rect",256,96,0,0,false,c->{dims[0]=c.width;dims[1]=c.height;});req(dims[0]==256&&dims[1]==96,"rect canvas 256x96");
  DisplayTexturePool.crtTexture("big",900,1000,0,0,false,c->{dims[0]=c.width;dims[1]=c.height;});req(dims[0]==640&&dims[1]==640,"canvas clamped to 640 (FC-3 close tier)");
  DisplayTexturePool.crtTexture("v_-12_70_33_PPI_ab_HIGH",64,64,0,0,false,c->{});req(true,"negative coords / upper case -> valid ResourceLocation");
  DisplayTexturePool.clearAll();req(DisplayTexturePool.crtEntryCount()==0,"clearAll empties CRT pool");
  TestClock.t=20_000_000L;paints[0]=0;for(int i=0;i<10;i++)DisplayTexturePool.crtTexture("b"+i,64,64,1,0,true,p);req(paints[0]==10,"first paints not budgeted");
  TestClock.t=20_000_000L+DisplayTexturePool.CRT_BUCKET_MS*3;paints[0]=0;for(int i=0;i<10;i++)DisplayTexturePool.crtTexture("b"+i,64,64,2,0,true,p);
  req(paints[0]==DisplayTexturePool.CRT_PAINTS_PER_BUCKET,"repaint budget per 16 ms bucket: "+paints[0]);
  TestClock.t+=DisplayTexturePool.CRT_BUCKET_MS;paints[0]=0;for(int i=0;i<10;i++)DisplayTexturePool.crtTexture("b"+i,64,64,2,0,true,p);req(paints[0]==DisplayTexturePool.CRT_PAINTS_PER_BUCKET,"next bucket continues");
  {long[] spin={0};java.util.function.Consumer<PixelCanvas> slow=c->{paints[0]++;long t0=System.nanoTime();while(System.nanoTime()-t0<DisplayTexturePool.CRT_BUDGET_NS+500_000L)spin[0]++;};
   TestClock.t+=DisplayTexturePool.CRT_BUCKET_MS;paints[0]=0;for(int i=0;i<10;i++)DisplayTexturePool.crtTexture("b"+i,64,64,3,0,true,slow);
   req(paints[0]==1,"time budget: one paint over the per-bucket CPU budget blocks the rest of the bucket: "+paints[0]);
   TestClock.t+=DisplayTexturePool.CRT_BUCKET_MS;paints[0]=0;for(int i=0;i<10;i++)DisplayTexturePool.crtTexture("b"+i,64,64,3,0,true,p);
   req(paints[0]==DisplayTexturePool.CRT_PAINTS_PER_BUCKET,"next bucket: budget restored, the skipped ones repaint: "+paints[0]);}
  int rel0=net.minecraft.client.Minecraft.getInstance().getTextureManager().released;
  for(int i=0;i<40;i++)DisplayTexturePool.crtTexture("cap"+i,32,32,0,0,false,c->{});
  req(DisplayTexturePool.crtEntryCount()<=DisplayTexturePool.CRT_MAX_ENTRIES&&net.minecraft.client.Minecraft.getInstance().getTextureManager().released>rel0,"CRT LRU cap 24, evicted textures released");
  DisplayTexturePool.clearAll();
  // ---- 矩形画布
  PixelCanvas rc=new PixelCanvas(256,96);rc.clear(0xFF112233);rc.set(255,95,0xFFFFFFFF);rc.set(10,96,0xFFFFFFFF);rc.set(256,5,0xFFFFFFFF);
  rc.line(-5,-5,300,120,0xFF00FF00);rc.softDisk(250,94,20,0x80FF0000);rc.filledCircle(128,90,30,0xFF0000FF);rc.circle(128,48,80,0xFFFF00FF);
  rc.hLine(-10,400,95,0xFF010203);rc.vLine(255,-4,200,0xFF040506);rc.fill(200,50,400,400,0xFF070809);rc.blend(255,95,0x80FFFFFF);
  PixelCanvas sq=new PixelCanvas(64);sq.clear(0xFFABCDEF);rc.blitScaled(sq,0,0,300,120);rc.blitFrom(sq,240,80);
  req(rc.width==256&&rc.height==96&&rc.size==256,"rect dims");req(rc.get(255,95)!=0&&rc.get(256,0)==0&&rc.get(0,96)==0,"rect bounds via get");
  PixelCanvas rt=new PixelCanvas(7,3);rt.set(6,2,0x80123456);req(rt.get(6,2)==0x80123456,"get returns ARGB");
  System.out.println("PASS crt checks "+n+" assertions (palette/phosphor/finish/PPI amber/A/B/no-video/V stub/params/gate/pool/rect; live Minecraft NOT_RUN)");
 }
}
'''

PREVIEW = r'''
import com.yourname.radaraddon.client.display.*; import com.yourname.radaraddon.radar.RadarAntennaMotion;
import net.minecraft.core.BlockPos; import java.awt.image.BufferedImage; import javax.imageio.ImageIO; import java.io.File; import java.util.function.Consumer;
public class CrtPreview {
 static void png(PixelCanvas c,String path,int scale)throws Exception{BufferedImage im=new BufferedImage(c.width*scale,c.height*scale,BufferedImage.TYPE_INT_RGB);
  for(int y=0;y<c.height*scale;y++)for(int x=0;x<c.width*scale;x++)im.setRGB(x,y,c.get(x/scale,y/scale)&0xFFFFFF);ImageIO.write(im,"png",new File(path));}
 static double time(int reps,Runnable r){for(int i=0;i<200;i++)r.run();long t0=System.nanoTime();for(int i=0;i<reps;i++)r.run();return (System.nanoTime()-t0)/1e6/reps;}
 public static void main(String[] a)throws Exception{
  String out=a[0];BlockPos src=new BlockPos(10,64,-20);SensorDisplayClientInteract.selectedShipId=0;
  SensorFeedCache.SearchFeed f=Scene.rich(src,false);CrtPhosphor ph=PpiPalette.AMBER.phosphor;
  CrtView v=new CrtView(PpiPalette.AMBER,(float)Scene.az(200,-2200),0.74f,false,true,CrtPhosphor.level(0.8f));
  // 让扫迹/余辉跑起来：多帧
  PixelCanvas ppi=new PixelCanvas(256),ppi3=new PixelCanvas(384),as=new PixelCanvas(256,96),bs=new PixelCanvas(256),nv=new PixelCanvas(256),gr=new PixelCanvas(256),wall=new PixelCanvas(512);
  for(int i=0;i<8;i++){TestClock.t=7_000_000L+i*100;RadarAntennaMotion.heading=(float)(Scene.az(200,-2200)+8+i*3.6);
   PpiDetail.set(PpiDetail.HIGH);SearchPpiPainter.paint(ppi,f,new BlockPos(5,1090,5),v.ppiOpts());SearchPpiPainter.paint(ppi3,f,new BlockPos(5,1090,6),v.ppiOpts());
   AScopePainter.paint(as,f,new BlockPos(5,1090,7),v,TestClock.t);BScopePainter.paint(bs,f,new BlockPos(5,1090,8),new CrtView(PpiPalette.AMBER,Float.NaN,0.74f,false,true,v.level()),TestClock.t);
   SearchPpiPainter.paint(gr,f,new BlockPos(5,1090,9),new PpiPaintOpts(PpiPalette.CRT_GREEN,true,true));SearchPpiPainter.paint(wall,f,new BlockPos(5,90,9));}
  CrtOverlay.ppiMarks(ppi,v);CrtOverlay.ppiMarks(ppi3,v);ph.finish(ppi,v.level(),PpiDetail.HIGH);ph.finish(ppi3,v.level(),PpiDetail.HIGH);ph.finish(as,v.level(),PpiDetail.HIGH);ph.finish(bs,v.level(),PpiDetail.HIGH);
  CrtOverlay.noVideo(nv,PpiPalette.AMBER,TestClock.t,0x5EED);ph.finish(nv,v.level(),PpiDetail.HIGH);PpiPalette.CRT_GREEN.phosphor.finish(gr,v.level(),PpiDetail.HIGH);
  png(ppi,out+"/d4_crt_ppi_amber.png",2);png(ppi3,out+"/d4_crt_ppi3_amber.png",1);png(as,out+"/d4_crt_a_amber.png",2);png(bs,out+"/d4_crt_b_amber.png",2);
  png(nv,out+"/d4_crt_novideo.png",2);png(gr,out+"/d4_crt_ppi_green_alt.png",2);png(wall,out+"/d4_wall_ppi_green_unchanged.png",1);
  // 计时（替身 NativeImage = int[]；真机写原生内存，量级相同）
  long[] tt={8_000_000L};
  double tPpi=time(40,()->{tt[0]+=100;TestClock.t=tt[0];SearchPpiPainter.paint(ppi,f,new BlockPos(5,1090,5),v.ppiOpts());});
  double tPpi3=time(40,()->{tt[0]+=100;TestClock.t=tt[0];SearchPpiPainter.paint(ppi3,f,new BlockPos(5,1090,6),v.ppiOpts());});
  double tA=time(40,()->{tt[0]+=100;TestClock.t=tt[0];AScopePainter.paint(as,f,new BlockPos(5,1090,7),v,tt[0]);});
  double tB=time(40,()->{tt[0]+=100;TestClock.t=tt[0];BScopePainter.paint(bs,f,new BlockPos(5,1090,8),v,tt[0]);});
  double fin256=time(40,()->ph.finish(ppi,v.level(),PpiDetail.HIGH)),fin384=time(40,()->ph.finish(ppi3,v.level(),PpiDetail.HIGH));
  PixelCanvas med=new PixelCanvas(192),low=new PixelCanvas(128);
  double finMed=time(40,()->ph.finish(med,v.level(),PpiDetail.MED)),finLow=time(40,()->ph.finish(low,v.level(),PpiDetail.LOW));
  double tWall=time(40,()->{tt[0]+=100;TestClock.t=tt[0];PpiDetail.set(PpiDetail.HIGH);SearchPpiPainter.paint(wall,f,new BlockPos(5,90,9));});
  System.out.printf("TIME ms/paint: PPI256 %.2f+finish %.2f | PPI384 %.2f+finish %.2f | A256x96 %.2f | B256 %.2f | finish MED192 %.2f LOW128 %.2f | wall PPI512 (ref) %.2f%n",
   tPpi,fin256,tPpi3,fin384,tA,tB,finMed,finLow,tWall);
  PixelCanvas aw=new PixelCanvas(256,96);double finA=time(40,()->ph.finish(aw,v.level(),PpiDetail.HIGH));
  double crt=tPpi+fin256,typ=(tPpi+fin256)+(tA+finA)+(tB+fin256);int bud=DisplayTexturePool.CRT_PAINTS_PER_BUCKET;
  System.out.printf("ESTIMATE typical console (PPI+A+B near @10 Hz) = %.1f ms/s CPU; worst one console 6 distinct 2x2 PPI = %.1f ms/s; 24 distinct CRT (pool cap) = %.1f ms/s, but budget %d paints/16 ms caps render thread at <= %.1f ms per frame (excess CRTs refresh slower)%n",
   typ*10,crt*6*10,crt*24*10,bud,crt*bud);
  System.out.println("PREVIEW "+out);
 }
}
'''

MUTATIONS = {
    "glass map dropped": ("client/display/CrtPhosphor.java", "float k = gl == null ? 0f : gl[i];", "float k = 0f;"),
    "fast path ignores glow": ("client/display/CrtPhosphor.java", "if (v == 0f && k == 0f && (!glow || glowBuf[i] == 0f)) {", "if (v == 0f && k == 0f) {"),
    "no time budget": ("client/display/DisplayTexturePool.java", "if (crtBucketPaints >= CRT_PAINTS_PER_BUCKET || crtBucketNs >= CRT_BUDGET_NS) return false;", "if (crtBucketPaints >= CRT_PAINTS_PER_BUCKET) return false;"),
    "zoom ignores gaze": ("client/console/ConsoleCrtGate.java", "int zoom = inView && gazed && distSq", "int zoom = inView && distSq"),
    "GREEN accent +1 (wall pixels)": ("client/display/PpiPalette.java", "0xFF3CFF6A, 0xFFC8FFE0", "0xFF3CFF6B, 0xFFC8FFE0"),
    "ring alpha 0x55->0x56 (wall pixels)": ("client/display/SearchPpiPainter.java",
                                           "PpiFx.dashedCircle(c, cx, cy, rr, PpiPalette.a(0x55, pal.ringRgb), 6, 4);",
                                           "PpiFx.dashedCircle(c, cx, cy, rr, PpiPalette.a(0x56, pal.ringRgb), 6, 4);"),
    "slow tail uses tau1": ("client/display/CrtPhosphor.java", "(1.0 - a) * Math.exp(-t / tau2)", "(1.0 - a) * Math.exp(-t / tau1)"),
    "no scanlines": ("client/display/CrtPhosphor.java", "(y & 1) == 1 ? 1f - scanline : 1f", "1f"),
    "gate 96->128": ("client/console/ConsoleCrtGate.java", "MAX_DIST_SQ = 96.0 * 96.0", "MAX_DIST_SQ = 128.0 * 128.0"),
    "close tier ignores view": ("client/console/ConsoleCrtGate.java", "int zoom = inView && gazed && distSq <= CLOSE_DIST * CLOSE_DIST ? 2 : 1;", "int zoom = gazed && distSq <= CLOSE_DIST * CLOSE_DIST ? 2 : 1;"),
    "tiny text ignores zoom": ("client/display/PpiText.java", "draw(c, text, x, y, color, zoom);", "draw(c, text, x, y, color, 1);"),
    "gate back face ignored": ("client/console/ConsoleCrtGate.java", "if (!frontFacing) return SKIP;", ""),
    "wired az ignored": ("client/console/ConsoleCrtParams.java", 'Float wAz = wired.apply("az_mark");', "Float wAz = null;"),
    "IFF off ignored": ("client/display/SearchPpiPainter.java", "boolean fr = ship.iffFriend && iffOn;", "boolean fr = ship.iffFriend;"),
    "MTI ignored": ("client/display/SearchPpiPainter.java", "        if (clutterOn) {", "        if (true) {"),
    "no repaint budget": ("client/display/DisplayTexturePool.java", "if (crtBucketPaints >= CRT_PAINTS_PER_BUCKET || crtBucketNs >= CRT_BUDGET_NS) return false;", "if (crtBucketNs >= CRT_BUDGET_NS) return false;"),
    "rect canvas y bound uses width": ("client/display/PixelCanvas.java",
                                       "if ((x | y) < 0 || x >= width || y >= height) return;\n        buf[y * width + x] = pack(argb);",
                                       "if ((x | y) < 0 || x >= width || y >= width) return;\n        buf[y * width + x] = pack(argb);"),
    "beam gain outside beam": ("client/display/AScopePainter.java", "if (d >= half) return 0f;", ""),
}


def _clean(out):
    return "\n".join(x for x in out.splitlines() if "Picked up" not in x)


def legacy_dump(rev, d4, mutations, dest):
    t = cf.tree(rev, d4=d4, mutations=mutations)
    t.files["Scene.java"] = SCENE
    t.files["LegacyPixels.java"] = LEGACY.replace("LegacyPixels", "LegacyPixels")
    old_argv = None
    ok, out = run_with_args(t, "LegacyPixels", [dest])
    return ok, _clean(out)


def run_with_args(tree, main, args):
    """compile_run with program arguments (console_fixtures.compile_run takes none)."""
    import subprocess
    with tempfile.TemporaryDirectory(prefix="crt-") as d:
        p = Path(d)
        for k, v in tree.files.items():
            dest = p / "src" / k
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_text(v, encoding="utf-8")
        sources = [str(x) for x in (p / "src").rglob("*.java")]
        c = subprocess.run([fx.javac(), "-encoding", "UTF-8", "-nowarn", "-d", str(p / "classes"), *sources],
                           capture_output=True, text=True, encoding="utf-8", errors="replace")
        if c.returncode:
            return False, "COMPILE\n" + c.stdout + c.stderr
        env = dict(os.environ)
        env.pop("JAVA_TOOL_OPTIONS", None)
        r = subprocess.run([fx.java(), "-Djava.awt.headless=true", "-cp", str(p / "classes"), main, *args],
                           capture_output=True, text=True, encoding="utf-8", errors="replace",
                           timeout=300, cwd=str(fx.ROOT), env=env)
        return r.returncode == 0, r.stdout + r.stderr


def legacy_compare(mutations=None, quiet=False):
    with tempfile.TemporaryDirectory(prefix="crt-old-") as a, tempfile.TemporaryDirectory(prefix="crt-new-") as b:
        ok, out = legacy_dump(cf.LEGACY_REV, False, None, a)
        if not ok:
            return False, "legacy reference failed:\n" + out[-2000:]
        ok, out = legacy_dump(None, True, mutations, b)
        if not ok:
            return False, "worktree dump failed:\n" + out[-2000:]
        names = sorted(os.listdir(a))
        if sorted(os.listdir(b)) != names or not names:
            return False, f"scenario sets differ: {names} vs {sorted(os.listdir(b))}"
        bad = []
        for nm in names:
            x, y = Path(a, nm).read_bytes(), Path(b, nm).read_bytes()
            if x != y:
                px = sum(1 for i in range(0, min(len(x), len(y)), 4) if x[i:i + 4] != y[i:i + 4])
                bad.append(f"{nm[:-4]}: {px} px differ")
        if bad:
            return False, "wall PPI pixels changed: " + "; ".join(bad)
        return True, f"PASS legacy pixels {len(names)} scenarios byte-identical (worktree vs {cf.LEGACY_REV})"


def checks(rev=None, mutations=None):
    t = cf.tree(rev, d4=rev is None, mutations=mutations) if rev is None else cf.tree(rev, d4=False)
    t.files["Scene.java"] = SCENE
    t.files["CrtChecks.java"] = CHECKS
    return run_with_args(t, "CrtChecks", [])


def main():
    if "--old" in sys.argv:
        ok, out = checks(rev=cf.LEGACY_REV)
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + f" crt checks on {cf.LEGACY_REV}: "
              + (_clean(out).strip().splitlines() or ["?"])[0][:160])
        sys.exit(2 if ok else 1)
    if "--mutate" in sys.argv:
        killed = 0
        for label, (rel, old, new) in MUTATIONS.items():
            muts = {rel: [(old, new)]}
            ok1, msg1 = legacy_compare(muts)
            ok2, out2 = checks(mutations=muts)
            dead = not (ok1 and ok2)
            killed += dead
            why = msg1 if not ok1 else ([x for x in _clean(out2).splitlines() if x.strip()][-1:] or [""])[0]
            print(f"  mutation {label}: {'KILLED' if dead else 'SURVIVED'} {why[:150]}")
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    ok1, msg1 = legacy_compare()
    print(msg1)
    ok2, out2 = checks()
    print(_clean(out2)[-3000:])
    ok3 = True
    if "--preview" in sys.argv:
        dest = sys.argv[sys.argv.index("--preview") + 1]
        os.makedirs(dest, exist_ok=True)
        t = cf.tree()
        t.files["Scene.java"] = SCENE
        t.files["CrtPreview.java"] = PREVIEW
        ok3, out3 = run_with_args(t, "CrtPreview", [os.path.abspath(dest)])
        print(_clean(out3)[-2000:])
    sys.exit(0 if ok1 and ok2 and ok3 else 1)


if __name__ == "__main__":
    main()
