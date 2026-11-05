"""RAM-1 SeaRAM panel: the REAL SeaRamScreen / SeaRamPanel / SeaRamView / SeaRamControl / SeaRamMode compiled with javac
against an AWT GuiGraphics fixture (as test_ecs_screen.py) and painted in several states. Text is measured with Minecraft-like
font metrics (ASCII 6 px, other glyphs 9 px). Checks: everything inside the panel, no text cut or overlapping in normal
states, the strings the player needs (ammo, cooldown, pointing, mode, ECS station, last target / result), mode buttons
clickable and sent as vanilla container button ids, compass bearing and magazine cells. PNGs are NOT game screenshots.
Each mutant must fail. Run: python tools/ai/test_searam_screen.py [--png]
"""
import sys
from pathlib import Path
import ecs2_fixtures as fx

OUT = fx.ROOT / "docs/ai/assets/searam"
S = {}


def stub(name, body):
    S[name] = body


stub("net.minecraft.network.chat.Component", "public class Component {public static Component literal(String s){return new Component();}}")
stub("net.minecraft.world.entity.player.Inventory", "public class Inventory {}")
stub("net.minecraft.client.gui.Font", '''public class Font {public final java.awt.Font awt=new java.awt.Font(java.awt.Font.SANS_SERIF,java.awt.Font.PLAIN,9);public int cuts;
 public int width(String s){int w=0;for(int i=0;i<s.length();i++)w+=s.charAt(i)<128?6:9;return w;}
 public String plainSubstrByWidth(String s,int max){cuts++;int i=0;while(i<s.length()&&width(s.substring(0,i+1))<=max)i++;return s.substring(0,i);} }''')
stub("net.minecraft.client.gui.GuiGraphics", '''public class GuiGraphics {
 public final java.awt.image.BufferedImage image;public final java.awt.Graphics2D g;public final java.util.List<int[]> boxes=new java.util.ArrayList<>(),texts=new java.util.ArrayList<>();public final java.util.List<String> strings=new java.util.ArrayList<>();
 public GuiGraphics(int w,int h){image=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_ARGB);g=image.createGraphics();g.setColor(new java.awt.Color(0x293544));g.fillRect(0,0,w,h);}
 public void fill(int x,int y,int x2,int y2,int c){boxes.add(new int[]{Math.min(x,x2),Math.min(y,y2),Math.max(x,x2),Math.max(y,y2)});g.setColor(new java.awt.Color(c,true));g.fillRect(Math.min(x,x2),Math.min(y,y2),Math.abs(x2-x),Math.abs(y2-y));}
 public int drawString(Font f,String s,int x,int y,int c,boolean shadow){strings.add(s);if(!s.isEmpty())texts.add(new int[]{x,y,x+f.width(s),y+9});g.setFont(f.awt);g.setColor(new java.awt.Color(c,true));g.drawString(s,x,y+8);return x+f.width(s);} }''')
stub("net.minecraft.client.multiplayer.MultiPlayerGameMode", "public class MultiPlayerGameMode {public final java.util.List<int[]> clicks=new java.util.ArrayList<>();public void handleInventoryButtonClick(int c,int id){clicks.add(new int[]{c,id});}}")
stub("net.minecraft.client.Minecraft", "public class Minecraft {public net.minecraft.client.multiplayer.MultiPlayerGameMode gameMode=new net.minecraft.client.multiplayer.MultiPlayerGameMode();}")
stub("net.minecraft.client.gui.screens.inventory.AbstractContainerScreen", '''public class AbstractContainerScreen<T> {
 protected T menu;protected int imageWidth,imageHeight,leftPos,topPos,inventoryLabelY,titleLabelY;public int width=480,height=300;
 protected net.minecraft.client.gui.Font font=new net.minecraft.client.gui.Font();public net.minecraft.client.Minecraft minecraft=new net.minecraft.client.Minecraft();
 public AbstractContainerScreen(T m,net.minecraft.world.entity.player.Inventory inv,net.minecraft.network.chat.Component t){menu=m;}
 public void init(){leftPos=(width-imageWidth)/2;topPos=(height-imageHeight)/2;}public net.minecraft.client.gui.Font font(){return font;}
 public void renderBackground(net.minecraft.client.gui.GuiGraphics g){}
 public void render(net.minecraft.client.gui.GuiGraphics g,int mx,int my,float pt){renderBg(g,pt,mx,my);renderLabels(g,mx,my);}
 public boolean mouseClicked(double x,double y,int b){return false;}
 protected void renderLabels(net.minecraft.client.gui.GuiGraphics g,int x,int y){}protected void renderBg(net.minecraft.client.gui.GuiGraphics g,float p,int x,int y){} }''')
stub("com.yourname.radaraddon.antimissile.SeaRamMenu", "public class SeaRamMenu {public final int containerId=7;public final int[] d=new int[SeaRamControl.DATA_COUNT];public int get(int i){return d[i];}}")
stub("com.yourname.radaraddon.antimissile.SeaRamBlockEntity", "public class SeaRamBlockEntity {public static final int COOLDOWN_TICKS=30;}")
stub("com.yourname.radaraddon.client.screen.RadarWorkstationUi", "public class RadarWorkstationUi {public static final int MIL_PHOS=0xFF3CFF6A,MIL_PHOS_DIM=0xFF1A8038,MIL_AMBER=0xFFE8A830,MIL_BG=0xFF030806,MIL_PANEL=0xFF071210,MIL_TEXT=0xFFB8E8C0,MIL_MUTED=0xFF4A7058,MIL_WARN=0xFFFF6040,MIL_FRIEND=0xFF3D8BFF;}")

RUN = r'''
package com.yourname.radaraddon.antimissile.client;
import com.yourname.radaraddon.antimissile.*;import net.minecraft.client.gui.*;
public class RamScreenRun {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static SeaRamMenu menu(int ammo,int cd,int yaw,int mode,boolean leased,int dx,int dy,int dz,int left,int res,int src,int age,int dist,int brg,boolean rs){
  SeaRamMenu m=new SeaRamMenu();int[] d=m.d;d[SeaRamControl.D_AMMO]=ammo;d[SeaRamControl.D_COOLDOWN]=cd;d[SeaRamControl.D_YAW10]=yaw;d[SeaRamControl.D_PITCH10]=120;
  d[SeaRamControl.D_MODE]=mode;d[SeaRamControl.D_LEASED]=leased?1:0;d[SeaRamControl.D_ECS_DX]=dx;d[SeaRamControl.D_ECS_DY]=dy;d[SeaRamControl.D_ECS_DZ]=dz;d[SeaRamControl.D_LEASE_LEFT]=left;
  d[SeaRamControl.D_RESULT]=res;d[SeaRamControl.D_SOURCE]=src;d[SeaRamControl.D_SHOT_AGE]=age;d[SeaRamControl.D_TGT_DIST]=dist;d[SeaRamControl.D_TGT_BRG10]=brg;d[SeaRamControl.D_POWERED]=rs?1:0;return m;}
 static GuiGraphics paint(SeaRamMenu m,String name,boolean strict,String... must){
  SeaRamScreen s=new SeaRamScreen(m,null,null);s.init();GuiGraphics g=new GuiGraphics(480,300);s.render(g,-1,-1,0f);
  int L=(480-SeaRamPanel.W)/2,T=(300-SeaRamPanel.H)/2;
  for(int[] b:g.boxes)req(b[0]>=L&&b[1]>=T&&b[2]<=L+SeaRamPanel.W&&b[3]<=T+SeaRamPanel.H,name+": fill inside the panel "+java.util.Arrays.toString(b));
  for(int[] b:g.texts)req(b[0]>=L&&b[1]>=T&&b[2]<=L+SeaRamPanel.W-2&&b[3]<=T+SeaRamPanel.H,name+": text inside the panel "+java.util.Arrays.toString(b));
  if(strict){req(s.font().cuts==0,name+": no text cut");
   for(int i=0;i<g.texts.size();i++)for(int j=i+1;j<g.texts.size();j++){int[] a=g.texts.get(i),b=g.texts.get(j);
    boolean ov=a[0]<b[2]&&b[0]<a[2]&&a[1]<b[3]&&b[1]<a[3];req(!ov,name+": '"+g.strings.get(i)+"' overlaps '"+g.strings.get(j)+"'");}}
  for(String w:must)req(g.strings.contains(w),name+": shows '"+w+"' in "+g.strings);
  if(System.getProperty("png")!=null){try{java.io.File f=new java.io.File(System.getProperty("png"),"searam-panel-"+name+".png");f.getParentFile().mkdirs();
   javax.imageio.ImageIO.write(g.image.getSubimage(L-4,T-4,SeaRamPanel.W+8,SeaRamPanel.H+8),"png",f);}catch(Exception e){throw new RuntimeException(e);}}
  return g;}
 public static void main(String[] a){
  // A: fresh turret, AUTO, full, nothing seen yet.
  paint(menu(11,0,1800,0,false,0,0,0,0,0,0,-1,-1,0,false),"auto-idle",true,"弹仓 11/11","冷却 0.0s","指向 000° 俯仰 12°","ECS 未接管","本地 自主+ECS · 自己拦截","最近目标 —","结果 —","模式 自主+ECS");
  // B: ECS holds it, just fired at a threat to the east, cooling.
  paint(menu(8,18,-900,0,true,10,1,-20,58,SeaRamControl.R_LAUNCHED,SeaRamControl.S_ECS,12,312,-900,false),"ecs-fired",true,
   "弹仓 8/11","冷却 0.9s","指向 090° 俯仰 12°","ECS 接管 · 剩 2.9s","交战站 Δ+10,+1,-20","最近目标 312 格 090°","结果 已发射","来源 ECS · 上发 0.6s 前");
  // C: empty, OFF, refused a friendly, redstone on.
  paint(menu(0,0,0,3,false,0,0,0,0,SeaRamControl.R_FRIENDLY,SeaRamControl.S_REDSTONE,640,80,0,true),"off-empty",true,"弹仓 0/11","结果 IFF 友方弹药·拒射","红石 有信号","模式 停火");
  // D: worst-case numbers stay inside (may be cut, never outside).
  paint(menu(11,30,-1800,1,true,-32000,-32000,-32000,32000,SeaRamControl.R_HOLD,SeaRamControl.S_AUTO,32000,32000,1799,true),"extreme",false);
  // Mode buttons: inside, apart from the scope / column text, click -> vanilla container button id.
  for(int i=0;i<4;i++){int[] r=SeaRamPanel.modeRect(i);req(r[0]>=0&&r[0]+r[2]<=SeaRamPanel.W&&r[1]+r[3]<=SeaRamPanel.H,"button "+i+" inside");
   req(SeaRamPanel.modeAt(r[0]+r[2]/2.0,r[1]+r[3]/2.0)==i,"button "+i+" hit");}
  SeaRamScreen s=new SeaRamScreen(menu(5,0,0,0,false,0,0,0,0,0,0,-1,-1,0,false),null,null);s.init();
  int L=(480-SeaRamPanel.W)/2,T=(300-SeaRamPanel.H)/2;int[] r2=SeaRamPanel.modeRect(2);
  req(s.mouseClicked(L+r2[0]+3,T+r2[1]+3,0)&&s.minecraft.gameMode.clicks.size()==1&&s.minecraft.gameMode.clicks.get(0)[0]==7&&s.minecraft.gameMode.clicks.get(0)[1]==SeaRamMode.REDSTONE.code,"click REDSTONE");
  req(!s.mouseClicked(L+5,T+40,0)&&s.minecraft.gameMode.clicks.size()==1,"click outside buttons does nothing");
  req(!s.mouseClicked(L+r2[0]+3,T+r2[1]+3,1)&&s.minecraft.gameMode.clicks.size()==1,"right button ignored");
  // Compass bearing of Minecraft yaw: 180 north, -90 east, 0 south, 90 west.
  req(SeaRamView.bearing(180f)==0&&SeaRamView.bearing(-90f)==90&&SeaRamView.bearing(0f)==180&&SeaRamView.bearing(90f)==270,"bearing");
  // Magazine: the loaded rounds are the last cells (fired from cell 0, top-left).
  for(int k=0;k<=11;k++){int c=0;for(int i=0;i<11;i++)if(SeaRamControl.cellLoaded(i,k)){c++;req(i>=11-k,"cell order");}req(c==k,"lit cells = "+k);}
  System.out.println("PASS searam screen "+n);
 }
}
'''

REAL = ["antimissile/client/SeaRamScreen.java", "antimissile/client/SeaRamPanel.java", "antimissile/client/SeaRamView.java",
        "antimissile/SeaRamControl.java", "antimissile/SeaRamMode.java", "antimissile/SeaRamGeometry.java"]

MUTANTS = [
    ("antimissile/client/SeaRamPanel.java", "COL_X = 130,", "COL_X = 96,"),
    ("antimissile/client/SeaRamPanel.java", "BTN_Y = H - 24,", "BTN_Y = H - 10,"),
    ("antimissile/client/SeaRamPanel.java", "if (rx >= r[0] && rx < r[0] + r[2] && ry >= r[1] && ry < r[1] + r[3]) return i;", "if (rx >= r[0] && rx < r[0] + r[2] && ry >= r[1] && ry < r[1] + r[3]) return 3 - i;"),
    ("antimissile/client/SeaRamPanel.java", "String cut = f.width(s) <= maxW ? s : f.plainSubstrByWidth(s, maxW);", "String cut = s;"),
    ("antimissile/client/SeaRamView.java", "Math.round(yaw + 180f)", "Math.round(yaw)"),
    ("antimissile/client/SeaRamView.java", "(short) d.applyAsInt(SeaRamControl.D_ECS_DX)", "d.applyAsInt(SeaRamControl.D_ECS_DY)"),
    ("antimissile/client/SeaRamScreen.java", "minecraft.gameMode.handleInventoryButtonClick(menu.containerId, i);", "minecraft.gameMode.handleInventoryButtonClick(menu.containerId, i + 1);"),
    ("antimissile/SeaRamControl.java", "return cell >= SeaRamGeometry.CELLS - Math.max(0, Math.min(SeaRamGeometry.CELLS, ammo))", "return cell < Math.max(0, Math.min(SeaRamGeometry.CELLS, ammo))"),
]


def tree(over=None):
    t = fx.base_tree()
    for k, v in S.items():
        t.add(k, v)
    for rel in REAL:
        t.real(rel)
    if over:
        rel, old, new = over
        k = fx.PKG + rel
        assert t.files[k].count(old) == 1, (rel, old)
        t.files[k] = t.files[k].replace(old, new)
    t.raw("com/yourname/radaraddon/antimissile/client/RamScreenRun.java", RUN)
    return t


def run(t, png=False):
    if not png:
        return fx.compile_run(t, "com.yourname.radaraddon.antimissile.client.RamScreenRun")
    import os, subprocess, tempfile
    with tempfile.TemporaryDirectory(prefix="ram-") as d:
        p = Path(d)
        for k, v in t.files.items():
            (p / "src" / k).parent.mkdir(parents=True, exist_ok=True)
            (p / "src" / k).write_text(v, encoding="utf-8")
        c = subprocess.run([fx.javac(), "-encoding", "UTF-8", "-nowarn", "-d", str(p / "c"), *map(str, (p / "src").rglob("*.java"))],
                           capture_output=True, text=True)
        if c.returncode:
            return False, c.stdout + c.stderr
        env = dict(os.environ)
        env.pop("JAVA_TOOL_OPTIONS", None)
        r = subprocess.run([fx.java(), "-Djava.awt.headless=true", "-Dpng=" + str(OUT), "-cp", str(p / "c"),
                            "com.yourname.radaraddon.antimissile.client.RamScreenRun"], capture_output=True, text=True, env=env)
        return r.returncode == 0, r.stdout + r.stderr


def main():
    ok, out = run(tree(), "--png" in sys.argv)
    print("\n".join(x for x in out.strip().splitlines() if "Picked up" not in x)[-3000:])
    if not ok:
        return 1
    caught = 0
    for m in MUTANTS:
        ok2, out2 = run(tree(m))
        if ok2:
            print("MUTANT SURVIVED:", m[0], m[1][:80])
            return 1
        if out2.startswith("COMPILE"):
            print("MUTANT DOES NOT COMPILE:", m[0], out2[:800])
            return 1
        caught += 1
    print("PASS searam screen mutants %d/%d caught" % (caught, len(MUTANTS)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
