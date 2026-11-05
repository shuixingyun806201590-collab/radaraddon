"""ECS-2 console screen: REAL MissileWarningScreen / EcsPpi / EcsUi painted through the AWT GuiGraphics fixture
with a full ECS-2 frame (doctrine, cards, weapons, interceptors, flashes, log, antennas).

Checks, at 854x480, 460x320 and 320x240, every page: nothing painted outside the console frame (after scissor),
scissor stack balanced; plus input: ladder select, card confirm / veto / reassign, confirm-all key, mode keys,
doctrine matrix cell / option cycle / zone slider drag, weapon cell toggle, one-click antenna bind.
PNG previews go to docs/ai/assets/ecs/ecs2-*.png. They are fixture renders, NOT Minecraft screenshots.
"""
import sys
import test_ecs_screen as screen
import test_ecs_radar as base

GG = '''public class GuiGraphics {
 public final java.awt.image.BufferedImage image;public final java.awt.Graphics2D g;private final java.util.Stack<java.awt.Shape> clips=new java.util.Stack<>();
 public java.awt.Rectangle bounds;public int outside;public String firstOutside;public int fills,texts;
 public GuiGraphics(int w,int h){image=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_ARGB);g=image.createGraphics();g.setColor(new java.awt.Color(0x1B2622));g.fillRect(0,0,w,h);}
 private void check(int x,int y,int w,int h,String what){if(bounds==null||w<=0||h<=0)return;java.awt.Rectangle r=new java.awt.Rectangle(x,y,w,h);java.awt.Shape c=g.getClip();if(c!=null)r=r.intersection(c.getBounds());if(r.isEmpty())return;if(!bounds.contains(r)){outside++;if(firstOutside==null)firstOutside=what+" "+r;}}
 public void fill(int x,int y,int x2,int y2,int c){int a=Math.min(x,x2),b=Math.min(y,y2);check(a,b,Math.abs(x2-x),Math.abs(y2-y),"fill");fills++;g.setColor(new java.awt.Color(c,true));g.fillRect(a,b,Math.abs(x2-x),Math.abs(y2-y));}
 public void drawString(Font f,String s,int x,int y,int c,boolean shadow){check(x,y,f.width(s),9,"text '"+s+"'");texts++;g.setFont(f.awt);g.setColor(new java.awt.Color(c,true));g.drawString(s,x,y+8);}
 public void renderTooltip(Font f,net.minecraft.network.chat.Component c,int x,int y){}
 public void enableScissor(int x,int y,int x2,int y2){clips.push(g.getClip());g.clipRect(x,y,x2-x,y2-y);}
 public void disableScissor(){g.setClip(clips.pop());}public int depth(){return clips.size();}
 }'''

HARNESS = r'''
import com.yourname.radaraddon.client.screen.*;import com.yourname.radaraddon.menu.*;import com.yourname.radaraddon.network.*;import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.aps.*;import com.yourname.radaraddon.ecs2.*;
import com.yourname.radaraddon.client.ecs2.Ecs2ClientState;
import net.minecraft.core.*;import net.minecraft.network.chat.*;import net.minecraft.world.phys.*;import net.minecraft.client.gui.*;import java.util.*;import java.lang.reflect.*;
public class Ecs2ScreenHarness {
 static int checks;static void check(boolean b,String m){if(!b)throw new AssertionError(m);checks++;}
 static Object get(Object o,String n)throws Exception{Field f=MissileWarningScreen.class.getDeclaredField(n);f.setAccessible(true);return f.get(o);}
 static void init(MissileWarningScreen s)throws Exception{Method m=MissileWarningScreen.class.getDeclaredMethod("init");m.setAccessible(true);m.invoke(s);}
 static void page(MissileWarningScreen s,int p)throws Exception{Method m=MissileWarningScreen.class.getDeclaredMethod("changePage",int.class);m.setAccessible(true);m.invoke(s,p);}
 @SuppressWarnings("unchecked") static List<EcsHot> hots(MissileWarningScreen s)throws Exception{return (List<EcsHot>)get(s,"hots");}
 static GuiGraphics paint(MissileWarningScreen s,String name)throws Exception{
  GuiGraphics g=new GuiGraphics(s.width,s.height);EcsLayout l=EcsLayout.fit(s.width,s.height);g.bounds=new java.awt.Rectangle(l.x(),l.y(),l.w()+4,l.h()+4);
  s.render(g,-10,-10,0);check(g.depth()==0,"scissor balanced "+name);check(g.outside==0,"nothing outside the console frame "+name+": "+g.firstOutside);
  if(name!=null){java.nio.file.Path p=java.nio.file.Path.of("docs/ai/assets/ecs",name+".png");java.nio.file.Files.createDirectories(p.getParent());javax.imageio.ImageIO.write(g.image,"png",p.toFile());}
  return g;}
 static EcsHot hotAt(MissileWarningScreen s,java.util.function.Predicate<EcsHot> f)throws Exception{for(EcsHot h:hots(s))if(f.test(h))return h;return null;}
 static Object lastCmd(){var l=Ecs2Network.toServer;return l.isEmpty()?null:l.get(l.size()-1);}
 public static void main(String[] args)throws Exception{
  BlockPos console=BlockPos.ZERO;var menu=new MissileWarningMenu(1,console);var s=new MissileWarningScreen(menu,null,Component.literal("ECS"));
  UUID asm=new UUID(0x1A2B000000000000L,1),cm=new UUID(0x3C4D000000000000L,2),agm=new UUID(0x5E6F000000000000L,3),shell=new UUID(0x7A8B000000000000L,4),jet=Ecs2Station.airId(42),uav=Ecs2Station.airId(77),bomb=new UUID(0x9C0D000000000000L,5),old=new UUID(0xAE1F000000000000L,6);
  List<MissileWarningTrack> tracks=List.of(
   new MissileWarningTrack(shell,new Vec3(90,72,40),new Vec3(-5,0,-2),98,"SHELL",1.2,true,3,(byte)0,0),
   new MissileWarningTrack(asm,new Vec3(240,66,-160),new Vec3(-6,0,4),288,"ASM",2.4,true,6,(byte)2,0),
   new MissileWarningTrack(cm,new Vec3(-330,90,210),new Vec3(5,0,-3),391,"CM",3.9,true,12,(byte)0,2),
   new MissileWarningTrack(agm,new Vec3(380,140,320),new Vec3(-4,-1,-3),497,"AGM",6.2,true,20,(byte)0,4),
   new MissileWarningTrack(bomb,new Vec3(-60,240,-150),new Vec3(0.4,-3,1),168,"PGM",4.1,true,9,(byte)0,6),
   new MissileWarningTrack(uav,new Vec3(-140,95,-90),new Vec3(1,0,0.6),168,"UAV",12,true,30,(byte)0,1),
   new MissileWarningTrack(jet,new Vec3(620,260,-700),new Vec3(-9,0,8),970,"AIR",15,true,60,(byte)0,3),
   new MissileWarningTrack(old,new Vec3(-500,80,-420),new Vec3(2,0,2),650,"ASM",-1,false,300,(byte)4,60));
  var stock=List.of(new EcsWeaponStock("radaraddon:portableantimissilemissile","item.radaraddon.portableantimissilemissile",12,8));
  var doctrine=new EcsDoctrine();
  List<EcsFrameTrack> notes=List.of(
   new EcsFrameTrack(shell,EcsThreatClass.SHELL.code,62,EcsRejectReason.GUN_LAYER.code,EcsShooterKind.CIWS.bit(),EcsShooterKind.CIWS.bit(),0,0),
   new EcsFrameTrack(asm,EcsThreatClass.ANTI_SHIP.code,139,EcsRejectReason.WAIT_RESULT.code,EcsShooterKind.VLS.bit()|EcsShooterKind.CIWS.bit(),EcsShooterKind.VLS.bit(),1,1),
   new EcsFrameTrack(cm,EcsThreatClass.CRUISE.code,121,EcsRejectReason.PENDING.code,EcsShooterKind.VLS.bit(),0,2,0),
   new EcsFrameTrack(agm,EcsThreatClass.AIR_TO_GROUND.code,98,EcsRejectReason.OUT_OF_ZONE.code,0,0,3,0),
   new EcsFrameTrack(bomb,EcsThreatClass.GUIDED_BOMB.code,84,EcsRejectReason.INCOMPATIBLE.code,EcsShooterKind.CIWS.bit(),0,1,0),
   new EcsFrameTrack(uav,EcsThreatClass.DRONE.code,58,EcsRejectReason.GUN_LAYER.code,EcsShooterKind.RCWS.bit(),EcsShooterKind.RCWS.bit(),-1,0),
   new EcsFrameTrack(jet,EcsThreatClass.AIRCRAFT.code,77,EcsRejectReason.PENDING.code,EcsShooterKind.FLEET_SAM.bit(),0,4,0),
   new EcsFrameTrack(old,EcsThreatClass.ANTI_SHIP.code,90,EcsRejectReason.STALE.code,0,0,-1,0));
  List<EcsFrameCard> cards=List.of(new EcsFrameCard(cm,EcsShooterKind.VLS.code,-1,EcsThreatClass.CRUISE.code,30,200,false),
   new EcsFrameCard(jet,EcsShooterKind.FLEET_SAM.code,2,EcsThreatClass.AIRCRAFT.code,90,200,true),
   new EcsFrameCard(shell,EcsShooterKind.CIWS.code,-1,EcsThreatClass.SHELL.code,10,0,false));
  List<EcsShooterState> shooters=new ArrayList<>();
  for(int i=0;i<4;i++)shooters.add(new EcsShooterState(i,EcsShooterKind.VLS,100+i,"VLS",-6+i*4,2,-14,i==1?0:2,2,i==1?24:0,0,100,i!=3,0,false,30,400,null));
  shooters.add(new EcsShooterState(4,EcsShooterKind.FLEET_SAM,200,"ESSM",-4,2,10,6,8,0,0,100,true,0,false,400,4800,null));
  shooters.add(new EcsShooterState(5,EcsShooterKind.FLEET_SAM,201,"SM6",4,2,12,0,4,30,1,50,true,0,true,1200,9000,null));
  shooters.add(new EcsShooterState(6,EcsShooterKind.CIWS,300,"CIWS",8,4,-4,240,240,0,0,100,true,-60,true,0,180,shell));
  shooters.add(new EcsShooterState(7,EcsShooterKind.CIWS,301,"CIWS",-8,4,6,90,96,0,0,20,true,120,false,0,180,null));
  shooters.add(new EcsShooterState(8,EcsShooterKind.RCWS,400,"RCWS-30",0,6,0,80,80,0,0,100,true,200,false,0,200,uav));
  List<EcsFrameInterceptor> icpt=List.of(new EcsFrameInterceptor(asm,EcsShooterKind.VLS.code,120,40,-60,6,-3,true,180,-120));
  List<EcsFlash> flashes=List.of(new EcsFlash(EcsLogCode.HIT,-120,30,140,100),new EcsFlash(EcsLogCode.LOST,210,20,90,98));
  List<EcsLogEntry> log=new ArrayList<>();long t0=1000;
  EcsLogCode[] codes={EcsLogCode.DETECT,EcsLogCode.RECOMMEND,EcsLogCode.AUTO_FIRE,EcsLogCode.GUN_ENGAGE,EcsLogCode.HIT,EcsLogCode.CONFIRMED,EcsLogCode.MISS,EcsLogCode.LOST,EcsLogCode.TIMEOUT_FIRE,EcsLogCode.VETO,EcsLogCode.MODE,EcsLogCode.DOCTRINE};
  for(int i=0;i<codes.length;i++)log.add(new EcsLogEntry(t0+i*13,codes[i],i%4,i%7,"1A2B",codes[i]==EcsLogCode.MODE?2:1));
  long[] stats={14,3,9,2,9,4,2,2,1,64};
  int[] tally=new int[25];tally[EcsRejectReason.OUT_OF_ZONE.code]=31;tally[EcsRejectReason.WAIT_RESULT.code]=18;tally[EcsRejectReason.PENDING.code]=9;tally[EcsRejectReason.RESERVE.code]=4;tally[EcsRejectReason.INCOMPATIBLE.code]=3;
  List<EcsAntennaOption> ants=List.of(new EcsAntennaOption(new BlockPos(4,70,4).asLong(),"SEA-01",6,1800,0,true,true,false,true,false,EcsAntennaPick.score(true,true,false,true,1800,0,6),0),
   new EcsAntennaOption(new BlockPos(10,72,-8).asLong(),"SEA-02",14,900,2,true,false,false,true,false,-1,EcsAntennaPick.NO_FEED),
   new EcsAntennaOption(new BlockPos(60,64,60).asLong(),"PORT-1",85,2600,1,false,true,true,true,false,-1,EcsAntennaPick.BUSY));
  Ecs2Frame frame=new Ecs2Frame(doctrine.encode(),ApsMode.SEMI.ordinal(),true,notes,cards,shooters,icpt,flashes,log,stats,tally,ants,77);
  {// destroyer, bow toward +local X, 25 deg off east: deck 3, forward gun deck, bridge 9, mast 14, funnel/hangar 7
   int hc=56,hr=16;byte[] hh=new byte[hc*hr];
   for(int j=0;j<hr;j++)for(int i=0;i<hc;i++){double c=Math.abs(j-7.5);double half=i<4?5.5+i*0.5:i>40?7.5*Math.sqrt(Math.max(0,(56-i)/16.0)):7.5;if(c>half)continue;int h=3;
    if(i>=30&&i<=37&&c<4.5)h=9;if(i>=33&&i<=34&&c<1)h=14;if(i>=14&&i<=24&&c<4)h=7;if(i>=18&&i<=20&&c<1.6)h=11;if(i>=44&&i<=47&&c<2)h=5;hh[j*hc+i]=(byte)h;}
   double a=Math.toRadians(25),ux=Math.cos(a),uz=Math.sin(a),vx=-Math.sin(a),vz=Math.cos(a);
   frame=frame.withHull(new EcsHullPlan(hc,hr,1f,(float)(-28*ux-8*vx),-2f,(float)(-28*uz-8*vz),(float)ux,(float)uz,(float)vx,(float)vz,hh));
   // weapons on the hull (local x along the bow, local z across): VLS x4 fore, ESSM/SM6 aft, CIWS on the bridge wing and the stern, RCWS amidships
   double[][] at={{12,-1.2},{13.6,-1.2},{12,1.2},{13.6,1.2},{-16,-2},{-16,2},{9,4.5},{-25,0},{-2,-5.5}};double[] y={1,1,1,1,1,1,7,2,1};
   for(int i=0;i<shooters.size()&&i<at.length;i++){var o=shooters.get(i);double lx=at[i][0],lz=at[i][1];
    shooters.set(i,new EcsShooterState(o.index(),o.kind(),o.key(),o.label(),lx*ux+lz*vx,y[i],lx*uz+lz*vz,o.ready(),o.loaded(),o.cooldown(),o.inFlight(),o.health(),o.enabled(),o.yawDeg(),o.firing(),o.minRange(),o.maxRange(),o.target()));}
   frame=new Ecs2Frame(frame.doctrine(),frame.mode(),frame.customSaved(),frame.tracks(),frame.cards(),shooters,frame.interceptors(),frame.flashes(),frame.log(),frame.stats(),frame.tally(),frame.antennas(),frame.logSeq(),frame.hull());}
  {// ECS-UI masking + grid inverse on the destroyer fixture: stern CIWS (#8, local x -25, gun at y 2) sees the bridge
   // (top -2+9=7 > 2.6) toward the bow (bearing 115) and open sea astern (295); the bridge-wing CIWS (#7, y 7) clears the bridge (7 < 7.6)
   var hp=frame.hull();boolean[] m8=EcsDeployPlan.mask(hp,frame.shooters().get(7)),m7=EcsDeployPlan.mask(hp,frame.shooters().get(6));
   check(m8[115/5]&&!m8[295/5],"stern CIWS: bow sector masked by the superstructure, stern sector clear");
   var g7=frame.shooters().get(6);var high=new EcsShooterState(g7.index(),g7.kind(),g7.key(),g7.label(),g7.x(),20,g7.z(),1,1,0,0,100,true,0,false,0,180,null);
   boolean anyHigh=false;for(boolean b:EcsDeployPlan.mask(hp,high))anyHigh|=b;int n7=0;for(boolean b:m7)if(b)n7++;
   check(!anyHigh&&n7>0,"a gun above every deck is never masked; at bridge-wing height the mast and funnel mask it ("+n7+" bins)");
   double[] gc=hp.gridAt(hp.worldX(10.5,3.5),hp.worldZ(10.5,3.5));check(Math.abs(gc[0]-10.5)<1e-3&&Math.abs(gc[1]-3.5)<1e-3,"hull grid inverse");
   check(hp.heightAt(hp.worldX(33.5,7.5),hp.worldZ(33.5,7.5))==14&&hp.heightAt(hp.worldX(-3,-3),hp.worldZ(-3,-3))==0,"heightAt: mast 14, outside 0");}
  Ecs2ClientState.frame(console,frame);
  for(int[] wh:new int[][]{{1280,720},{854,480},{460,320},{320,240}}){
   s.width=wh[0];s.height=wh[1];init(s);
   s.receive(new MissileWarningDataPacket(console,Vec3.ZERO,tracks,1000,ApsMode.SEMI.ordinal(),8,4,true,EcsSensorState.ACTIVE,new BlockPos(4,70,4),"SEA-01",new Vec3(4,70,4),900,35,stock));
   String[] names={"situation","doctrine","weapons","antenna","log"};
   for(int p=0;p<5;p++){page(s,p);paint(s,"ecs2-"+names[p]+"-"+wh[0]);}
   {Field pm=MissileWarningScreen.class.getDeclaredField("planMode");pm.setAccessible(true);pm.setInt(s,EcsDeployPlan.MODE_RANGE);page(s,2);paint(s,"ecs2-weapons-range-"+wh[0]);pm.setInt(s,EcsDeployPlan.MODE_HULL);}
   page(s,0);
  }
  // ---- input at 854x480
  s.width=854;s.height=480;init(s);page(s,0);paint(s,null);EcsLayout l=EcsLayout.fit(854,480);
  EcsHot row=hotAt(s,h->h.click()!=null&&h.x()==l.sideX()+1);check(row!=null,"ladder rows are clickable");
  int before=Ecs2Network.toServer.size()+RadarAddonNetwork.sent.size();s.mouseClicked(row.x()+5,row.y()+5,0);
  check(get(s,"selected")!=null&&before==Ecs2Network.toServer.size()+RadarAddonNetwork.sent.size(),"ladder click selects only");
  paint(s,null);
  List<EcsHot> small=new ArrayList<>();for(EcsHot h:hots(s))if(h.h()==9&&h.x()>=l.sideX())small.add(h);
  check(small.size()==9,"three cards x confirm/reassign/veto ("+small.size()+")");
  s.mouseClicked(small.get(0).x()+2,small.get(0).y()+2,0);var c0=(Ecs2CommandPacket)lastCmd();check(c0.op==Ecs2CommandPacket.CONFIRM&&c0.target.equals(cm),"card confirm");
  s.mouseClicked(small.get(2).x()+2,small.get(2).y()+2,0);check(((Ecs2CommandPacket)lastCmd()).op==Ecs2CommandPacket.VETO,"card veto");
  s.mouseClicked(small.get(1).x()+2,small.get(1).y()+2,0);var re=(Ecs2CommandPacket)lastCmd();check(re.op==Ecs2CommandPacket.REASSIGN&&re.arg==EcsShooterKind.CIWS.code,"reassign VLS -> CIWS for a missile");
  EcsButton all=(EcsButton)get(s,"confirmAll");check(all.active&&all.urgent,"confirm-all armed and blinking with pending cards");
  s.mouseClicked(all.getX()+3,all.getY()+3,0);check(((Ecs2CommandPacket)lastCmd()).op==Ecs2CommandPacket.CONFIRM_ALL,"confirm all");
  s.keyPressed(32,0,0);check(((Ecs2CommandPacket)lastCmd()).op==Ecs2CommandPacket.CONFIRM_ALL,"space = confirm all");
  @SuppressWarnings("unchecked") List<EcsButton> modes=(List<EcsButton>)get(s,"modes");
  s.mouseClicked(modes.get(3).getX()+3,modes.get(3).getY()+3,0);var mc=(Ecs2CommandPacket)lastCmd();check(mc.op==Ecs2CommandPacket.SET_MODE&&mc.arg==ApsMode.AUTO.ordinal(),"auto mode key");
  // doctrine
  page(s,1);paint(s,null);
  EcsHot cell=null;for(EcsHot h:hots(s))if(h.h()==10){cell=h;break;}check(cell!=null,"matrix cells");
  s.mouseClicked(cell.x()+2,cell.y()+2,0);var dc=(Ecs2CommandPacket)lastCmd();check(dc.op==Ecs2CommandPacket.SET_DOCTRINE&&dc.array.length==EcsDoctrine.LENGTH,"matrix click sends the doctrine");
  var dd=EcsDoctrine.decode(dc.array);check(dd.preset==EcsDoctrine.PRESET_CUSTOM&&dd.response(EcsThreatClass.ANTI_SHIP)==EcsResponse.IGNORE,"edited cell -> custom preset");
  EcsHot slider=null;for(EcsHot h:hots(s))if(h.drag()!=null){slider=h;break;}check(slider!=null,"zone sliders");
  int n0=Ecs2Network.toServer.size();s.mouseClicked(slider.x()+slider.w()/2,slider.y()+4,0);s.mouseDragged(slider.x()+slider.w()/4,slider.y()+4,0,-20,0);
  check(Ecs2Network.toServer.size()==n0,"dragging does not flood the server");s.mouseReleased(slider.x()+slider.w()/4,slider.y()+4,0);
  var sc=(Ecs2CommandPacket)lastCmd();check(sc.op==Ecs2CommandPacket.SET_DOCTRINE&&EcsDoctrine.decode(sc.array).outerR<doctrine.outerR,"slider release sends the new outer zone");
  EcsHot preset=null;for(EcsHot h:hots(s))if(h.h()==12&&h.y()<l.bodyY()+20){preset=h;break;}
  s.mouseClicked(preset.x()+2,preset.y()+2,0);check(((Ecs2CommandPacket)lastCmd()).op==Ecs2CommandPacket.PRESET,"preset key");
  // weapons
  page(s,2);paint(s,null);EcsHot wcell=null;for(EcsHot h:hots(s))if(h.h()==46){wcell=h;break;}check(wcell!=null,"weapon cells");
  s.mouseClicked(wcell.x()+3,wcell.y()+3,0);var tc=(Ecs2CommandPacket)lastCmd();check(tc.op==Ecs2CommandPacket.TOGGLE_SHOOTER&&tc.key==100,"weapon cell toggles that launcher");
  // antenna
  page(s,3);paint(s,null);EcsButton best=(EcsButton)get(s,"bindBest");check(best.visible&&best.active,"one-click bind offered");
  s.mouseClicked(best.getX()+3,best.getY()+3,0);check(((Ecs2CommandPacket)lastCmd()).op==Ecs2CommandPacket.BIND_RECOMMENDED,"one-click bind");
  // log
  page(s,4);GuiGraphics lg=paint(s,null);check(lg.texts>20,"log and statistics painted");
  System.out.println("PASS ECS-2 screen "+checks+" assertions; 3 sizes x 5 pages painted in-bounds (AWT fixture, not Minecraft)");
 }
}
'''


def tree():
    f = screen.tree()
    f['net/minecraft/client/gui/GuiGraphics.java'] = 'package net.minecraft.client.gui;\n' + GG
    return f


if __name__ == "__main__":
    f = tree()
    f['Ecs2ScreenHarness.java'] = HARNESS
    r = base.run(f, 'Ecs2ScreenHarness')
    out = "\n".join(x for x in (r.stdout + r.stderr).splitlines() if "Picked up" not in x)
    print(out[-3000:])
    sys.exit(r.returncode)
