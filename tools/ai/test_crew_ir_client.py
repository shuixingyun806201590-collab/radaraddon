"""Actual crew IR client input, stale-state gates and HUD calls; explicit MC/input/drawing doubles."""
from pathlib import Path
import subprocess,tempfile
from test_crew_ir import S as BASE,SRC,P

S={k:v for k,v in BASE.items() if k in [
    'net/minecraft/world/phys/Vec3.java','net/minecraft/network/FriendlyByteBuf.java',
    'net/minecraftforge/network/NetworkEvent.java','net/minecraftforge/eventbus/api/SubscribeEvent.java',P+'network/SafeClientDispatch.java']}
def stub(name,body):S[name+'.java']='package '+name.rsplit('/',1)[0].replace('/','.')+';\n'+body
stub('net/minecraft/world/level/Level','public class Level {public long tick=100;public long getGameTime(){return tick;}}')
stub('net/minecraft/network/chat/Component','''public record Component(String text){public static Component translatable(String s,Object...args){return new Component(s);}public String getString(){return text;}}''')
stub('net/minecraft/client/Minecraft','''public class Minecraft {
 public static final Minecraft INSTANCE=new Minecraft();public static Minecraft getInstance(){return INSTANCE;}
 public net.minecraft.world.level.Level level=new net.minecraft.world.level.Level();public Object screen;public final Options options=new Options();public final Font font=new Font();
 public static class Options{public boolean hideGui;}public static class Font{public int width(String s){return s.length()*5;}public String plainSubstrByWidth(String s,int w){return s;}}}''')
stub('net/minecraft/client/gui/GuiGraphics','''public class GuiGraphics {
 public int fills,strings;public int guiWidth(){return 640;}public int guiHeight(){return 360;}public void fill(int a,int b,int c,int d,int color){fills++;if(c<a||d<b)throw new AssertionError("inverted rectangle");}
 public void drawString(Object font,String text,int x,int y,int color,boolean shadow){strings++;}}''')
stub('net/minecraftforge/api/distmarker/Dist','public enum Dist {CLIENT,DEDICATED_SERVER}')
stub('net/minecraftforge/fml/common/Mod','public @interface Mod {public @interface EventBusSubscriber {String modid();net.minecraftforge.api.distmarker.Dist value();}}')
stub('net/minecraftforge/event/TickEvent','public class TickEvent {public enum Phase{START,END}public static class ClientTickEvent {public Phase phase=Phase.END;}}')
stub('net/minecraftforge/client/event/ClientPlayerNetworkEvent','public class ClientPlayerNetworkEvent {public static class LoggingOut {}}')
stub('net/minecraftforge/client/event/RenderGuiEvent','public class RenderGuiEvent {public record Post(net.minecraft.client.gui.GuiGraphics graphics){public net.minecraft.client.gui.GuiGraphics getGuiGraphics(){return graphics;}}}')
stub(P+'crew/client/CrewGunView','public class CrewGunView {public static final Status STATUS=new Status();public static Status status(){return STATUS;}public static class Status{public long weaponEpoch=8;}}')
stub(P+'crew/client/CrewOpticalClient','public class CrewOpticalClient {public static boolean open;public static boolean active(){return open;}public static boolean inputOwned(){return open||com.yourname.radaraddon.client.LaserPodClientController.isActive;}}')
stub(P+'client/LaserPodClientController','public class LaserPodClientController {public static boolean isActive;}')
stub(P+'crew/client/CrewWeaponsClient','''public class CrewWeaponsClient {
 public static long vehicle=1;public static int sent,action;public static long ship(){return vehicle;}public static void tool(int a){sent++;action=a;}
 public record ListData(long epoch,com.yourname.radaraddon.crew.CrewWeaponTools tools){}public static ListData data=new ListData(8,new com.yourname.radaraddon.crew.CrewWeaponTools(128,0));public static ListData list(){return data;}}''')
stub(P+'crew/client/CrewGunKeys','''public class CrewGunKeys {public static final Key IR_SEARCH=new Key();public static class Key {
 public boolean down;public int clicks;public boolean isDown(){return down;}public boolean consumeClick(){if(clicks==0)return false;clicks--;return true;}
 public net.minecraft.network.chat.Component getTranslatedKeyMessage(){return new net.minecraft.network.chat.Component("I");}}}''')
stub(P+'client/hmd/HudWorldProjector','''public class HudWorldProjector {public static net.minecraft.world.phys.Vec3 point;public static int[] projectOnScreen(Object mc,net.minecraft.world.phys.Vec3 world,int w,int h){point=world;return new int[]{320,180};}}''')

TEST='''package com.yourname.radaraddon.crew.client;
import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.client.hmd.HudWorldProjector;import net.minecraft.client.*;import net.minecraft.world.phys.*;
public class CrewIrClientTest {
 static int checks;static void ok(boolean v,String why){checks++;if(!v)throw new AssertionError(why);}static void tick(){CrewIrClient.tick(new net.minecraftforge.event.TickEvent.ClientTickEvent());}
 static CrewIrStatePacket packet(long ship,long epoch,boolean on){return new CrewIrStatePacket(ship,epoch,on,0,.75f,new Vec3(10,20,30),new Vec3(1,0,0));}
 public static void main(String[]args){
  var mc=Minecraft.getInstance();var key=CrewGunKeys.IR_SEARCH;var p=packet(1,8,true);CrewIrClient.receive(p);ok(CrewIrClient.state()==p,"same vehicle/epoch accepts actual state");
  CrewIrClient.receive(packet(2,8,true));CrewIrClient.receive(packet(1,9,true));ok(CrewIrClient.state()==p,"wrong vehicle and old/new epoch cannot replace state");
  mc.level.tick+=13;ok(CrewIrClient.state()==null,"lost server heartbeat expires green indication");CrewIrClient.receive(p);mc.level.tick--;ok(CrewIrClient.state()==null,"backwards time invalidates picture");
  CrewIrClient.receive(p);long oldTime=mc.level.tick;mc.level=new net.minecraft.world.level.Level();mc.level.tick=oldTime;ok(CrewIrClient.state()==null,"another world cannot reuse same vehicle id");
  CrewIrClient.receive(p);CrewGunView.STATUS.weaponEpoch=9;ok(CrewIrClient.state()==null,"switch weapon drops old picture");CrewGunView.STATUS.weaponEpoch=8;
  CrewWeaponsClient.vehicle=-1;tick();CrewWeaponsClient.vehicle=1;ok(CrewIrClient.state()==null,"leave seat drops picture");
  key.down=true;key.clicks=2;tick();ok(CrewWeaponsClient.sent==1&&CrewWeaponsClient.action==128&&key.clicks==0,"I held edge sends only search operation");tick();ok(CrewWeaponsClient.sent==1,"holding key cannot repeat toggles");
  key.down=false;tick();CrewOpticalClient.open=true;key.down=true;key.clicks=1;tick();ok(CrewWeaponsClient.sent==1&&key.clicks==0,"I belongs to EO while optical active");
  CrewOpticalClient.open=false;tick();ok(CrewWeaponsClient.sent==1,"EO-held key never queues a later search toggle");key.down=false;tick();
  com.yourname.radaraddon.client.LaserPodClientController.isActive=true;key.down=true;tick();ok(CrewWeaponsClient.sent==1,"native non-crew EO camera also owns I");key.down=false;tick();com.yourname.radaraddon.client.LaserPodClientController.isActive=false;
  mc.screen=new Object();key.down=true;tick();mc.screen=null;tick();ok(CrewWeaponsClient.sent==1,"menu-held edge is consumed");key.down=false;tick();key.down=true;tick();ok(CrewWeaponsClient.sent==2,"fresh press after menu works");
  CrewIrClient.receive(p);var g=new net.minecraft.client.gui.GuiGraphics();CrewIrClient.render(new net.minecraftforge.client.event.RenderGuiEvent.Post(g));
  ok(g.strings==1&&g.fills==7&&HudWorldProjector.point.x==1010&&HudWorldProjector.point.y==20,"HUD projects actual measured axis from actual source");
  CrewOpticalClient.open=true;CrewIrClient.render(new net.minecraftforge.client.event.RenderGuiEvent.Post(g));ok(g.strings==1,"EO view avoids overlapping IR HUD");CrewOpticalClient.open=false;
  CrewGunView.STATUS.weaponEpoch=99;CrewIrClient.render(new net.minecraftforge.client.event.RenderGuiEvent.Post(g));ok(g.strings==1,"stale weapon list cannot label new weapon");CrewGunView.STATUS.weaponEpoch=8;
  CrewIrClient.receive(packet(1,8,false));HudWorldProjector.point=null;CrewIrClient.render(new net.minecraftforge.client.event.RenderGuiEvent.Post(g));ok(HudWorldProjector.point==null,"disabled head draws no lock box");
  CrewIrClient.receive(new CrewIrStatePacket(1,8,true,0,Float.NaN,Vec3.ZERO,new Vec3(Double.NaN,0,0)));CrewIrClient.render(new net.minecraftforge.client.event.RenderGuiEvent.Post(g));ok(HudWorldProjector.point==null,"invalid vector never reaches projector");
  CrewIrClient.logout(new net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut());ok(CrewIrClient.state()==null,"disconnect clears sensor state");
  System.out.println("PASS "+checks+" actual crew IR input/HUD lifetime checks; explicit renderer and MC boundaries");
 }
}'''

def main():
    files={n:(SRC/(n+'.java')).read_text(encoding='utf-8') for n in ['crew/client/CrewIrClient','crew/CrewIrStatePacket','crew/CrewWeaponTools','guidance/aam/IrCaptureRules']}
    files['crew/client/CrewIrClientTest']=TEST
    with tempfile.TemporaryDirectory(prefix='crew-ir-client-') as tmp:
        out=Path(tmp);paths=[]
        for path,body in {**S,**{P+n+'.java':v for n,v in files.items()}}.items():
            p=out/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');paths.append(str(p))
        r=subprocess.run(['javac','-encoding','UTF-8','-d',str(out/'classes'),*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        cmd=['java','-cp',str(out/'classes'),'com.yourname.radaraddon.crew.client.CrewIrClientTest']
        r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
        name='crew/client/CrewIrClient';p=out/(P+name+'.java')
        for old,new in [('&&mc.level==world',''),('&&mc.level.getGameTime()-received<=12',''),('&&!optical()','')]:
            assert old in files[name];p.write_text(files[name].replace(old,new,1),encoding='utf-8')
            r=subprocess.run(['javac','-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),str(p)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
            r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(old,r.stderr)
            print('KILLED',old);p.write_text(files[name],encoding='utf-8')
            r=subprocess.run(['javac','-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),str(p)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr

if __name__=='__main__':main()
