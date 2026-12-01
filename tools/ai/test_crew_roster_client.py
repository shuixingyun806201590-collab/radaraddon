"""Actual crew flight client/screen/icons with explicit engine, font, widgets and native-camera boundary doubles.
The native lifecycle is executed separately by test_crew_roster/test_crew_flight. Not a game acceptance test.
"""
from pathlib import Path
import base64,json,re,shutil,subprocess,tempfile
from test_crew_hud import S as BASE,SRC,P
from test_crew_roster import FILES as DATA,S as SERVER
S={k:BASE[k]for k in ['net/minecraft/world/phys/Vec3.java','net/minecraft/world/level/Level.java','net/minecraft/network/chat/Component.java','net/minecraft/client/gui/Font.java','net/minecraft/client/gui/GuiGraphics.java','com/mojang/blaze3d/vertex/PoseStack.java','net/minecraft/world/item/ItemStack.java',P+'crew/client/CrewGunKeys.java']}
def stub(path,body):S[path+'.java']='package '+path.rsplit('/',1)[0].replace('/','.')+';\n'+body
stub('net/minecraft/client/Minecraft','''public class Minecraft {
 public static final Minecraft INSTANCE=new Minecraft();public static Minecraft getInstance(){return INSTANCE;}
 public net.minecraft.world.level.Level level=new net.minecraft.world.level.Level();public Player player=new Player();public net.minecraft.client.gui.screens.Screen screen;
 public final net.minecraft.client.gui.Font font=new net.minecraft.client.gui.Font();public int width=640,height=360;
 public void setScreen(net.minecraft.client.gui.screens.Screen s){if(screen!=null)screen.removed();screen=s;if(s!=null)s.init(this,width,height);}
 public static class Player{public int messages;public void displayClientMessage(net.minecraft.network.chat.Component c,boolean action){messages++;}}
}''')
stub('net/minecraft/client/gui/components/Tooltip','public record Tooltip(net.minecraft.network.chat.Component text){public static Tooltip create(net.minecraft.network.chat.Component c){return new Tooltip(c);}}')
stub('net/minecraft/client/gui/components/Button','''public class Button {
 public boolean active=true;public int x,y,w,h;public net.minecraft.network.chat.Component label;public java.util.function.Consumer<Button> action;
 public static Builder builder(net.minecraft.network.chat.Component c,java.util.function.Consumer<Button> a){return new Builder(c,a);}
 public void setTooltip(Tooltip t){}public void click(){if(active)action.accept(this);}
 public static class Builder {final Button b=new Button();Builder(net.minecraft.network.chat.Component c,java.util.function.Consumer<Button> a){b.label=c;b.action=a;}
 public Builder bounds(int x,int y,int w,int h){b.x=x;b.y=y;b.w=w;b.h=h;return this;}public Button build(){return b;}}
}''')
stub('net/minecraft/client/gui/screens/Screen','''public class Screen {
 public int width,height;protected net.minecraft.client.Minecraft minecraft;protected net.minecraft.client.gui.Font font;
 protected final net.minecraft.network.chat.Component title;public final java.util.List<net.minecraft.client.gui.components.Button> widgets=new java.util.ArrayList<>();
 public Screen(net.minecraft.network.chat.Component t){title=t;}public void init(net.minecraft.client.Minecraft mc,int w,int h){minecraft=mc;font=mc.font;width=w;height=h;init();}
 protected void init(){}protected void clearWidgets(){widgets.clear();}protected net.minecraft.client.gui.components.Button addRenderableWidget(net.minecraft.client.gui.components.Button b){widgets.add(b);return b;}
 public void tick(){}public boolean isPauseScreen(){return false;}public void onClose(){}public void removed(){}public void renderBackground(net.minecraft.client.gui.GuiGraphics g){}
 public void render(net.minecraft.client.gui.GuiGraphics g,int x,int y,float partial){for(var b:widgets){g.fill(b.x,b.y,b.x+b.w,b.y+b.h,b.active?0xFF3D5549:0xFF303736);g.drawCenteredString(font,b.label,b.x+b.w/2,b.y+5,b.active?0xFFCFDBD3:0xFF79817D);}}
}''')
S['net/minecraft/client/gui/GuiGraphics.java']=S['net/minecraft/client/gui/GuiGraphics.java'].replace('public final int w,h;', '''public final java.util.List<String> calls=new java.util.ArrayList<>();public final int w,h;
 public void drawString(net.minecraft.client.gui.Font f,net.minecraft.network.chat.Component c,int x,int y,int color,boolean shadow){drawString(f,c.getString(),x,y,color,shadow);}
 public void drawCenteredString(net.minecraft.client.gui.Font f,net.minecraft.network.chat.Component c,int x,int y,int color){drawString(f,c.getString(),x-f.width(c.getString())/2,y,color,false);}
''').replace('rect.add(new int[]{a,b,c,d,color});','calls.add("R "+a+" "+b+" "+c+" "+d+" "+color);rect.add(new int[]{a,b,c,d,color});').replace('text.add(s);','calls.add("T "+x+" "+y+" "+color+" "+java.util.Base64.getEncoder().encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));text.add(s);')
stub(P+'crew/client/CrewCombatHud','public class CrewCombatHud {public static long current=1;public static long ship(){return current;}}')
stub(P+'crew/client/CrewCombatPanel','public class CrewCombatPanel {public static final int GOOD=0xFF91CBA1,TEXT=0xFFE0E7DE,DIM=0xFF98A8A0,WAIT=0xFFD0B978;}')
stub(P+'crew/client/CrewWeaponScreen','public class CrewWeaponScreen extends net.minecraft.client.gui.screens.Screen {public CrewWeaponScreen(long s){super(net.minecraft.network.chat.Component.literal("Weapons"));}}')
stub(P+'crew/CrewFlightOrigins','public class CrewFlightOrigins {public static final java.util.UUID INITIAL=new java.util.UUID(0,0);}')
stub(P+'crew/CrewNetwork','public class CrewNetwork {public static final java.util.List<CrewFlightPacket> sent=new java.util.ArrayList<>();public static void sendToServer(CrewFlightPacket p){sent.add(p);}}')
stub(P+'network/MissileChaseCamPacket','public class MissileChaseCamPacket {public static final byte START=0,HEARTBEAT=1,STOP=2;}')
S[P+'network/MissileChaseStatePacket.java']=SERVER[P+'network/MissileChaseStatePacket.java']
stub(P+'client/MitlFlightSlot','public record MitlFlightSlot(int entityId,java.util.UUID id,String name,long time){}')
stub(P+'client/MissileChaseCamController','''public class MissileChaseCamController {
 public static java.util.UUID watched;public static int entered,poses,legacy;public static com.yourname.radaraddon.network.MissileChaseStatePacket last;
 public static java.util.UUID watchingUuid(){return watched;}
 public static void enterSlot(MitlFlightSlot s,boolean b){com.yourname.radaraddon.crew.client.CrewFlightClient.nativeEntry();watched=s.id();entered++;if(!com.yourname.radaraddon.crew.client.CrewFlightClient.nativePacket(com.yourname.radaraddon.network.MissileChaseCamPacket.START))legacy++;}
 public static void onServerState(com.yourname.radaraddon.network.MissileChaseStatePacket p){poses++;last=p;}
}''')
FILES={P+n+'.java':(SRC/(n+'.java')).read_text(encoding='utf-8')for n in ['crew/client/CrewFlightClient','crew/client/CrewFlightScreen','crew/client/CrewHudIcons']}
for name in ['CrewFlightPacket','CrewFlightPagePacket','CrewFlightEnterPacket','CrewFlightPosePacket','CrewFlightOption']:FILES[P+'crew/'+name+'.java']=DATA[P+'crew/'+name+'.java']
TEST='''package com.yourname.radaraddon.crew.client;
import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.client.*;import com.yourname.radaraddon.network.*;import net.minecraft.client.*;import net.minecraft.client.gui.*;import net.minecraft.network.chat.*;import net.minecraft.world.phys.*;import java.util.*;
public class CrewRosterClientTest {
 static int checks;static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}static UUID id=new UUID(1,2);
 static CrewFlightPacket last(){return CrewNetwork.sent.get(CrewNetwork.sent.size()-1);}
 static CrewFlightEnterPacket entry(long token){return new CrewFlightEnterPacket(1,token,id,55,Component.literal("空射重型高爆巡航导弹"),new Vec3(45,80,900),30,20);}
 static CrewFlightPagePacket page(long token,int page){var rows=new ArrayList<CrewFlightOption>();for(int i=0;i<6;i++)rows.add(new CrewFlightOption(new UUID(0,page*6+i+1),Component.literal("空射中型集束巡航导弹"),1234+i*65,230+i,i==4?1:i==5?2:0));return new CrewFlightPagePacket(1,token,page,25,rows);}
 static CrewFlightScreen open(){var s=new CrewFlightScreen(1);Minecraft.getInstance().setScreen(s);return s;}
 public static void main(String[]args)throws Exception {
  for(String line:java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[0]))){String[] pair=line.split("\\t",-1);Component.LANG.put(pair[0],new String(Base64.getDecoder().decode(pair[1]),java.nio.charset.StandardCharsets.UTF_8));}
  var mc=Minecraft.getInstance();var s=open();long query=last().request();CrewFlightClient.receive(page(query-1,0));ok(s.widgets.size()==3,"stale response cannot populate screen");
  CrewFlightClient.receive(page(query,0));ok(s.widgets.size()==9,"six real row buttons plus paging and back");
  ok(!s.widgets.get(4).active&&!s.widgets.get(5).active&&s.widgets.get(0).active,"range and unsupported rounds remain visible but disabled");
  for(int[] size:new int[][]{{320,240},{426,240},{640,360}}){mc.width=size[0];mc.height=size[1];s.init(mc,size[0],size[1]);CrewFlightClient.receive(page(last().request(),2));var g=new GuiGraphics(size[0],size[1]);s.render(g,0,0,0);ok(g.text.stream().anyMatch(t->t.startsWith("13.")),"third page is reachable beyond personal twelve");for(var b:s.widgets)ok(b.x>=0&&b.y>=0&&b.x+b.w<=size[0]&&b.y+b.h<=size[1],"actual widgets stay on screen");if(args.length>1)java.nio.file.Files.write(java.nio.file.Path.of(args[1],"roster-"+size[0]+".draw"),g.calls);}
  s.widgets.get(0).click();var watch=last();ok(watch.action()==CrewFlightPacket.WATCH&&watch.selected().equals(new UUID(0,13)),"follow carries exact displayed UUID");
  s.tick();ok(s.widgets.stream().limit(6).noneMatch(b->b.active),"pending watch disables duplicate row actions");
  s.onClose();ok(last().action()==CrewFlightPacket.STOP&&last().request()==watch.request(),"closing page cancels accepted but not yet acknowledged entry");
  CrewFlightClient.enter(entry(watch.request()));ok(MissileChaseCamController.entered==0,"late entry cannot reopen closed page");
  s=open();CrewFlightClient.receive(page(last().request(),0));mc.level.tick+=41;s.tick();ok(!s.widgets.get(0).active,"stale rows cannot be followed");
  CrewFlightClient.request(1,1,0,id);watch=last();CrewFlightClient.enter(entry(watch.request()+1));ok(MissileChaseCamController.entered==0,"wrong nonce denied");
  var world=mc.level;mc.level=new net.minecraft.world.level.Level();CrewFlightClient.enter(entry(watch.request()));ok(MissileChaseCamController.entered==0,"wrong world denied");mc.level=world;
  CrewCombatHud.current=2;CrewFlightClient.enter(entry(watch.request()));ok(MissileChaseCamController.entered==0,"wrong physical vehicle denied");CrewCombatHud.current=1;
  mc.level.tick+=41;CrewFlightClient.request(1,0,0,null);CrewFlightClient.enter(entry(watch.request()));ok(MissileChaseCamController.entered==0,"new query cannot revive expired watch nonce");
  CrewFlightClient.request(1,1,0,id);watch=last();int sends=CrewNetwork.sent.size();CrewFlightClient.enter(entry(watch.request()));ok(MissileChaseCamController.entered==1&&CrewFlightClient.controls()&&mc.screen==null,"correlated entry binds native camera and closes screen");
  ok(MissileChaseCamController.legacy==0&&CrewNetwork.sent.size()==sends,"binding emits neither legacy start nor accidental cancel");
  int poses=MissileChaseCamController.poses;var pose=MissileChaseStatePacket.alive(900,1,2,3,4,5);CrewFlightClient.pose(new CrewFlightPosePacket(1,watch.request()-1,id,MissileChaseStatePacket.dead()));CrewFlightClient.pose(new CrewFlightPosePacket(1,watch.request(),new UUID(2,3),pose));ok(MissileChaseCamController.poses==poses,"old dead pose and wrong UUID cannot move or stop new view");
  CrewFlightClient.pose(new CrewFlightPosePacket(1,watch.request(),id,pose));ok(MissileChaseCamController.last.entityId==900,"same UUID can update to new logical representation ID");
  CrewFlightClient.nativePacket(MissileChaseCamPacket.HEARTBEAT);ok(last().action()==CrewFlightPacket.PULSE&&last().request()==watch.request()&&last().selected().equals(id),"heartbeat retains full identity");
  ok(CrewFlightClient.cycle(-1)&&last().action()==CrewFlightPacket.PREVIOUS&&last().selected().equals(id),"cycle delegates to authoritative complete vehicle directory");
  CrewFlightClient.cancelPage();CrewFlightClient.nativePacket(MissileChaseCamPacket.STOP);ok(last().action()==CrewFlightPacket.STOP&&last().request()==watch.request(),"native exit sends correlated stop");
  CrewFlightClient.nativeEntry();ok(!CrewFlightClient.isolated()&&!CrewFlightClient.controls(),"entering personal camera releases crew ownership");
  s=open();mc.level=new net.minecraft.world.level.Level();s.tick();ok(mc.screen==null,"world switch closes screen");CrewFlightClient.reset();ok(!CrewFlightClient.pending()&&!CrewFlightClient.isolated(),"logout clears local ownership");
  System.out.println("PASS "+checks+" actual crew client/screen checks; explicit native-camera/font/widget boundaries");
 }
}'''
def main():
 files={**S,**FILES,P+'crew/client/CrewRosterClientTest.java':TEST}
 with tempfile.TemporaryDirectory(prefix='crew-roster-client-')as tmp:
  out=Path(tmp);paths=[]
  for path,body in files.items():
   f=out/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
  def compile(paths):
   r=subprocess.run(['javac','-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
  compile(paths);run=['java','-cp',str(out/'classes'),'com.yourname.radaraddon.crew.client.CrewRosterClientTest']
  langs=[]
  for lang in ['zh_cn','en_us']:
   data=json.loads((Path(__file__).resolve().parents[2]/'src/main/resources/assets/radaraddon/lang'/f'{lang}.json').read_text(encoding='utf-8'))
   data['gui.back']='返回'if lang=='zh_cn'else'Back';f=out/(lang+'.txt');f.write_text('\n'.join(k+'\t'+base64.b64encode(v.encode()).decode()for k,v in data.items()),encoding='utf-8');langs.append(f)
   r=subprocess.run([*run,str(f)],cwd=out,capture_output=True,text=True,encoding='utf-8');print(lang,r.stdout,end='');assert not r.returncode,r.stderr
  mutations=[('!pending()||mc.level!=requestWorld||',''),('p.request()!=watchRequest||',''),('p.request()!=entry.request()||',''),('!p.id().equals(entry.id())||',''),('if(watchRequest!=0&&!pending())watchRequest=0;',''),('watchRequest=0;\n        }','\n        }')]
  key=P+'crew/client/CrewFlightClient.java';f=out/key
  for old,new in mutations:
   assert old in files[key];f.write_text(files[key].replace(old,new,1),encoding='utf-8');compile([str(f)]);r=subprocess.run([*run,str(langs[0])],cwd=out,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError'in r.stderr,(old,r.stdout,r.stderr);print('KILLED',old);f.write_text(files[key],encoding='utf-8');compile([str(f)])
if __name__=='__main__':main()
