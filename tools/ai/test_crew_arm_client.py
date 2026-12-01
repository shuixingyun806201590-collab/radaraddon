"""Actual crew ARM client input, world/epoch lifetime and measured-bearing HUD, with explicit UI doubles."""
from pathlib import Path
import subprocess,tempfile
from test_crew_ir_client import S as BASE,SRC,P
from test_crew_fixed_native import method
S=dict(BASE)
def stub(n,b):S[n+'.java']='package '+n.rsplit('/',1)[0].replace('/','.')+';\n'+b
S['net/minecraft/client/Minecraft.java']=S['net/minecraft/client/Minecraft.java'].replace('public Object screen;', 'public Object screen;public void setScreen(Object s){screen=s;}')
S[P+'crew/client/CrewGunKeys.java']=S[P+'crew/client/CrewGunKeys.java'].replace('IR_SEARCH','ARM_NEXT')
S[P+'crew/client/CrewWeaponsClient.java']=S[P+'crew/client/CrewWeaponsClient.java'].replace('CrewWeaponTools(128,0)','CrewWeaponTools(256,0)')
S[P+'crew/client/CrewWeaponsClient.java']=S[P+'crew/client/CrewWeaponsClient.java'].replace('tools){}','tools){public long ship(){return listShip;}}').replace('public static long vehicle=1;','public static long vehicle=1,listShip=1;')
stub(P+'client/screen/HeadTrackRenderer','public class HeadTrackRenderer {public static Object activeRadarPos,activeFcrPos;}')
stub(P+'crew/client/CrewWeaponToolsScreen','public class CrewWeaponToolsScreen {}')
stub(P+'crew/client/CrewArmScreen','public record CrewArmScreen(long ship,long epoch){}')
stub(P+'crew/CrewArmActionPacket','public record CrewArmActionPacket(long ship,long epoch,int action){public static final int QUERY=0,CYCLE=1,CLEAR=2;}')
stub(P+'crew/CrewNetwork','public class CrewNetwork {public static int sent;public static CrewArmActionPacket last;public static void sendToServer(CrewArmActionPacket p){sent++;last=p;}}')
stub(P+'crew/CrewArmHead','import net.minecraft.world.phys.Vec3;public class CrewArmHead {'+method((SRC/'crew/CrewArmHead.java').read_text(encoding='utf-8'),'public static boolean finite(')+'}')
TEST='''package com.yourname.radaraddon.crew.client;
import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.client.hmd.HudWorldProjector;import net.minecraft.client.*;import net.minecraft.world.phys.*;import java.util.*;
public class CrewArmClientTest {
 static int checks;static void ok(boolean v,String why){checks++;if(!v)throw new AssertionError(why);}static void tick(){CrewArmClient.tick(new net.minecraftforge.event.TickEvent.ClientTickEvent());}
 static CrewArmStatePacket packet(long ship,long epoch,boolean open){return new CrewArmStatePacket(ship,epoch,open,1,0,new Vec3(10,20,30),new Vec3(0,0,1),new Vec3(1,0,0),List.of(new CrewArmBearing(new Vec3(0,1,0),3)));}
 public static void main(String[]args){
  var mc=Minecraft.getInstance();var key=CrewGunKeys.ARM_NEXT;var p=packet(1,8,false);CrewArmClient.receive(p);ok(CrewArmClient.state()==p,"same world vehicle and epoch accepts picture");
  CrewArmClient.receive(packet(2,8,false));CrewArmClient.receive(packet(1,9,false));ok(CrewArmClient.state()==p,"foreign vehicle or epoch cannot overwrite");
  mc.level.tick+=21;ok(CrewArmClient.state()==null,"lost heartbeat expires lock display");CrewArmClient.receive(p);mc.level.tick--;ok(CrewArmClient.state()==null,"backwards clock invalidates picture");
  CrewArmClient.receive(p);long t=mc.level.tick;mc.level=new net.minecraft.world.level.Level();mc.level.tick=t;ok(CrewArmClient.state()==null,"same clock in other world cannot inherit picture");
  CrewArmClient.receive(p);CrewGunView.STATUS.weaponEpoch++;ok(CrewArmClient.state()==null,"weapon switch invalidates old picture");CrewGunView.STATUS.weaponEpoch--;
  key.down=true;key.clicks=2;tick();ok(CrewNetwork.sent==1&&CrewNetwork.last.action()==1&&key.clicks==0,"K edge sends action only");tick();ok(CrewNetwork.sent==1,"held key does not repeat");
  key.down=false;tick();CrewOpticalClient.open=true;key.down=true;tick();CrewOpticalClient.open=false;tick();ok(CrewNetwork.sent==1,"EO consumes held edge");
  key.down=false;tick();com.yourname.radaraddon.client.LaserPodClientController.isActive=true;key.down=true;tick();ok(CrewNetwork.sent==1,"original optical camera owns K");com.yourname.radaraddon.client.LaserPodClientController.isActive=false;
  key.down=false;tick();mc.screen=new Object();key.down=true;tick();mc.screen=null;tick();ok(CrewNetwork.sent==1,"menu edge not queued for later");
  CrewWeaponsClient.data=new CrewWeaponsClient.ListData(8,new CrewWeaponTools(128,0));key.down=false;tick();key.down=true;tick();ok(CrewNetwork.sent==1,"non ARM physical weapon has no action");CrewWeaponsClient.data=new CrewWeaponsClient.ListData(8,new CrewWeaponTools(256,0));
  key.down=false;tick();key.down=true;tick();ok(CrewNetwork.sent==2&&CrewNetwork.last.ship()==1&&CrewNetwork.last.epoch()==8,"fresh authoritative weapon epoch sent");
  CrewWeaponsClient.listShip=2;CrewArmClient.action(1);ok(CrewNetwork.sent==2,"stale list from other vehicle cannot trigger current weapon");CrewWeaponsClient.listShip=1;
  key.down=false;tick();com.yourname.radaraddon.client.screen.HeadTrackRenderer.activeRadarPos=new Object();key.down=true;tick();ok(CrewNetwork.sent==2,"airborne HUD owns shared K");com.yourname.radaraddon.client.screen.HeadTrackRenderer.activeRadarPos=null;
  key.down=false;tick();com.yourname.radaraddon.client.screen.HeadTrackRenderer.activeFcrPos=new Object();key.down=true;tick();ok(CrewNetwork.sent==2,"FCR HUD owns shared K");com.yourname.radaraddon.client.screen.HeadTrackRenderer.activeFcrPos=null;
  CrewArmClient.receive(packet(1,8,true));ok(mc.screen==null,"late open response cannot steal gameplay screen");mc.screen=new CrewWeaponToolsScreen();CrewArmClient.receive(packet(1,8,true));ok(mc.screen instanceof CrewArmScreen,"explicit operation opens receiver UI");mc.screen=null;
  CrewArmClient.receive(p);var g=new net.minecraft.client.gui.GuiGraphics();CrewArmClient.render(new net.minecraftforge.client.event.RenderGuiEvent.Post(g));
  ok(g.strings==4&&g.fills==13&&HudWorldProjector.point.x==1010&&HudWorldProjector.point.y==20,"HUD projects bearings from measured origin with no target range");
  CrewOpticalClient.open=true;CrewArmClient.render(new net.minecraftforge.client.event.RenderGuiEvent.Post(g));ok(g.strings==4,"EO hides overlapping ARM HUD");CrewOpticalClient.open=false;
  CrewGunView.STATUS.weaponEpoch++;CrewArmClient.render(new net.minecraftforge.client.event.RenderGuiEvent.Post(g));ok(g.strings==4,"stale weapon list hides display");CrewGunView.STATUS.weaponEpoch--;
  CrewArmClient.receive(new CrewArmStatePacket(1,8,false,0,-1,Vec3.ZERO,new Vec3(Double.NaN,0,0),null,List.of()));HudWorldProjector.point=null;CrewArmClient.render(new net.minecraftforge.client.event.RenderGuiEvent.Post(g));ok(HudWorldProjector.point==null,"invalid vectors never reach projection");
  CrewWeaponsClient.vehicle=-1;tick();CrewWeaponsClient.vehicle=1;ok(CrewArmClient.state()==null,"leaving seat clears state");
  CrewArmClient.receive(p);CrewArmClient.logout(new net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut());ok(CrewArmClient.state()==null,"logout clears state");
  System.out.println("PASS "+checks+" actual ARM client input/HUD lifetime checks; explicit MC and rendering boundaries");
 }
}'''
def main():
 files={n:(SRC/(n+'.java')).read_text(encoding='utf-8') for n in ['crew/client/CrewArmClient','crew/CrewArmStatePacket','crew/CrewArmBearing','crew/CrewWeaponTools']}
 files['crew/client/CrewArmClientTest']=TEST
 with tempfile.TemporaryDirectory(prefix='crew-arm-client-') as tmp:
  out=Path(tmp);paths=[]
  for path,body in {**S,**{P+n+'.java':v for n,v in files.items()}}.items():
   p=out/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');paths.append(str(p))
  def compile(paths):
   r=subprocess.run(['javac','-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
  compile(paths);cmd=['java','-cp',str(out/'classes'),'com.yourname.radaraddon.crew.client.CrewArmClientTest']
  r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
  name='crew/client/CrewArmClient';p=out/(P+name+'.java')
  for old,new in [('&&mc.level==world',''),('&&mc.level.getGameTime()-received<=20',''),('edge&&mc.screen==null&&!optical()','edge&&mc.screen==null')]:
   assert old in files[name];p.write_text(files[name].replace(old,new,1),encoding='utf-8');compile([str(p)])
   r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(old,r.stderr)
   print('KILLED',old);p.write_text(files[name],encoding='utf-8');compile([str(p)])
if __name__=='__main__':main()
