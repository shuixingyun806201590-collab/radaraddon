"""LZ-1 panel: the REAL BeamPdScreen / BeamPdPanel / BeamPdView / BeamPdStatus / BeamPdTuning / SeaRamMode compiled against
the AWT GuiGraphics fixture of test_searam_screen.py (Minecraft-like metrics: ASCII 6 px, other glyphs 9 px) and painted in
several states: everything inside the panel, no text cut or overlapping in normal states, the read-outs the player needs
(FE bar and draw per second, weather efficiency clear / rain / thunder, phase and damage %, ECS station, last target /
result / kills, range ring), five buttons (four modes + mobs) sent as vanilla container button ids. PNGs are NOT game
screenshots. Each mutant must fail. Run: python tools/ai/test_beam_pd_screen.py [--png]
"""
import sys
import ecs2_fixtures as fx
import test_searam_screen as base

OUT = fx.ROOT / "docs/ai/assets/beam_pd"
S = dict(base.S)
S.pop("com.yourname.radaraddon.antimissile.SeaRamMenu", None)
S.pop("com.yourname.radaraddon.antimissile.SeaRamBlockEntity", None)
S["com.yourname.radaraddon.beampd.BeamPdMenu"] = ("public class BeamPdMenu {public final int containerId=9;public final int[] d=new int[BeamPdStatus.DATA_COUNT];"
                                                  "public int get(int i){return d[i];}}")

RUN = r'''
package com.yourname.radaraddon.beampd.client;
import com.yourname.radaraddon.beampd.*;import com.yourname.radaraddon.antimissile.SeaRamMode;import net.minecraft.client.gui.*;
public class BeamScreenRun {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static BeamPdMenu menu(int ek,int draw10,int phase,int mode,boolean mobs,boolean leased,int dx,int dy,int dz,int left,int wx,int res,int src,int dist,int brg,int yaw,int kills,int dose){
  BeamPdMenu m=new BeamPdMenu();int[] d=m.d;d[BeamPdStatus.D_ENERGY_K]=ek;d[BeamPdStatus.D_CAP_K]=120;d[BeamPdStatus.D_DRAW_S]=draw10;d[BeamPdStatus.D_PHASE]=phase;
  d[BeamPdStatus.D_MODE]=mode;d[BeamPdStatus.D_MOBS]=mobs?1:0;d[BeamPdStatus.D_LEASED]=leased?1:0;d[BeamPdStatus.D_ECS_DX]=dx;d[BeamPdStatus.D_ECS_DY]=dy;d[BeamPdStatus.D_ECS_DZ]=dz;
  d[BeamPdStatus.D_LEASE_LEFT]=left;d[BeamPdStatus.D_WEATHER]=wx;d[BeamPdStatus.D_RESULT]=res;d[BeamPdStatus.D_SOURCE]=src;d[BeamPdStatus.D_TGT_DIST]=dist;d[BeamPdStatus.D_TGT_BRG10]=brg;
  d[BeamPdStatus.D_YAW10]=yaw;d[BeamPdStatus.D_PITCH10]=150;d[BeamPdStatus.D_KILLS]=kills;d[BeamPdStatus.D_DOSE_PCT]=dose;return m;}
 static GuiGraphics paint(BeamPdMenu m,String name,boolean strict,String... must){
  BeamPdScreen s=new BeamPdScreen(m,null,null);s.init();GuiGraphics g=new GuiGraphics(480,300);s.render(g,-1,-1,0f);
  int L=(480-BeamPdPanel.W)/2,T=(300-BeamPdPanel.H)/2;
  for(int[] b:g.boxes)req(b[0]>=L&&b[1]>=T&&b[2]<=L+BeamPdPanel.W&&b[3]<=T+BeamPdPanel.H,name+": fill inside "+java.util.Arrays.toString(b));
  for(int[] b:g.texts)req(b[0]>=L&&b[1]>=T&&b[2]<=L+BeamPdPanel.W-2&&b[3]<=T+BeamPdPanel.H,name+": text inside "+java.util.Arrays.toString(b));
  if(strict){req(s.font().cuts==0,name+": no text cut");
   for(int i=0;i<g.texts.size();i++)for(int j=i+1;j<g.texts.size();j++){int[] a=g.texts.get(i),b=g.texts.get(j);
    req(!(a[0]<b[2]&&b[0]<a[2]&&a[1]<b[3]&&b[1]<a[3]),name+": '"+g.strings.get(i)+"' overlaps '"+g.strings.get(j)+"'");}}
  int sx0=L+BeamPdPanel.SCOPE_CX-BeamPdPanel.SCOPE_R-2,sx1=L+BeamPdPanel.SCOPE_CX+BeamPdPanel.SCOPE_R+3,sy0=T+BeamPdPanel.SCOPE_CY-BeamPdPanel.SCOPE_R-2,sy1=T+BeamPdPanel.SCOPE_CY+BeamPdPanel.SCOPE_R+3;
  for(int i=0;i<g.texts.size();i++){int[] b=g.texts.get(i);if(g.strings.get(i).equals("N"))continue;req(!(b[0]<sx1&&sx0<b[2]&&b[1]<sy1&&sy0<b[3]),name+": '"+g.strings.get(i)+"' over the scope");}
  for(String w:must)req(g.strings.contains(w),name+": shows '"+w+"' in "+g.strings);
  if(System.getProperty("png")!=null){try{java.io.File f=new java.io.File(System.getProperty("png"),"beam-pd-panel-"+name+".png");f.getParentFile().mkdirs();
   javax.imageio.ImageIO.write(g.image.getSubimage(L-4,T-4,BeamPdPanel.W+8,BeamPdPanel.H+8),"png",f);}catch(Exception e){throw new RuntimeException(e);}}
  return g;}
 public static void main(String[] a){
  paint(menu(120,0,0,0,false,false,0,0,0,0,100,0,0,-1,0,1800,0,0),"auto-clear-idle",true,
   "电量 120k/120k","耗电 0 FE/s","天气 晴 · 效能 100%","状态 收拢","ECS 未接管","本地 自主+ECS · 自主拦截","最近目标 —","结果 —","来源 — · 击毁 0","模式 自主+ECS","射程 600","生物:关");
  paint(menu(64,600,3,0,true,true,10,1,-20,58,50,BeamPdStatus.R_LASING,BeamPdStatus.S_ECS,312,-900,-900,3,45),"ecs-rain-lasing",true,
   "电量 64k/120k","耗电 6000 FE/s","天气 雨 · 效能 50%","状态 照射 · 毁伤 45%","指向 090° 俯仰 15°","ECS 接管 · 剩 2.9s","交战站 Δ+10,+1,-20",
   "最近目标 312 格 090°","结果 照射中","来源 ECS · 击毁 3","射程 600 · 生物 128","生物:开");
  paint(menu(0,0,0,3,false,false,0,0,0,0,25,BeamPdStatus.R_NO_POWER,BeamPdStatus.S_AUTO,80,0,0,0,0),"off-thunder-nopower",true,
   "电量 0k/120k","天气 雷暴 · 效能 25%","结果 电量不足","模式 停火");
  paint(menu(120,32000,4,1,true,true,-32000,-32000,-32000,32000,100,BeamPdStatus.R_FRIENDLY,BeamPdStatus.S_REDSTONE,32000,1799,1799,32000,100),"extreme",false);
  for(int i=0;i<BeamPdPanel.BUTTONS;i++){int[] r=BeamPdPanel.buttonRect(i);req(r[0]>=0&&r[0]+r[2]<=BeamPdPanel.W&&r[1]+r[3]<=BeamPdPanel.H,"button "+i+" inside");
   req(BeamPdPanel.buttonAt(r[0]+r[2]/2.0,r[1]+r[3]/2.0)==i,"button "+i+" hit");}
  BeamPdScreen s=new BeamPdScreen(menu(5,0,0,0,false,false,0,0,0,0,100,0,0,-1,0,0,0,0),null,null);s.init();
  int L=(480-BeamPdPanel.W)/2,T=(300-BeamPdPanel.H)/2;
  int[] r2=BeamPdPanel.buttonRect(2);req(s.mouseClicked(L+r2[0]+3,T+r2[1]+3,0)&&s.minecraft.gameMode.clicks.get(0)[1]==SeaRamMode.REDSTONE.code,"click REDSTONE");
  int[] r4=BeamPdPanel.buttonRect(4);req(s.mouseClicked(L+r4[0]+3,T+r4[1]+3,0)&&s.minecraft.gameMode.clicks.get(1)[1]==BeamPdStatus.BTN_MOBS,"click mobs switch");
  req(!s.mouseClicked(L+5,T+40,0)&&s.minecraft.gameMode.clicks.size()==2,"outside buttons: nothing");
  req(BeamPdStatus.weatherLabel(100).equals("晴")&&BeamPdStatus.weatherLabel(50).equals("雨")&&BeamPdStatus.weatherLabel(25).equals("雷暴"),"weather labels");
  req(BeamPdView.bearing(180f)==0&&BeamPdView.bearing(-90f)==90,"bearing");
  System.out.println("PASS beam pd screen "+n);
 }
}
'''

REAL = ["beampd/client/BeamPdScreen.java", "beampd/client/BeamPdPanel.java", "beampd/client/BeamPdView.java",
        "beampd/BeamPdStatus.java", "beampd/BeamPdTuning.java", "antimissile/SeaRamMode.java"]

MUTANTS = [
    ("beampd/client/BeamPdPanel.java", "COL_X = 130,", "COL_X = 96,"),
    ("beampd/client/BeamPdPanel.java", "BTN_Y = H - 24,", "BTN_Y = H - 10,"),
    ("beampd/client/BeamPdPanel.java", "String cut = f.width(s) <= maxW ? s : f.plainSubstrByWidth(s, maxW);", "String cut = s;"),
    ("beampd/client/BeamPdPanel.java", "if (rx >= r[0] && rx < r[0] + r[2] && ry >= r[1] && ry < r[1] + r[3]) return i;", "if (rx >= r[0] && rx < r[0] + r[2] && ry >= r[1] && ry < r[1] + r[3]) return 4 - i;"),
    ("beampd/client/BeamPdView.java", "d.applyAsInt(BeamPdStatus.D_DRAW_S) * 10", "d.applyAsInt(BeamPdStatus.D_DRAW_S)"),
    ("beampd/BeamPdStatus.java", "return pct >= 100 ? \"晴\" : pct >= 50 ? \"雨\" : \"雷暴\";", "return pct >= 100 ? \"晴\" : \"雨\";"),
    ("beampd/client/BeamPdScreen.java", "minecraft.gameMode.handleInventoryButtonClick(menu.containerId, i);", "minecraft.gameMode.handleInventoryButtonClick(menu.containerId, i + 1);"),
    ("beampd/client/BeamPdPanel.java", "String foot = \"射程 \" + (int) BeamPdTuning.RANGE", "String foot = \"射程 \" + 400"),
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
    t.raw("com/yourname/radaraddon/beampd/client/BeamScreenRun.java", RUN)
    return t


def run(t, png=False):
    main = "com.yourname.radaraddon.beampd.client.BeamScreenRun"
    if not png:
        return fx.compile_run(t, main)
    base.OUT = OUT
    import os, subprocess, tempfile
    from pathlib import Path
    with tempfile.TemporaryDirectory(prefix="bpd-") as d:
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
        r = subprocess.run([fx.java(), "-Djava.awt.headless=true", "-Dpng=" + str(OUT), "-cp", str(p / "c"), main],
                           capture_output=True, text=True, env=env)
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
            print("MUTANT SURVIVED:", m[0], m[1][:90])
            return 1
        if out2.startswith("COMPILE"):
            print("MUTANT DOES NOT COMPILE:", m[0], out2[:800])
            return 1
        caught += 1
    print("PASS beam pd screen mutants %d/%d caught" % (caught, len(MUTANTS)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
