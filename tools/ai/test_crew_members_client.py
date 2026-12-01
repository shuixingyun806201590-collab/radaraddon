"""Actual member screen input, snapshot lifetime, pagination and text paths; explicit Minecraft/drawing doubles."""
from pathlib import Path
import subprocess,tempfile
from test_crew_ir_client import S as BASE,SRC,P
from test_crew_fixed_native import method
S=dict(BASE)
def stub(n,b):S[n+'.java']='package '+n.rsplit('/',1)[0].replace('/','.')+';\n'+b
stub('net/minecraft/network/chat/Component','''public class Component {
 public String text;public Component(String t){text=t;}public static Component translatable(String s,Object...args){return new Component(s+java.util.Arrays.toString(args));}
 public static Component literal(String s){return new Component(s);}public String getString(){return text;}public Component append(String s){text+=s;return this;}public Component append(Component s){text+=s.text;return this;}
}''')
S['net/minecraft/client/Minecraft.java']=S['net/minecraft/client/Minecraft.java'].replace('public Object screen;', 'public Object screen;public void setScreen(Object s){screen=s;}')
stub('net/minecraft/client/gui/screens/Screen','''public class Screen {
 protected final net.minecraft.network.chat.Component title;protected net.minecraft.client.Minecraft minecraft=net.minecraft.client.Minecraft.getInstance();
 protected final net.minecraft.client.Minecraft.Font font=minecraft.font;public int width=427,height=240;
 public final java.util.List<net.minecraft.client.gui.components.Button> widgets=new java.util.ArrayList<>();
 public Screen(net.minecraft.network.chat.Component t){title=t;}protected void init(){}protected void clearWidgets(){widgets.clear();}
 protected net.minecraft.client.gui.components.Button addRenderableWidget(net.minecraft.client.gui.components.Button b){widgets.add(b);return b;}
 public void tick(){}public void onClose(){}public boolean isPauseScreen(){return true;}public void renderBackground(Object g){}public void render(net.minecraft.client.gui.GuiGraphics g,int mx,int my,float partial){}
}''')
stub('net/minecraft/client/gui/components/Button','''public class Button {
 public boolean active=true;public net.minecraft.network.chat.Component label;public java.util.function.Consumer<Button> callback;public int x,y,w,h;
 public static Button builder(net.minecraft.network.chat.Component text,java.util.function.Consumer<Button> callback){var b=new Button();b.label=text;b.callback=callback;return b;}
 public Button bounds(int x,int y,int w,int h){this.x=x;this.y=y;this.w=w;this.h=h;return this;}public Button build(){return this;}
 public void setTooltip(Tooltip t){}public void press(){callback.accept(this);}
}''')
stub('net/minecraft/client/gui/components/Tooltip','public class Tooltip {public static Tooltip create(Object s){return new Tooltip();}}')
S['net/minecraft/client/gui/GuiGraphics.java']=S['net/minecraft/client/gui/GuiGraphics.java'].replace('public int fills,strings;', 'public int fills,strings;public final java.util.List<String> texts=new java.util.ArrayList<>();public void drawCenteredString(Object f,Object s,int x,int y,int color){strings++;}').replace('strings++;}}','strings++;texts.add(text);}}')
stub(P+'crew/CrewNetwork','public class CrewNetwork {public static int sent;public static CrewWeaponMemberPacket last;public static void sendToServer(CrewWeaponMemberPacket p){sent++;last=p;}}')
stub(P+'crew/CrewWeaponMemberPacket','public record CrewWeaponMemberPacket(long ship,long epoch,int action,String id,int page){public static final int QUERY=0,IR=1,ARM_CYCLE=2,ARM_CLEAR=3;}')
stub(P+'crew/CrewWeaponMemberPagePacket','''public record CrewWeaponMemberPagePacket(long ship,long epoch,int total,int page,java.util.List<CrewWeaponMember> entries){public static final int PAGE_SIZE=4;'''+method((SRC/'crew/CrewWeaponMemberPagePacket.java').read_text(encoding='utf-8'),'public static int page(')+'}')
stub(P+'crew/client/CrewWeaponScreen','public record CrewWeaponScreen(long ship){}')
TEST='''package com.yourname.radaraddon.crew.client;
import com.yourname.radaraddon.crew.*;import net.minecraft.client.*;import net.minecraft.network.chat.Component;import java.util.*;
public class MembersClientTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static CrewWeaponMembersScreen screen;static Minecraft mc=Minecraft.getInstance();
 static CrewWeaponMemberPagePacket packet(long ship,long epoch,int flags){return new CrewWeaponMemberPagePacket(ship,epoch,4101,0,List.of(
  new CrewWeaponMember("ir-2",Component.literal("IR mount"),flags,0,17,0,0,new CrewWeaponSensorState(1,false,0,0,0)),
  new CrewWeaponMember("arm-3",Component.literal("ARM mount"),flags,13,1,0,0,new CrewWeaponSensorState(2,true,2,0,6))));}
 static void fresh(){CrewWeaponsClient.vehicle=1;CrewGunView.STATUS.weaponEpoch=8;screen=new CrewWeaponMembersScreen(1,8);mc.screen=screen;screen.init();}
 static net.minecraft.client.gui.components.Button button(String text){return screen.widgets.stream().filter(b->b.label.getString().contains(text)).findFirst().orElseThrow();}
 public static void main(String[]args){
  fresh();ok(CrewNetwork.sent==1&&CrewNetwork.last.action()==0,"opening page is only a query");
  CrewWeaponMembersScreen.receive(packet(1,8,511));button("member_ir_on").press();ok(CrewNetwork.last.id().equals("ir-2")&&CrewNetwork.last.action()==1&&CrewNetwork.last.epoch()==8,"explicit IR button sends exact confirmed member id");
  button("member_cycle").press();ok(CrewNetwork.last.id().equals("arm-3")&&CrewNetwork.last.action()==2,"ARM selection does not change fire group");
  button("member_clear").press();ok(CrewNetwork.last.action()==3,"ARM clear intent only");
  int sent=CrewNetwork.sent;CrewWeaponMembersScreen.receive(packet(1,9,0));CrewWeaponMembersScreen.receive(packet(2,8,0));button("member_ir_on").press();ok(CrewNetwork.sent==sent+1,"wrong epoch/vehicle reply cannot disable valid snapshot");
  CrewWeaponMembersScreen.receive(packet(1,8,255));sent=CrewNetwork.sent;button("member_ir_on").press();ok(CrewNetwork.sent==sent&&!button("member_ir_on").active,"read-only member cannot send operation");
  CrewWeaponMembersScreen.receive(packet(1,8,511));mc.level.tick+=21;sent=CrewNetwork.sent;button("member_cycle").press();screen.tick();ok(CrewNetwork.sent==sent&&!button("member_cycle").active,"stale snapshot refuses clicks before and after UI refresh");
  CrewWeaponMembersScreen.receive(packet(1,8,511));mc.level.tick--;sent=CrewNetwork.sent;button("member_cycle").press();ok(CrewNetwork.sent==sent,"backwards clock cannot reuse state");
  CrewWeaponMembersScreen.receive(packet(1,8,511));var g=new net.minecraft.client.gui.GuiGraphics();screen.render(g,0,0,0);
  ok(g.texts.stream().anyMatch(t->t.contains("arm_state.2"))&&g.texts.stream().anyMatch(t->t.contains("member_ammo")),"member native sensor and ammo text paths rendered");
  ok(screen.widgets.stream().allMatch(b->b.w>0&&b.x>=0&&b.x+b.w<=screen.width&&b.y>=0&&b.y+b.h<=screen.height),"widgets fit minimum default GUI viewport");
  sent=CrewNetwork.sent;for(int i=0;i<10;i++)screen.tick();ok(CrewNetwork.sent==sent+1&&CrewNetwork.last.action()==0,"heartbeat polling does not operate head");
  button(">").press();ok(CrewNetwork.last.page()==1&&CrewNetwork.last.action()==0,"next page is read-only");
  CrewWeaponMembersScreen.receive(new CrewWeaponMemberPagePacket(1,8,4101,1025,List.of()));ok(!button(">").active&&button("<").active,"large page navigation stays bounded");
  screen.onClose();sent=CrewNetwork.sent;CrewWeaponMembersScreen.receive(packet(1,8,511));ok(mc.screen instanceof CrewWeaponScreen&&CrewNetwork.sent==sent,"late reply cannot reopen dismissed page");
  fresh();CrewWeaponMembersScreen.receive(packet(1,8,511));mc.level=new net.minecraft.world.level.Level();sent=CrewNetwork.sent;button("member_cycle").press();screen.tick();ok(CrewNetwork.sent==sent&&mc.screen==null,"same ids in another world close screen and reject click");
  fresh();CrewWeaponMembersScreen.receive(packet(1,8,511));CrewGunView.STATUS.weaponEpoch++;sent=CrewNetwork.sent;button("member_cycle").press();screen.tick();ok(CrewNetwork.sent==sent&&mc.screen==null,"new weapon epoch rejects old actions");
  fresh();CrewWeaponsClient.vehicle=-1;screen.tick();ok(mc.screen==null,"seat loss closes page");
  System.out.println("PASS "+checks+" actual member screen lifecycle/input/layout checks; Minecraft/drawing/packet transport are boundaries");
 }
}'''
def main():
 files={P+n+'.java':(SRC/(n+'.java')).read_text(encoding='utf-8') for n in ['crew/client/CrewWeaponMembersScreen','crew/CrewWeaponMember','crew/CrewWeaponSensorState','crew/CrewWeaponTools']}
 files[P+'crew/client/MembersClientTest.java']=TEST
 with tempfile.TemporaryDirectory(prefix='crew-members-client-') as tmp:
  paths=[];out=Path(tmp)
  for name,body in {**S,**files}.items():
   f=out/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
  def compile(paths):
   r=subprocess.run(['javac','-encoding','UTF-8','-cp',tmp,'-d',tmp,*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
  compile(paths);cmd=['java','-cp',tmp,'com.yourname.radaraddon.crew.client.MembersClientTest']
  r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
  key=P+'crew/client/CrewWeaponMembersScreen.java';original=files[key]
  for old,new in [(' && mc.level==world',''),(' && world.getGameTime()-received<=20',''),(' && status.weaponEpoch==epoch','')]:
   assert old in original;f=out/key;f.write_text(original.replace(old,new,1),encoding='utf-8');compile([str(f)]);r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8')
   assert r.returncode and 'AssertionError' in r.stderr,(old,r.stdout,r.stderr)
   print('KILLED',old);f.write_text(original,encoding='utf-8');compile([str(f)])

if __name__=='__main__':main()
