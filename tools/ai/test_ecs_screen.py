"""Actual ECS Screen paint/input with an AWT GuiGraphics fixture. PNGs are NOT game screenshots."""
import test_ecs_radar as base
from pathlib import Path

def tree():
 f=base.tree()
 def add(name,body):
  pkg,_,cls=name.rpartition('.')
  f[name.replace('.','/')+'.java']='package '+pkg+';\n'+body
 vec='net/minecraft/world/phys/Vec3.java'
 f[vec]=f[vec].replace('public double lengthSqr()', 'public double horizontalDistance(){return Math.sqrt(x*x+z*z);} public double lengthSqr()')
 add('net.minecraft.client.Minecraft','public class Minecraft {private static final Minecraft INSTANCE=new Minecraft();public final net.minecraft.client.gui.Font font=new net.minecraft.client.gui.Font();public static Minecraft getInstance(){return INSTANCE;}}')
 add('net.minecraft.client.gui.Font','''public class Font {
 public final java.awt.Font awt=new java.awt.Font("Microsoft YaHei",java.awt.Font.PLAIN,9);
 public int width(String s){return (int)Math.ceil(awt.getStringBounds(s,new java.awt.font.FontRenderContext(null,false,false)).getWidth());}
 public String plainSubstrByWidth(String s,int max){int i=0;while(i<s.length()&&width(s.substring(0,i+1))<=max)i++;return s.substring(0,i);}
 }''')
 add('net.minecraft.client.gui.GuiGraphics','''public class GuiGraphics {
 public final java.awt.image.BufferedImage image;public final java.awt.Graphics2D g;private final java.util.Stack<java.awt.Shape> clips=new java.util.Stack<>();
 public GuiGraphics(int w,int h){image=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_ARGB);g=image.createGraphics();g.setColor(new java.awt.Color(0x293544));g.fillRect(0,0,w,h);}
 public void fill(int x,int y,int x2,int y2,int c){g.setColor(new java.awt.Color(c,true));g.fillRect(x,y,x2-x,y2-y);}
 public void drawString(Font f,String s,int x,int y,int c,boolean shadow){g.setFont(f.awt);g.setColor(new java.awt.Color(c,true));g.drawString(s,x,y+8);}
 public void renderTooltip(Font f,net.minecraft.network.chat.Component c,int x,int y){}
 public void enableScissor(int x,int y,int x2,int y2){clips.push(g.getClip());g.clipRect(x,y,x2-x,y2-y);}
 public void disableScissor(){g.setClip(clips.pop());}public int depth(){return clips.size();}
 }''')
 add('net.minecraft.client.gui.components.Button','''public class Button {
 public interface OnPress{void onPress(Button b);}public static final Object DEFAULT_NARRATION=new Object();
 protected int x,y,width,height;public boolean active=true,visible=true;protected net.minecraft.network.chat.Component message;private final OnPress action;
 public Button(int x,int y,int w,int h,net.minecraft.network.chat.Component m,OnPress a,Object n){this.x=x;this.y=y;width=w;height=h;message=m;action=a;}
 public int getX(){return x;}public int getY(){return y;}public int getWidth(){return width;}public void setX(int v){x=v;}public void setY(int v){y=v;}public void setWidth(int v){width=v;}public net.minecraft.network.chat.Component getMessage(){return message;}public void setMessage(net.minecraft.network.chat.Component c){message=c;}public boolean isHoveredOrFocused(){return false;}
 protected void renderWidget(net.minecraft.client.gui.GuiGraphics g,int mx,int my,float p){}public void render(net.minecraft.client.gui.GuiGraphics g,int mx,int my,float p){if(visible)renderWidget(g,mx,my,p);}
 public boolean click(double mx,double my){if(!active||!visible||mx<x||mx>=x+width||my<y||my>=y+height)return false;action.onPress(this);return true;}
 }''')
 add('net.minecraft.client.gui.components.EditBox','''public class EditBox {
 public boolean visible=true;private boolean focused;private String value="";private int max=8,x,y,w,h;private net.minecraft.client.gui.Font font;
 public EditBox(net.minecraft.client.gui.Font f,int x,int y,int w,int h,net.minecraft.network.chat.Component c){font=f;this.x=x;this.y=y;this.w=w;this.h=h;}
 public void setMaxLength(int n){max=n;}public String getValue(){return value;}public void setValue(String s){value=s.substring(0,Math.min(s.length(),max));}public void setFocused(boolean f){focused=f;}public boolean isFocused(){return focused;}
 public void render(net.minecraft.client.gui.GuiGraphics g){if(!visible)return;g.fill(x,y,x+w,y+h,0xFF07111A);g.drawString(font,value,x+4,y+5,0xFFDDFFFF,false);}
 }''')
 add('net.minecraft.client.gui.screens.inventory.AbstractContainerScreen','''public class AbstractContainerScreen<T> {
 protected T menu;protected int imageWidth,imageHeight,leftPos,topPos;public int width=854,height=480;
 protected net.minecraft.client.gui.Font font=net.minecraft.client.Minecraft.getInstance().font;protected final java.util.List<Object> widgets=new java.util.ArrayList<>();
 public AbstractContainerScreen(T m,net.minecraft.world.entity.player.Inventory inv,net.minecraft.network.chat.Component t){menu=m;}
 protected void init(){leftPos=(width-imageWidth)/2;topPos=(height-imageHeight)/2;widgets.clear();}protected <W> W addRenderableWidget(W w){widgets.add(w);return w;}
 public void containerTick(){}public void renderBackground(net.minecraft.client.gui.GuiGraphics g){}public void onClose(){}public void removed(){}
 public void render(net.minecraft.client.gui.GuiGraphics g,int mx,int my,float pt){for(Object o:widgets){if(o instanceof net.minecraft.client.gui.components.Button b)b.render(g,mx,my,pt);if(o instanceof net.minecraft.client.gui.components.EditBox e)e.render(g);}}
 public boolean mouseClicked(double x,double y,int b){for(Object o:widgets)if(o instanceof net.minecraft.client.gui.components.Button a&&a.click(x,y))return true;return false;}
 public boolean keyPressed(int k,int s,int m){return false;}public boolean mouseDragged(double x,double y,int b,double dx,double dy){return false;}public boolean mouseReleased(double x,double y,int b){return false;}public boolean mouseScrolled(double x,double y,double d){return false;}
 protected void renderLabels(net.minecraft.client.gui.GuiGraphics g,int x,int y){}protected void renderBg(net.minecraft.client.gui.GuiGraphics g,float p,int x,int y){}
 }''')
 add('com.yourname.radaraddon.menu.MissileWarningMenu','public class MissileWarningMenu extends net.minecraft.world.inventory.AbstractContainerMenu {private final net.minecraft.core.BlockPos p;public MissileWarningMenu(int i,net.minecraft.core.BlockPos p){this.p=p;}public net.minecraft.core.BlockPos getBlockPos(){return p;}}')
 add('com.yourname.radaraddon.network.RadarAddonNetwork','''public class RadarAddonNetwork {public static final RadarAddonNetwork INSTANCE=new RadarAddonNetwork();public static MissileWarningDataPacket last;public static final java.util.List<Object> sent=new java.util.ArrayList<>();
 public static void sendToNearbyPlayers(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,Object o){if(o instanceof MissileWarningDataPacket m)last=m;}public void sendToServer(Object o){sent.add(o);}
 public static void sendToClient(net.minecraft.server.level.ServerPlayer sp,Object o){if(o instanceof MissileWarningDataPacket m)last=m;}}''')
 for cls,tail in [('MissileWarningRadiusPacket','int r'),('MissileWarningEngagePacket','java.util.UUID id'),('MissileWarningApsModePacket','int m'),('TogglePowerPacket','boolean b'),('AntennaBindPacket','net.minecraft.core.BlockPos dish,byte mode')]:
  constants='public static final int CIWS_VS_ON=9,CIWS_VS_OFF=8;' if cls=='MissileWarningApsModePacket' else 'public static final byte SHARE=1,EXCL=2,UNBIND=0;' if cls=='AntennaBindPacket' else ''
  add('com.yourname.radaraddon.network.'+cls,'public class '+cls+' {'+constants+' public '+cls+'(net.minecraft.core.BlockPos p,'+tail+'){} }')
 add('com.yourname.radaraddon.network.RequestSyncPacket','public record RequestSyncPacket(net.minecraft.core.BlockPos pos){}')
 add('com.yourname.radaraddon.network.AntennaDirectoryRow','public record AntennaDirectoryRow(net.minecraft.core.BlockPos pos,String callsign,float distM,String shipLabel,byte drive,String occupant,boolean mine,boolean myExcl,boolean otherExcl,boolean share,boolean canBind){}')
 add('com.yourname.radaraddon.network.AntennaDirectoryPacket','public class AntennaDirectoryPacket {public java.util.List<AntennaDirectoryRow> rows=java.util.List.of();public byte bindResult;public net.minecraft.core.BlockPos bound;public static String resultLabel(byte b){return b==1?"OK":"";}}')
 add('com.yourname.radaraddon.client.screen.AntennaBindUi','public class AntennaBindUi {public static void sendCallsign(net.minecraft.core.BlockPos p,String s,byte m){}}')
 add('com.yourname.radaraddon.client.screen.RadarGuiTheme','''public class RadarGuiTheme {public static void drawCircle(net.minecraft.client.gui.GuiGraphics g,int x,int y,int r,int c){g.g.setColor(new java.awt.Color(c,true));g.g.drawOval(x-r,y-r,2*r,2*r);}}''')
 add('com.yourname.radaraddon.client.screen.RadarWorkstationUi','public class RadarWorkstationUi {public static final int MIL_PHOS=0xFF3CFF6A,MIL_PHOS_DIM=0xFF1A8038,MIL_AMBER=0xFFE8A830,MIL_BG=0xFF030806,MIL_PANEL=0xFF071210,MIL_TEXT=0xFFB8E8C0,MIL_MUTED=0xFF4A7058,MIL_WARN=0xFFFF6040,MIL_FRIEND=0xFF3D8BFF;}')
 add('com.yourname.radaraddon.client.ShaderPipelineCompat','public class ShaderPipelineCompat {public static void pushPipeline(){}public static void popPipeline(){}public static void restoreAfterGui(){}}')
 add('com.yourname.radaraddon.client.worldmap.WorldMapApi','public class WorldMapApi {public static void restoreGuiAfterBlit(){}}')
 add('com.yourname.radaraddon.client.worldmap.WorldMapEngine','public class WorldMapEngine {public static final WorldMapEngine INSTANCE=new WorldMapEngine();public boolean mapOpen;public void noteView(WorldMapView v,int w,int h){}public int heightAt(int x,int z){return 64;}public String status(){return "实测地图 · 更新中";}}')
 add('com.yourname.radaraddon.client.worldmap.WorldMapCoords','public class WorldMapCoords {public static final int MAX_LOD=7,TILE=256;public static int span(int lod){return TILE<<lod;}}')
 add('com.yourname.radaraddon.client.worldmap.WorldMapPainter','''public class WorldMapPainter {public static void draw(net.minecraft.client.gui.GuiGraphics g,int x,int y,int w,int h,WorldMapView v){g.fill(x,y,x+w,y+h,0xFF142E40);g.g.setColor(new java.awt.Color(0x36524B));g.g.fillPolygon(new int[]{x,x+w/3,x+w/4,x+w/2,x+w/3,x},new int[]{y,y,y+h/4,y+h/2,y+h,y+h},6);}}''')
 f['net/minecraft/util/Mth.java']=f['net/minecraft/util/Mth.java'].replace('public static int floor','public static double clamp(double a,double b,double c){return Math.max(b,Math.min(a,c));} public static int floor')
 add('com.yourname.radaraddon.client.screen.EcsWeaponIcons','public class EcsWeaponIcons {public static boolean draw(net.minecraft.client.gui.GuiGraphics g,com.yourname.radaraddon.ecs2.EcsShooterState s,int x,int y){g.fill(x+2,y+2,x+14,y+14,0xFF8890A0);g.fill(x+5,y+5,x+11,y+11,0xFF404855);return true;}}')
 for rel in ['client/screen/EcsDeployPlan.java','client/screen/EcsPlanProj.java','client/screen/MissileWarningScreen.java','client/screen/EcsButton.java','client/worldmap/WorldMapView.java','client/screen/EcsUi.java','client/screen/EcsPpi.java','client/screen/EcsPpiView.java','client/screen/EcsHot.java','client/screen/EcsOption.java','client/ecs2/Ecs2ClientState.java']:
  f[base.BASE+rel]=(base.ROOT/'src/main/java'/base.BASE/rel).read_text(encoding='utf-8-sig')
 return f

HARNESS=r'''
import com.yourname.radaraddon.client.screen.*;import com.yourname.radaraddon.menu.*;import com.yourname.radaraddon.network.*;import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.aps.*;
import net.minecraft.core.*;import net.minecraft.network.chat.*;import net.minecraft.world.phys.*;import net.minecraft.client.gui.*;import java.util.*;import java.lang.reflect.*;
public class EcsScreenHarness {
 static int checks;static void check(boolean b,String m){if(!b)throw new AssertionError(m);checks++;}
 static Object get(Object o,String name)throws Exception{Field f=MissileWarningScreen.class.getDeclaredField(name);f.setAccessible(true);return f.get(o);}
 static void set(Object o,String name,Object value)throws Exception{Field f=MissileWarningScreen.class.getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
 static void init(MissileWarningScreen s)throws Exception{Method m=MissileWarningScreen.class.getDeclaredMethod("init");m.setAccessible(true);m.invoke(s);}
 static void page(MissileWarningScreen s,int p)throws Exception{Method m=MissileWarningScreen.class.getDeclaredMethod("changePage",int.class);m.setAccessible(true);m.invoke(s,p);}
 // ECS-1 compatibility checks keep their PNGs out of docs (ECS-2 previews are written by test_ecs2_screen.py).
 static final java.nio.file.Path OUT=java.nio.file.Path.of(System.getProperty("java.io.tmpdir"),"ecs-screen-compat");
 static void paint(MissileWarningScreen s,String name)throws Exception{GuiGraphics g=new GuiGraphics(s.width,s.height);s.render(g,-10,-10,0);check(g.depth()==0,"scissor restored");java.nio.file.Files.createDirectories(OUT);javax.imageio.ImageIO.write(g.image,"png",OUT.resolve(name+".png").toFile());}
 public static void main(String[] args)throws Exception{
  UUID a=new UUID(0,1),b=new UUID(0,2);var menu=new MissileWarningMenu(1,BlockPos.ZERO);var s=new MissileWarningScreen(menu,null,Component.literal("ECS"));s.width=854;s.height=480;init(s);
  paint(s,"unbound-render-fixture");
  var one=new MissileWarningTrack(a,new Vec3(180,80,-200),new Vec3(-2,0,1),280,"AGM",9,true,14,(byte)0,0);
  var two=new MissileWarningTrack(b,new Vec3(-200,90,100),new Vec3(1,0,-1),220,"CM",14,true,20,(byte)2,3);
  var three=new MissileWarningTrack(new UUID(0,3),new Vec3(300,110,250),new Vec3(-1,0,-1),390,"MSL",20,true,40,(byte)0,45);
  var stock=List.of(new EcsWeaponStock("radaraddon:portableantimissilemissile","item.radaraddon.portableantimissilemissile",12,8));
  s.receive(new MissileWarningDataPacket(BlockPos.ZERO,Vec3.ZERO,List.of(one,two,three),1000,2,8,4,true,EcsSensorState.ACTIVE,new BlockPos(4,64,4),"SEA-01",Vec3.ZERO,850,36,stock));
  EcsLayout l=EcsLayout.fit(s.width,s.height);s.render(new GuiGraphics(854,480),-10,-10,0);
  int rowX=l.sideX()+10,rowY=l.bodyY()+12;s.mouseClicked(rowX,rowY,0);
  int sent=RadarAddonNetwork.sent.size();int sent2=com.yourname.radaraddon.ecs2.Ecs2Network.toServer.size();s.mouseClicked(rowX,rowY,0);
  check(sent==RadarAddonNetwork.sent.size()&&sent2==com.yourname.radaraddon.ecs2.Ecs2Network.toServer.size(),"second ladder click never fires");
  check(a.equals(get(s,"selected")),"ladder row selects UUID");paint(s,"wide-render-fixture");
  s.receive(new MissileWarningDataPacket(BlockPos.ZERO,Vec3.ZERO,List.of(two,one,three),1000,2,8,4,true,EcsSensorState.ACTIVE,new BlockPos(4,64,4),"SEA-01",Vec3.ZERO,850,36,stock));
  check(a.equals(get(s,"selected")),"packet reorder preserves selection identity");
  s.render(new GuiGraphics(854,480),-10,-10,0);EcsButton engage=(EcsButton)get(s,"engage");s.mouseClicked(engage.getX()+4,engage.getY()+4,0);
  check(RadarAddonNetwork.sent.get(RadarAddonNetwork.sent.size()-1) instanceof MissileWarningEngagePacket,"explicit engage key fires");
  set(s,"receivedNanos",System.nanoTime()-2_000_000_000L);s.render(new GuiGraphics(854,480),-10,-10,0);sent=RadarAddonNetwork.sent.size();s.mouseClicked(engage.getX()+4,engage.getY()+4,0);check(sent==RadarAddonNetwork.sent.size(),"stale connection disables fire");
  set(s,"receivedNanos",System.nanoTime());
  AntennaDirectoryPacket d=new AntennaDirectoryPacket();d.rows=List.of(new AntennaDirectoryRow(new BlockPos(4,64,4),"SEA-01",18,"旗舰",(byte)0,"ECS",true,true,false,false,true),new AntennaDirectoryRow(new BlockPos(5,64,4),"SEA-02",40,"护卫舰",(byte)0,"SR",false,false,false,true,true));d.bound=d.rows.get(0).pos();d.bindResult=1;s.updateAntennaDirectory(d);page(s,MissileWarningScreen.PAGE_ANTENNA);paint(s,"antenna-render-fixture");
  for(int[] wh:new int[][]{{460,320},{320,240}}){s.width=wh[0];s.height=wh[1];init(s);for(int p=0;p<5;p++){page(s,p);paint(s,"compact-"+wh[0]+"-page"+p);}}
  page(s,MissileWarningScreen.PAGE_WEAPONS);paint(s,"weapons-320");s.width=854;s.height=480;init(s);paint(s,"weapons-854");int before=RadarAddonNetwork.sent.size();for(int i=0;i<20;i++)s.containerTick();check(RadarAddonNetwork.sent.size()==before+1,"refresh polls while open");
  s.removed();check(!com.yourname.radaraddon.client.worldmap.WorldMapEngine.INSTANCE.mapOpen,"map lifecycle closes");
  System.out.println("PASS ECS Screen "+checks+" assertions; actual paint/input with AWT boundary fixture, not Minecraft screenshots");
 }
}
'''
if __name__=='__main__':
 f=tree();f['EcsScreenHarness.java']=HARNESS
 r=base.run(f,'EcsScreenHarness');print(r.stdout,r.stderr);assert r.returncode==0
