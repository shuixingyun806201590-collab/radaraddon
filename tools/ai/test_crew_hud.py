"""Actual HUD rows, drawing calls and client cache lifetimes, with explicit engine/graphics doubles.

Packet data constructors/constants are shipping source; codecs have a separate real Netty test.
This verifies layout bounds and semantics, not Minecraft font/rendering or multiplayer acceptance.
"""
from pathlib import Path
import json,re,shutil,subprocess,tempfile
from test_crew_ir_client import S as BASE,SRC,P
from test_crew_fixed_native import method
S={k:BASE[k]for k in ['net/minecraft/world/phys/Vec3.java','net/minecraft/world/level/Level.java','net/minecraftforge/api/distmarker/Dist.java','net/minecraftforge/fml/common/Mod.java','net/minecraftforge/eventbus/api/SubscribeEvent.java','net/minecraftforge/event/TickEvent.java','net/minecraftforge/client/event/ClientPlayerNetworkEvent.java','net/minecraftforge/client/event/RenderGuiEvent.java']}
def stub(path,body):S[path+'.java']='package '+path.rsplit('/',1)[0].replace('/','.')+';\n'+body
stub('net/minecraft/core/BlockPos','public record BlockPos(int x,int y,int z){}')
stub('net/minecraft/network/chat/Component','''public record Component(String key,Object[] args){
 public static final java.util.Map<String,String> LANG=new java.util.HashMap<>();
 public static Component translatable(String s,Object...args){return new Component(s,args);}public static Component literal(String s){return new Component(s,new Object[0]);}
 public String getString(){String s=LANG.getOrDefault(key,key);try{return String.format(java.util.Locale.ROOT,s,args);}catch(Exception e){return s;}}public String toString(){return getString();}}''')
stub('net/minecraft/client/gui/Font','''public class Font {public final int lineHeight=9;
 public int width(String s){return s.codePoints().map(c->c>=0x2e80?9:6).sum();}public String plainSubstrByWidth(String s,int w){int n=0,sum=0;while(n<s.length()){int c=s.codePointAt(n),a=c>=0x2e80?9:6;if(sum+a>w)break;sum+=a;n+=Character.charCount(c);}return s.substring(0,n);}}''')
stub('net/minecraft/client/Minecraft','''public class Minecraft {
 public static final Minecraft INSTANCE=new Minecraft();public static Minecraft getInstance(){return INSTANCE;}
 public net.minecraft.world.level.Level level=new net.minecraft.world.level.Level();public Player player=new Player();public Object screen;
 public final net.minecraft.client.gui.Font font=new net.minecraft.client.gui.Font();public final Options options=new Options();public void setScreen(Object s){screen=s;}
 public static class Options{public boolean hideGui;public Key keyAttack=new Key();public Key[] keyHotbarSlots={new Key(),new Key()};}public static class Key{public String label="1";public boolean down;public boolean isDown(){return down;}public net.minecraft.network.chat.Component getTranslatedKeyMessage(){return net.minecraft.network.chat.Component.literal(label);}}
 public static class Player{public boolean alive=true,spectator;public Object seat=new com.yourname.radaraddon.crew.CrewSeatEntity(new net.minecraft.core.BlockPos(1,2,3),1);public boolean isAlive(){return alive;}public boolean isSpectator(){return spectator;}public Object getVehicle(){return seat;}}
}''')
stub('net/minecraft/client/gui/GuiGraphics','''public class GuiGraphics {
 public final int w,h;public int fills,strings,items;public final java.util.List<String> text=new java.util.ArrayList<>(),tc=new java.util.ArrayList<>(),itemIds=new java.util.ArrayList<>();public final com.mojang.blaze3d.vertex.PoseStack pose=new com.mojang.blaze3d.vertex.PoseStack();public com.mojang.blaze3d.vertex.PoseStack pose(){return pose;}public final java.util.List<int[]> rect=new java.util.ArrayList<>();
 public GuiGraphics(int w,int h){this.w=w;this.h=h;}public int guiWidth(){return w;}public int guiHeight(){return h;}
 public void renderItem(Object stack,int x,int y){if(x<0||y<0||x+16>w||y+16>h)throw new AssertionError("item outside GUI");itemIds.add(String.valueOf(((net.minecraft.world.item.ItemStack)stack).item()));items++;}public void fill(int a,int b,int c,int d,int color){if(a<0||b<0||c>w||d>h||c<a||d<b)throw new AssertionError("rectangle outside GUI");rect.add(new int[]{a,b,c,d,color});fills++;}
 public void drawString(net.minecraft.client.gui.Font f,String s,int x,int y,int color,boolean shadow){if(x<0||y<0||x+f.width(s)>w||y+f.lineHeight>h)throw new AssertionError("text outside GUI");text.add(s);tc.add(s+"@"+color);strings++;}
}''')
stub('com/mojang/blaze3d/vertex/PoseStack','public class PoseStack {public int depth;public void pushPose(){depth++;}public void popPose(){depth--;}public void translate(double x,double y,double z){}}')
stub('net/minecraft/resources/ResourceLocation','public record ResourceLocation(String namespace,String path){}')
stub('net/minecraft/world/item/ItemStack','public record ItemStack(Object item){}')
stub('net/minecraftforge/registries/ForgeRegistries','public class ForgeRegistries {public static final Registry ITEMS=new Registry();public static class Registry {public boolean present;public Object getValue(Object key){return present?key:null;}public boolean containsKey(Object key){return present;}}}')
stub(P+'vs2/VsPhysics','public class VsPhysics {public static long ship=1;public static Object shipAt(Object l,Object p){return ship<0?null:ship;}public static long shipId(Object s){return (Long)s;}}')
stub(P+'crew/CrewSeatEntity','public record CrewSeatEntity(net.minecraft.core.BlockPos seatCell,int seatRole){}')
stub(P+'crew/CrewSeatAssign','public class CrewSeatAssign {public static final int ROLE_GUNNER=1,ROLE_COMMANDER=2;}')
stub(P+'crew/CrewDesignateRules','public class CrewDesignateRules {public static boolean holds(int s){return s==0||s==5||s==8;}}')
stub(P+'crew/CrewGunRules','public class CrewGunRules {public static final int GUN=0,IDLE=5,R_NONE=0;}')
stub(P+'crew/CrewRadarMemory','public class CrewRadarMemory {public static final int COASTING=3,DISPLAY_AGE=120;}')
stub(P+'crew/CrewNetwork','public class CrewNetwork {public static int sends;public static Object last;public static void sendToServer(Object p){sends++;last=p;}}')
stub(P+'crew/CrewWeaponPacket','public record CrewWeaponPacket(long ship,int action,String id,int page,String group,long revision){public static final int QUERY=0,NEXT=1;}')
stub(P+'crew/CrewWeaponToolPacket','public record CrewWeaponToolPacket(long ship,long epoch,int action){}')
stub(P+'crew/CrewRadarActionPacket','public record CrewRadarActionPacket(long ship,long epoch,long revision,int action,long target,int page){public static final int QUERY=0,UNLOCK=1,LOCK=2,NEXT=3;}')
for name in ['CrewWeaponScreen','CrewWeaponGroupsScreen','CrewWeaponToolsScreen']:
 stub(P+'crew/client/'+name,'public class '+name+' {public '+name+'(long s){}public void update(com.yourname.radaraddon.crew.CrewWeaponListPacket p){}}')
stub(P+'crew/client/CrewRadarScreen','public class CrewRadarScreen {public void update(com.yourname.radaraddon.crew.CrewRadarFramePacket p){}}')
stub(P+'crew/client/CrewOpticalClient','public class CrewOpticalClient {public static boolean active;public static boolean inputOwned(){return active;}}')
stub(P+'crew/client/CrewIrClient','public class CrewIrClient {public static com.yourname.radaraddon.crew.CrewIrStatePacket data;public static com.yourname.radaraddon.crew.CrewIrStatePacket state(){return data;}}')
stub(P+'crew/client/CrewArmClient','public class CrewArmClient {public static com.yourname.radaraddon.crew.CrewArmStatePacket data;public static com.yourname.radaraddon.crew.CrewArmStatePacket state(){return data;}}')
stub(P+'crew/client/CrewGunKeys','''public class CrewGunKeys {
 public static final Key WEAPONS=new Key(),NEXT_WEAPON=new Key(),RADAR=new Key(),IR_SEARCH=new Key(),ARM_NEXT=new Key(),RADAR_NEXT=new Key(),RADAR_LOCK=new Key();
 public static class Key {public String label="U";public boolean down;public int clicks;public boolean isDown(){return down;}public boolean consumeClick(){if(clicks==0)return false;clicks--;return true;}public net.minecraft.network.chat.Component getTranslatedKeyMessage(){return net.minecraft.network.chat.Component.literal(label);}}
}''')
view=(SRC/'crew/client/CrewGunView.java').read_text(encoding='utf-8')
methods='\n'.join(method(view,k)for k in ['public static boolean statusFresh()','public static void onStatus('])
stub(P+'crew/client/CrewGunView','''import net.minecraft.client.Minecraft;import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.vs2.VsPhysics;
public class CrewGunView {
 static CrewGunStatusPacket last;static long lastAt;static net.minecraft.world.level.Level lastWorld;static boolean active,attackBlocked;static final long STATUS_FRESH=20;
 static void close(Object mc,Object reason){}public static CrewGunStatusPacket status(){return last;}
'''+methods+'}')
HM=(SRC/'client/hmd/HmdSymbology.java').read_text(encoding='utf-8')
stub(P+'client/hmd/HmdSymbology','import net.minecraft.client.gui.GuiGraphics;public final class HmdSymbology {public static final int WHITE=0xFFFFFFFF,DIM=0xFF2A5A38;static int clamp(int v,int a,int b){return Math.max(a,Math.min(b,v));}\n'+'\n'.join(method(HM,k).replace('Mth.clamp','clamp')for k in['public static int withAlpha(','public static int glowOf(','public static void hLine(','public static void vLine(','public static void corners('])+'}')
stub(P+'client/hmd/HudLayoutPrefs','public final class HudLayoutPrefs {public static int phos(){return 0xFF3CFF6A;}public static int amber(){return 0xFFE8A830;}}')
NAMES=['crew/client/CrewCombatCards','crew/client/CrewHudIcons','crew/client/CrewCombatPanel','crew/client/CrewCombatLine','crew/client/CrewCombatHud','crew/client/CrewWeaponsClient','crew/client/CrewRadarClient','crew/CrewWeaponGroupInfo','crew/CrewWeaponTools','crew/CrewWeaponOption','crew/CrewRadarOption','crew/CrewArmBearing','guidance/aam/IrCaptureRules']
FILES={P+n+'.java':(SRC/(n+'.java')).read_text(encoding='utf-8')for n in NAMES}
for name in ['CrewGunStatusPacket','CrewWeaponListPacket','CrewRadarFramePacket','CrewIrStatePacket','CrewArmStatePacket']:
 s=(SRC/('crew/'+name+'.java')).read_text(encoding='utf-8');s=s[:s.index('    public static void encode(')]+'}\n'
 if name=='CrewArmStatePacket':
  for signature in ['private static void vector(', 'private static Vec3 vector(']:s=s.replace(method(s,signature),'')
 s=re.sub(r'^import .*;\s*$', '',s,flags=re.M);s=s.replace('package com.yourname.radaraddon.crew;','package com.yourname.radaraddon.crew;\nimport java.util.*;import net.minecraft.network.chat.Component;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;')
 FILES[P+'crew/'+name+'.java']=s

TEST='''package com.yourname.radaraddon.crew.client;
import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.vs2.VsPhysics;import net.minecraft.client.*;import net.minecraft.client.gui.*;import net.minecraft.network.chat.*;import net.minecraft.world.phys.*;import java.util.*;
public class CrewHudTest {
 static String tr(String s){return Component.translatable("crew.radaraddon."+s).getString();}
 static final int PHOS=0xFF3CFF6A,AMBER=0xFFE8A830,WHITE=0xFFFFFFFF;static int checks;static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}static Component key=Component.literal("U / N");
 static CrewGunStatusPacket status(int state,int flags,int why,int controls,boolean ammo){return new CrewGunStatusPacket(1,(byte)state,(byte)flags,(short)12,(short)7,(short)19,0,0,0,(byte)why,false,0,0,0,ammo,(byte)controls,8);}
 static CrewWeaponListPacket list(long epoch,boolean group,int tools){return new CrewWeaponListPacket(1,1,0,"w",Component.literal("混合武器组🚀很长很长很长的名称"),group,1,List.of(),new CrewWeaponGroupInfo("g","主炮与导弹",0,1,4,3,true,1),epoch,new CrewWeaponTools(tools,0));}
 static CrewRadarFramePacket radar(){return new CrewRadarFramePacket(1,7,9,4,"radar",1,2000,2,1,1,1,0,List.of());}
 static List<CrewCombatLine> weapon(CrewGunStatusPacket s,CrewWeaponListPacket l){return CrewCombatPanel.weapon(s,l,key);}
 static boolean has(List<CrewCombatLine> rows,String k){return rows.stream().anyMatch(x->x.text().key().equals("crew.radaraddon."+k));}
 public static void main(String[]args)throws Exception {
  if(args.length>0)for(String line:java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[0]))){String[] pair=line.split("\\t");Component.LANG.put(pair[0],new String(java.util.Base64.getDecoder().decode(pair[1]),java.nio.charset.StandardCharsets.UTF_8));}
  var mc=Minecraft.getInstance();var p=status(0,3,0,32,false);var l=list(8,false,384);
  ok(has(weapon(p,l),"combat.ready"),"ready requires actual laid and loaded");
  ok(has(weapon(status(0,3,0,96,false),l),"combat.pending")&&!has(weapon(status(0,3,0,96,false),l),"combat.ready"),"accepted native launch is pending, never fired or ready");
  ok(has(weapon(status(0,3,13,32,false),l),"gun_why.13"),"missing lock overrides otherwise loaded flags");
  ok(!has(weapon(status(2,3,0,32,false),l),"combat.ready")&&has(weapon(status(2,3,0,32,false),l),"combat.unavailable"),"other controller never shown ready");
  var simple=weapon(p,l);ok(has(simple,"weapon_rounds")&&!has(simple,"combat.rounds"),"missile HMG ammunition never labelled AP HE");
  var group=list(8,true,384);var rows=weapon(status(0,3|128|16|32,0,0,true),group);
  ok(has(rows,"combat.group")&&has(rows,"combat.primary"),"group counts explicitly primary, present count not readiness");
  var locked=rows.stream().filter(x->x.text().key().endsWith("combat.ammo_locked")).findFirst().orElseThrow();
  ok(((Component)locked.text().args()[0]).key().endsWith("ammo_he"),"rammed actual HE overrides next AP");
  ok(weapon(p,list(9,false,0)).size()==2&&has(weapon(p,null),"weapon_wait"),"mismatched metadata never labels new weapon");
  var ir=new CrewIrStatePacket(1,8,true,0,.8f,Vec3.ZERO,new Vec3(1,0,0));
  var arm=new CrewArmStatePacket(1,8,false,1,0,Vec3.ZERO,new Vec3(0,0,1),new Vec3(1,0,0),List.of());
  var sensors=CrewCombatPanel.sensors(status(0,3,0,6,false),l,radar(),ir,arm,key,key,key);
  ok(sensors.size()==5&&has(sensors,"ir_hud")&&has(sensors,"arm_hud"),"IR and ARM use different rows beside radar");
  ok(sensors.get(3).meter()==.8f,"meter is measured signal");ok(sensors.get(3).color()==CrewCombatPanel.GOOD,"actual CAPTURED code is green");
  var off=CrewCombatPanel.sensors(status(0,3,0,2,false),list(8,false,0),radar(),null,null,key,key,key);
  ok(off.size()==1&&!has(off,"radar_hud"),"confirmed power off hides old radar lock");
  var stale=CrewCombatPanel.sensors(p,l,null,new CrewIrStatePacket(1,9,true,0,1,Vec3.ZERO,Vec3.ZERO),arm,key,key,key);
  ok(stale.get(0).meter()<0&&((Component)stale.get(0).text().args()[1]).key().endsWith("weapon_wait"),"wrong head epoch never creates green meter");
  for(int[] size:new int[][]{{320,240},{426,240},{640,360},{960,540},{256,180},{160,120}}){
   var g=new GuiGraphics(size[0],size[1]);CrewCombatHud.panel(g,rows,false);CrewCombatHud.panel(g,sensors,true);CrewCombatHud.footer(g,Component.literal("超长炮镜测距文字".repeat(40)),0);
   for(var rect:g.rect)ok(!(rect[0]<size[0]/2+16&&rect[2]>size[0]/2-16),"panels preserve centre corridor");
   ok(g.strings>0,"bounded layout draws at supported sizes");
  }
  var maxAmmo=new CrewGunStatusPacket(1,(byte)0,(byte)3,(short)32767,(short)32767,(short)32767,0,0,0,(byte)0,false,0,0,0,true,(byte)0,8);
  var ammoGui=new GuiGraphics(320,240);CrewCombatHud.panel(ammoGui,weapon(maxAmmo,group),false);
  ok(ammoGui.text.stream().mapToInt(x->x.split("32767",-1).length-1).sum()==3,"maximum wire ammo counts remain complete at minimum GUI size");
  for(int[] size:new int[][]{{320,240},{426,240},{640,360},{960,540}}){
   var cards=new GuiGraphics(size[0],size[1]);CrewCombatCards.weapon(cards,status(0,3|128|16|32,0,6,true),group,0);CrewCombatCards.sensors(cards,status(0,3,0,6,true),l,radar(),ir,arm);
   ok(cards.rect.stream().allMatch(r->!(r[0]<size[0]/2+16&&r[2]>size[0]/2-16)),"graphical cards preserve aim corridor");
   ok(cards.fills>40,"cards draw airborne-style rules, corners, signal ticks and glyph fallbacks");
   ok(cards.text.contains("12")&&cards.text.contains("7")&&cards.text.contains("19"),"graphical ammunition slots show all real counts");
  }
  var maximum=new GuiGraphics(320,240);CrewCombatCards.weapon(maximum,maxAmmo,group,0);
  ok(maximum.text.stream().filter(x->x.equals("32767")).count()==3,"graphical slots keep maximum counts complete");
  var lockedCard=new GuiGraphics(320,240);CrewCombatCards.weapon(lockedCard,status(0,3|128|16|32,0,0,true),group,0);
  ok(lockedCard.tc.contains("7@"+AMBER)&&lockedCard.tc.contains("LK@"+AMBER)&&lockedCard.tc.contains("12@"+PHOS),"amber HE slot follows actual rammed HE even when next selection AP");
  var selectCard=new GuiGraphics(320,240);CrewCombatCards.weapon(selectCard,status(0,3,0,0,true),group,0);
  ok(selectCard.tc.contains("12@"+WHITE)&&!selectCard.tc.contains("LK@"+AMBER),"unlocked AP selection carries white brackets, no lock");
  var pendingA=new GuiGraphics(320,240);var pendingB=new GuiGraphics(320,240);var pending=status(0,3,0,96,false);
  CrewCombatCards.weapon(pendingA,pending,l,0);CrewCombatCards.weapon(pendingB,pending,l,7);
  ok(!pendingA.tc.contains("RDY@"+WHITE),"pending never lights ready indicator");
  ok(pendingA.tc.contains("CYC@"+AMBER)&&!pendingB.tc.contains("CYC@"+AMBER)&&pendingB.text.contains("CYC"),"pending motion pulses discretely without pretending to be a reload timer");
  var noLock=new GuiGraphics(320,240);CrewCombatCards.weapon(noLock,status(0,3,13,32,false),l,0);
  ok(!noLock.tc.contains("RDY@"+WHITE),"missing lock cannot light ready indicator");
  net.minecraftforge.registries.ForgeRegistries.ITEMS.present=true;var registered=new GuiGraphics(320,240);CrewCombatCards.weapon(registered,maxAmmo,group,0);
  ok(registered.items==4&&registered.itemIds.stream().anyMatch(x->x.contains("ap_shot"))&&registered.itemIds.stream().anyMatch(x->x.contains("he_shell"))&&registered.itemIds.stream().anyMatch(x->x.contains("big_cartridge"))&&registered.pose.depth==0,"registered items draw the weapon and AP/HE/charge pictures; pose balanced");net.minecraftforge.registries.ForgeRegistries.ITEMS.present=false;
  var unknown=new GuiGraphics(320,240);CrewCombatCards.sensors(unknown,p,l,null,new CrewIrStatePacket(1,9,true,0,1,Vec3.ZERO,Vec3.ZERO),null);
  ok(unknown.rect.stream().noneMatch(r->r[3]-r[1]==4&&r[4]==PHOS),"wrong-epoch IR cannot light signal segments");
  var onlyIr=new GuiGraphics(320,240);CrewCombatCards.sensors(onlyIr,p,list(8,false,128),null,ir,null);
  ok(onlyIr.rect.stream().filter(r->r[3]-r[1]==4&&r[4]==PHOS).count()==8,"measured 0.8 signal lights exactly eight of ten segments");
  var offCard=new GuiGraphics(320,240);CrewCombatCards.sensors(offCard,status(0,3,0,2,false),list(8,false,0),radar(),null,null);
  ok(!offCard.text.contains("LOCK")&&offCard.text.stream().noneMatch(x->x.startsWith("TRK"))&&offCard.text.contains("OFF"),"off card hides old track phase and count");
  CrewGunView.onStatus(p);CrewWeaponsClient.receive(l);CrewRadarClient.receive(radar());
  ok(CrewWeaponsClient.list()==l&&CrewRadarClient.frame()!=null&&CrewCombatHud.visible(),"current world physical seat accepts fresh picture");
  int sent=CrewNetwork.sends;var g=new GuiGraphics(320,240);CrewCombatHud.render(new net.minecraftforge.client.event.RenderGuiEvent.Post(g));ok(g.strings>0&&CrewNetwork.sends==sent,"HUD draws without sending or controlling");
  CrewOpticalClient.active=true;ok(!CrewCombatHud.visible(),"EO and flight camera owns display");CrewOpticalClient.active=false;
  mc.screen=new Object();ok(!CrewCombatHud.visible(),"menus hide combat panels");mc.screen=null;mc.options.hideGui=true;ok(!CrewCombatHud.visible(),"F1 hides panels");mc.options.hideGui=false;
  CrewOpticalClient.active=true;CrewGunKeys.RADAR_LOCK.clicks=1;int before=CrewNetwork.sends;CrewRadarClient.tick(new net.minecraftforge.event.TickEvent.ClientTickEvent());
  ok(CrewNetwork.sends==before&&CrewGunKeys.RADAR_LOCK.clicks==0,"native optical view consumes crew radar hotkey");CrewOpticalClient.active=false;CrewRadarClient.tick(new net.minecraftforge.event.TickEvent.ClientTickEvent());ok(CrewNetwork.sends==before,"radar click not replayed on view exit");
  CrewGunKeys.RADAR_LOCK.clicks=1;CrewRadarClient.tick(new net.minecraftforge.event.TickEvent.ClientTickEvent());ok(CrewNetwork.sends==before+1,"fresh radar click still works");
  mc.level.tick+=21;ok(!CrewGunView.statusFresh()&&CrewWeaponsClient.list()==null&&CrewRadarClient.frame()==null,"status heartbeat invalidates stale displays");
  g=new GuiGraphics(320,240);CrewCombatHud.render(new net.minecraftforge.client.event.RenderGuiEvent.Post(g));ok(g.strings==2,"lost heartbeat shows wait and keys only");
  CrewGunView.onStatus(p);ok(CrewWeaponsClient.list()==l,"still-fresh metadata can rejoin current status");mc.level.tick+=20;CrewGunView.onStatus(p);ok(CrewWeaponsClient.list()==null,"weapon name expires independently at 40 ticks");
  CrewWeaponsClient.receive(l);CrewRadarClient.receive(radar());mc.level=new net.minecraft.world.level.Level();mc.level.tick=141;
  ok(!CrewGunView.statusFresh()&&CrewWeaponsClient.list()==null&&CrewRadarClient.frame()==null,"same ship id in different world cannot inherit pictures");
  CrewGunView.onStatus(p);ok(CrewWeaponsClient.list()==null&&CrewRadarClient.frame()==null,"fresh status cannot revive old-world metadata or radar");
  CrewWeaponsClient.receive(l);CrewRadarClient.receive(radar());mc.level.tick--;ok(!CrewGunView.statusFresh()&&CrewWeaponsClient.list()==null&&CrewRadarClient.frame()==null,"backwards clock rejects all caches");
  mc.level.tick++;VsPhysics.ship=2;CrewGunView.onStatus(p);ok(CrewWeaponsClient.ship()<0,"wrong physical vehicle cannot use old status");VsPhysics.ship=1;
  mc.player.seat=null;ok(!CrewCombatHud.visible(),"off-seat no combat panel");mc.player.seat=new CrewSeatEntity(new net.minecraft.core.BlockPos(1,2,3),0);ok(!CrewCombatHud.visible(),"driver does not inherit gunner controls");
  System.out.println("PASS "+checks+" actual HUD presentation/layout/client-lifetime checks; explicit rendering/world boundaries");
 }
}'''

def main():
 files={**S,**FILES,P+'crew/client/CrewHudTest.java':TEST};javac=shutil.which('javac');java=shutil.which('java')
 with tempfile.TemporaryDirectory(prefix='crew-hud-')as tmp:
  out=Path(tmp);paths=[]
  for path,body in files.items():
   f=out/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
  def compile(paths):
   r=subprocess.run([javac,'-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
  import base64
  run=[java,'-cp',str(out/'classes'),'com.yourname.radaraddon.crew.client.CrewHudTest',str(out/'zh_cn.txt')];compile(paths)
  for lang in ['zh_cn','en_us']:
   data=json.loads((SRC.parents[3]/'resources/assets/radaraddon/lang'/f'{lang}.json').read_text(encoding='utf-8'))
   target=out/(lang+'.txt');target.write_text('\n'.join(k+'\t'+base64.b64encode(v.encode()).decode()for k,v in data.items()if k.startswith('crew.radaraddon.')),encoding='utf-8')
   r=subprocess.run([*run[:-1],str(target)],cwd=out,capture_output=True,text=True,encoding='utf-8');print(lang,r.stdout,end='');assert not r.returncode,r.stderr
  mutations=[('CrewCombatPanel','boolean pending=(s.controls&CrewGunStatusPacket.C_FIRE_PENDING)!=0;','boolean pending=false;'),('CrewCombatPanel',' && s.reason==CrewGunRules.R_NONE',''),('CrewCombatPanel','if(on) {','if(true) {'),('CrewCombatPanel',' || list.epoch()!=s.weaponEpoch',''),('CrewWeaponsClient',' && mc.level==receivedWorld',''),('CrewWeaponsClient',' && mc.level.getGameTime()-receivedAt<=40',''),('CrewRadarClient',' && mc.level==world',''),('CrewGunView',' && mc.level==lastWorld',''),('CrewCombatHud','width-12','width+200'),('CrewCombatCards','\n            && s.reason == 0 && (s.controls & CrewGunStatusPacket.C_FIRE_PENDING) == 0',''),('CrewCombatCards','locked && flag(s, CrewGunStatusPacket.F_SHOT_KNOWN)','false'),('CrewCombatCards','signal > i / 10f','true'),('CrewCombatCards','tick % 12 < 6','true')]
  for name,old,new in mutations:
   key=P+'crew/client/'+name+'.java';f=out/key;assert old in files[key],old;f.write_text(files[key].replace(old,new,1),encoding='utf-8');compile([str(f)])
   r=subprocess.run(run,cwd=out,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(old,r.stdout,r.stderr);print('KILLED',old)
   f.write_text(files[key],encoding='utf-8');compile([str(f)])
 assert '@SubscribeEvent public static void render' not in (SRC/'crew/client/CrewAmmoHud.java').read_text(encoding='utf-8')
 # Wire/marker source boundaries: render consumes native snapshots, not guessed progress or hits.
 gun=(SRC/'crew/CrewGun.java').read_text(encoding='utf-8');assert 'b.firePending(s.level,s.ship)?CrewGunStatusPacket.C_FIRE_PENDING:0' in gun
 assert 'if(CrewOpticalClient.inputOwned() || !CrewGunView.statusFresh())return;'in(SRC/'crew/client/CrewGunHud.java').read_text(encoding='utf-8')
 for lang in ['zh_cn','en_us']:
  data=json.loads((SRC.parents[3]/'resources/assets/radaraddon/lang'/f'{lang}.json').read_text(encoding='utf-8'))
  assert all('crew.radaraddon.combat.control.'+str(i)in data for i in range(9))
 print('PASS native pending status source, reticle freshness and both language contracts')
if __name__=='__main__':main()
