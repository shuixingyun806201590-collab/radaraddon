"""AR-ANT B: the airborne ANT page uses the same panel/style as the search and fire-control ANT pages.

Compiles the REAL client/screen/AntennaBindPanel.java, AntennaBindUi.java, RadarFieldFocus.java and
network/AntennaDirectoryRow.java against an AWT GuiGraphics fixture, lays the panel out with each screen's own
layout formula (replicated below, and pinned by source contracts), and checks: buttons inside the page and the
GUI, no overlaps, list/header/info do not collide, clicks send the right packet, the "in use" line.
PNG previews go to --out (default: system temp). They are NOT game screenshots.

Run: python tools/ai/test_airborne_ant_screen.py [--out DIR]
"""
from pathlib import Path
import json
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SCR = J / "client/screen"
FAIL = 0


def check(cond, msg):
    global FAIL
    print(("PASS " if cond else "FAIL ") + msg)
    if not cond:
        FAIL += 1


def clamp(v, lo, hi):
    return max(lo, min(hi, v))


def fit(sw, sh, fill, mw, mh):
    aw, ah = max(mw, sw - 8), max(mh, sh - 8)
    return clamp(int(aw * fill), mw, aw), clamp(int(ah * fill), mh, ah)


def search_geom(sw, sh):
    w, h = fit(sw, sh, 0.98, 560, 340)
    left, top = (sw - w) // 2, (sh - h) // 2
    chrome, soft, pad = 18, 40, 8
    rail = clamp(w * 38 // 100, 200, 280)
    inner = h - chrome - soft - 4
    rs = clamp(min(w - rail - pad * 3, inner - 4), 200, 480)
    panel_x = pad + rs + pad
    panel_w = w - panel_x - pad
    list_y = chrome + 76
    btn_bar = h - soft + 4
    x, tool = left + panel_x, top + list_y
    return dict(name="search", gui=[left, top, w, h], x=x, tool=tool, w=panel_w, bottom=top + btn_bar - 6,
                page=[x - 2, tool - 14, panel_w + 4, top + btn_bar - 4 - (tool - 14)], extra=[], avoid=[])


def tracking_geom(sw, sh):
    w, h = fit(sw, sh, 0.97, 580, 340)
    left, top = (sw - w) // 2, (sh - h) // 2
    soft_y = h - 48
    col_left = max(96, min(118, w // 7))
    queue_w = max(96, min(118, w // 6))
    queue_x = w - queue_w - 6
    sa_y, sa_x, gap = 18, col_left + 4, 6
    mid = queue_x - sa_x - gap
    weap_w = max(140, min(220, mid * 42 // 100))
    sa_budget = mid - weap_w - gap
    avail = soft_y - sa_y - 4
    echo_h = max(72, min(110, avail // 3))
    sa = max(140, min(sa_budget, avail - echo_h - 14))
    weap_x = sa_x + sa + gap
    x, tool, pw = left + weap_x, top + sa_y - 2, w - weap_x - 6
    return dict(name="tracking", gui=[left, top, w, h], x=x, tool=tool, w=pw, bottom=top + soft_y - 4,
                page=[x - 2, tool - 2, pw + 4, top + soft_y - 4 - (tool - 2)], extra=[], avoid=[])


def airborne_geom(sw, sh):
    w, h = fit(sw, sh, 0.96, 640, 380)
    left, top = (sw - w) // 2, (sh - h) // 2
    pad, title_h, rail_h = 8, 16, 36
    inner_x, inner_y = left + pad, top + title_h + 2
    inner_w, inner_h = w - pad * 2, h - title_h - rail_h - 4
    rail_y = top + h - rail_h
    ppi = clamp(min(inner_h - 6, int(inner_w * 0.58) - 4), 220, 400)
    ppi_x, ppi_y = inner_x, inner_y + 12
    attk_x = ppi_x + ppi + 8
    area_h = min(ppi, rail_y - 2 - ppi_y)
    x, tool, aw = ppi_x + 6, ppi_y + 10, ppi - 12
    dl_y = ppi_y + area_h - 12 - 6
    extra = [["dl-input", x + 22, dl_y, 52, 12], ["dl-bind", x + 76, dl_y, 32, 12], ["dl-auto", x + 110, dl_y, 32, 12]]
    return dict(name="airborne", gui=[left, top, w, h], x=x, tool=tool, w=aw, bottom=dl_y - 6,
                page=[ppi_x, ppi_y, ppi, area_h], extra=extra,
                avoid=[["right-column", attk_x, top, left + w - attk_x, h], ["rail", left, rail_y, w, top + h - rail_y]])


STUBS = {
    "org/jetbrains/annotations/Nullable.java": "package org.jetbrains.annotations;\npublic @interface Nullable {}",
    "net/minecraft/core/BlockPos.java": """package net.minecraft.core;
public record BlockPos(int getX,int getY,int getZ) {}""",
    "net/minecraft/network/chat/Component.java": """package net.minecraft.network.chat;
public record Component(String text){public static Component literal(String s){return new Component(s);}public String getString(){return text;}}""",
    "net/minecraft/client/gui/Font.java": """package net.minecraft.client.gui;
public class Font { public final java.awt.Font awt=new java.awt.Font(java.awt.Font.MONOSPACED,java.awt.Font.PLAIN,9);
 private static final java.awt.font.FontRenderContext FRC=new java.awt.font.FontRenderContext(null,false,false);
 public int width(String s){return (int)Math.ceil(awt.getStringBounds(s,FRC).getWidth());}
 public String plainSubstrByWidth(String s,int max){int i=0;while(i<s.length()&&width(s.substring(0,i+1))<=max)i++;return s.substring(0,i);} }""",
    "net/minecraft/client/gui/GuiGraphics.java": """package net.minecraft.client.gui;
public class GuiGraphics { public final java.awt.image.BufferedImage image; public final java.awt.Graphics2D g;
 public final java.util.List<int[]> text=new java.util.ArrayList<>(); public final java.util.List<String> strings=new java.util.ArrayList<>();
 public GuiGraphics(int w,int h){image=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_ARGB);g=image.createGraphics();g.setColor(new java.awt.Color(0x030806));g.fillRect(0,0,w,h);}
 public void fill(int x,int y,int x2,int y2,int c){g.setColor(new java.awt.Color(c,true));g.fillRect(Math.min(x,x2),Math.min(y,y2),Math.abs(x2-x),Math.abs(y2-y));}
 public int drawString(Font f,String s,int x,int y,int c,boolean sh){g.setFont(f.awt);g.setColor(new java.awt.Color(c,true));g.drawString(s,x,y+8);text.add(new int[]{x,y,f.width(s),9,c});strings.add(s);return x+f.width(s);}
 public void drawCenteredString(Font f,String s,int x,int y,int c){drawString(f,s,x-f.width(s)/2,y,c,false);} }""",
    "net/minecraft/client/gui/screens/Screen.java": """package net.minecraft.client.gui.screens;
public class Screen { public Object focused; public void setFocused(Object o){focused=o;} }""",
    "net/minecraft/client/gui/components/EditBox.java": """package net.minecraft.client.gui.components;
public class EditBox { public boolean visible=true,active=true; private boolean focused; private String value=""; private int max=32,x,y,w,h; private Object hint;
 public int textColor; public EditBox(net.minecraft.client.gui.Font f,int x,int y,int w,int h,net.minecraft.network.chat.Component c){this.x=x;this.y=y;this.w=w;this.h=h;}
 public void setMaxLength(int n){max=n;} public String getValue(){return value;} public void setValue(String s){value=s.length()>max?s.substring(0,max):s;}
 public void setX(int v){x=v;} public void setY(int v){y=v;} public void setWidth(int v){w=v;} public void setHeight(int v){h=v;}
 public int getX(){return x;} public int getY(){return y;} public int getWidth(){return w;} public int getHeight(){return h;}
 public void setFocused(boolean f){focused=f;} public boolean isFocused(){return focused;} public boolean canConsumeInput(){return visible&&focused;}
 public void setCanLoseFocus(boolean b){} public void setEditable(boolean b){} public void setTextColor(int c){textColor=c;} public void setTextColorUneditable(int c){}
 public void setHint(net.minecraft.network.chat.Component c){hint=c;} public Object hint(){return hint;}
 public boolean isMouseOver(double mx,double my){return mx>=x&&mx<x+w&&my>=y&&my<y+h;} public boolean mouseClicked(double a,double b,int c){return true;}
 public boolean keyPressed(int k,int s,int m){return false;} public boolean charTyped(char c,int m){return false;} public void tick(){} }""",
    "net/minecraft/client/gui/components/Button.java": """package net.minecraft.client.gui.components;
public class Button { public interface OnPress{void onPress(Button b);} public static final Object DEFAULT_NARRATION=new Object();
 public boolean visible=true,active=true; protected int x,y,width,height; protected net.minecraft.network.chat.Component message; public final OnPress onPress;
 public Button(int x,int y,int w,int h,net.minecraft.network.chat.Component m,OnPress p,Object n){this.x=x;this.y=y;width=w;height=h;message=m;onPress=p;}
 public int getX(){return x;} public int getY(){return y;} public int getWidth(){return width;} public int getHeight(){return height;}
 public void setX(int v){x=v;} public void setY(int v){y=v;} public net.minecraft.network.chat.Component getMessage(){return message;} }""",
    # Style classes: names match the real RadarGuiTheme; painted like a flat workstation key for the preview.
    "com/yourname/radaraddon/client/screen/RadarGuiTheme.java": """package com.yourname.radaraddon.client.screen;
public class RadarGuiTheme {
 public static class StyledButton extends net.minecraft.client.gui.components.Button {
  public StyledButton(int x,int y,int w,int h,net.minecraft.network.chat.Component m,OnPress p){super(x,y,w,h,m,p,DEFAULT_NARRATION);} }
 public static class SelectableButton extends StyledButton {
  public SelectableButton(int x,int y,int w,int h,net.minecraft.network.chat.Component m,OnPress p,java.util.function.BooleanSupplier s){super(x,y,w,h,m,p);} }
 public static class DdiSoftKey extends StyledButton {
  public DdiSoftKey(int x,int y,int w,int h,net.minecraft.network.chat.Component m,OnPress p){super(x,y,w,h,m,p);} } }""",
    "com/yourname/radaraddon/network/RadarAddonNetwork.java": """package com.yourname.radaraddon.network;
public class RadarAddonNetwork { public static final RadarAddonNetwork INSTANCE=new RadarAddonNetwork(); public static final java.util.List<Object> SENT=new java.util.ArrayList<>();
 public void sendToServer(Object o){SENT.add(o);} }""",
    "com/yourname/radaraddon/network/AntennaBindPacket.java": """package com.yourname.radaraddon.network;
public record AntennaBindPacket(net.minecraft.core.BlockPos console,net.minecraft.core.BlockPos dish,byte mode){ public static final byte UNBIND=0,SHARE=1,EXCL=2; }""",
    "com/yourname/radaraddon/network/AntennaCallsignBindPacket.java": """package com.yourname.radaraddon.network;
public record AntennaCallsignBindPacket(net.minecraft.core.BlockPos console,String callsign,byte mode){}""",
    "com/yourname/radaraddon/network/SetAntennaCallsignPacket.java": """package com.yourname.radaraddon.network;
public record SetAntennaCallsignPacket(net.minecraft.core.BlockPos console,net.minecraft.core.BlockPos dish,String callsign){}""",
    "com/yourname/radaraddon/network/AntennaDirectoryPacket.java": """package com.yourname.radaraddon.network;
public class AntennaDirectoryPacket { public static final byte RESULT_NONE=0,RESULT_OK=1,RESULT_DENY_IFF=2,RESULT_DENY_RANGE=3,RESULT_BUSY=4,RESULT_LOST=5,RESULT_NOT_FOUND=6,RESULT_TAKEN=7;
 public net.minecraft.core.BlockPos console,bound,active; public boolean exclusive,lost,remoteRf; public java.util.List<AntennaDirectoryRow> rows=java.util.List.of(); public byte bindResult;
 public static String resultLabel(byte r){return switch(r){case RESULT_OK->"OK";case RESULT_DENY_IFF->"DENY IFF";case RESULT_DENY_RANGE->"DENY RANGE";case RESULT_BUSY->"BUSY";case RESULT_LOST->"LOST";case RESULT_NOT_FOUND->"NOT FOUND";case RESULT_TAKEN->"TAKEN";default->"";};} }""",
}

REAL = ["client/screen/AntennaBindPanel.java", "client/screen/AntennaBindUi.java", "client/screen/RadarFieldFocus.java",
        "network/AntennaDirectoryRow.java"]

HARNESS = r"""
import com.yourname.radaraddon.client.screen.*; import com.yourname.radaraddon.network.*; import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.*; import net.minecraft.client.gui.components.*; import java.util.*;
public class PanelHarness {
 static int fails; static void check(boolean ok,String m){System.out.println((ok?"PASS ":"FAIL ")+m);if(!ok)fails++;}
 static boolean overlap(int[] a,int[] b){return a[0]<b[0]+b[2]&&b[0]<a[0]+a[2]&&a[1]<b[1]+b[3]&&b[1]<a[1]+a[3];}
 static boolean inside(int[] a,int[] r){return a[0]>=r[0]&&a[1]>=r[1]&&a[0]+a[2]<=r[0]+r[2]&&a[1]+a[3]<=r[1]+r[3];}
 static int[] r(Button b){return new int[]{b.getX(),b.getY(),b.getWidth(),b.getHeight()};}
 static int[] r(EditBox b){return new int[]{b.getX(),b.getY(),b.getWidth(),b.getHeight()};}
 static AntennaDirectoryRow row(int i,String cs,String ship,boolean mine,boolean excl){
  return new AntennaDirectoryRow(new BlockPos(i,64,0),cs,12.5f*(i+1),ship,(byte)(i%3),i==0?"AESA":"AB1 SR2",mine,mine&&excl,false,mine&&!excl,true);}
 static AntennaDirectoryPacket dir(int n,boolean lost,BlockPos bound,BlockPos active,byte res){
  AntennaDirectoryPacket p=new AntennaDirectoryPacket(); List<AntennaDirectoryRow> l=new ArrayList<>();
  String[] ships={"OWN","CVN-7","GROUND","F-35B"};
  for(int i=0;i<n;i++) l.add(row(i,"D"+(100+i),ships[i%4],bound!=null&&bound.equals(new BlockPos(i,64,0)),false));
  p.rows=l;p.lost=lost;p.bound=bound;p.active=active;p.bindResult=res;return p;}

 public static void main(String[] a) throws Exception {
  String name=a[0]; int[] gui=parse(a[1]); int x=Integer.parseInt(a[2]),tool=Integer.parseInt(a[3]),w=Integer.parseInt(a[4]),bottom=Integer.parseInt(a[5]);
  int[] page=parse(a[6]); List<int[]> extra=parseList(a[7]); List<int[]> avoid=parseList(a[8]); String png=a[9];
  Font font=new Font(); BlockPos console=new BlockPos(9,9,9);
  AntennaBindPanel p=new AntennaBindPanel(font,console);
  check(!p.visible()&&!p.input.visible&&!p.set.visible,name+": hidden until the ANT page opens");
  p.layout(x,tool,w); p.setVisible(true);
  Button[] bs={p.set,p.share,p.excl};
  for(Button b:bs) check(b instanceof RadarGuiTheme.StyledButton && !(b instanceof RadarGuiTheme.DdiSoftKey),name+": "+b.getMessage().getString()+" is a workstation StyledButton");
  check(p.input.hint()!=null && p.input.textColor==0xFFB8E8C0,name+": ID box styled by RadarFieldFocus");
  List<int[]> widgets=new ArrayList<>(); widgets.add(r(p.input)); for(Button b:bs) widgets.add(r(b));
  for(int[] e:extra) widgets.add(new int[]{e[0],e[1],e[2],e[3]});
  for(int i=0;i<widgets.size();i++){
   check(inside(widgets.get(i),page),name+": widget "+i+" inside ANT page "+Arrays.toString(widgets.get(i)));
   check(inside(widgets.get(i),gui),name+": widget "+i+" inside GUI");
   for(int j=i+1;j<widgets.size();j++) check(!overlap(widgets.get(i),widgets.get(j)),name+": widgets "+i+"/"+j+" do not overlap");
   for(int[] av:avoid) check(!overlap(widgets.get(i),av),name+": widget "+i+" clear of "+Arrays.toString(av));
  }
  int listTop=p.listTop(); int h=p.listHeight(bottom); int fit=Math.max(1,h/AntennaBindUi.ROW_H);
  check(listTop-AntennaBindPanel.HEAD_H>=tool+AntennaBindPanel.TOOL_H+AntennaBindPanel.INFO_H,name+": header below tool row + IN USE line");
  check(listTop+fit*AntennaBindUi.ROW_H<=bottom+2,name+": visible rows end above the page bottom ("+(listTop+fit*AntennaBindUi.ROW_H)+" <= "+bottom+")");
  for(int[] e:extra) check(listTop+fit*AntennaBindUi.ROW_H<=e[1]-2,name+": rows end above extra row at y="+e[1]);
  check(fit>=3,name+": at least 3 dish rows visible ("+fit+")");
  check(w-92>=128+font.width("STARE")+2,name+": SHR/EXC/CLR chips clear of the DRV column (w="+w+")");
  check(x+w<=page[0]+page[2]&&listTop+h+2<=page[1]+page[3]+2,name+": list box inside page");

  BlockPos bound=new BlockPos(1,64,0);
  p.update(dir(16,false,bound,bound,AntennaDirectoryPacket.RESULT_OK));
  String s=p.activeSummary(); check(s.contains("D101")&&s.contains("CVN-7")&&s.contains("25m")&&s.contains("BIND"),name+": IN USE shows dish/ship/range/BIND: "+s);
  check(p.selected()==1,name+": bound row preselected");
  p.update(dir(4,false,null,new BlockPos(0,64,0),AntennaDirectoryPacket.RESULT_NONE));
  check(p.activeSummary().contains("D100")&&p.activeSummary().contains("AUTO"),name+": auto dish shows AUTO: "+p.activeSummary());
  p.update(dir(4,true,bound,null,AntennaDirectoryPacket.RESULT_LOST));
  check(p.activeSummary().contains("LOST"),name+": lost bind shows LOST");
  p.update(dir(0,false,null,null,AntennaDirectoryPacket.RESULT_NONE));
  check(p.activeSummary().startsWith("NONE"),name+": nothing in use shows NONE");

  // clicks: SHR/EXC/CLR chips of row 0 send the bind packet for that row; a row below the visible area does nothing
  p.update(dir(16,false,bound,bound,AntennaDirectoryPacket.RESULT_NONE));
  int bx=x+w-92, ry=listTop;
  RadarAddonNetwork.SENT.clear();
  check(p.click(bx+5,ry+8,0,bottom),name+": SHR chip consumed");
  check(RadarAddonNetwork.SENT.size()==1&&RadarAddonNetwork.SENT.get(0) instanceof AntennaBindPacket ab&&ab.mode()==AntennaBindPacket.SHARE&&ab.dish().equals(new BlockPos(0,64,0)),name+": SHR sends SHARE for row 0");
  p.click(bx+35,ry+8,0,bottom); check(RadarAddonNetwork.SENT.get(RadarAddonNetwork.SENT.size()-1) instanceof AntennaBindPacket e&&e.mode()==AntennaBindPacket.EXCL,name+": EXC sends EXCL");
  p.click(bx+65,ry+8,0,bottom); check(RadarAddonNetwork.SENT.get(RadarAddonNetwork.SENT.size()-1) instanceof AntennaBindPacket c&&c.mode()==AntennaBindPacket.UNBIND,name+": CLR sends UNBIND");
  int n0=RadarAddonNetwork.SENT.size();
  p.click(bx+5,listTop+fit*AntennaBindUi.ROW_H+8,0,bottom); check(RadarAddonNetwork.SENT.size()==n0,name+": click under the last visible row sends nothing");
  check(!p.click(bx+5,ry+8,1,bottom),name+": right click ignored");
  p.input.setValue("RAD7"); p.share.onPress.onPress(p.share);
  check(RadarAddonNetwork.SENT.get(RadarAddonNetwork.SENT.size()-1) instanceof AntennaCallsignBindPacket cb&&cb.callsign().equals("RAD7")&&cb.mode()==AntennaBindPacket.SHARE,name+": ID + SHR binds by callsign");
  p.setVisible(false); check(!p.click(bx+5,ry+8,0,bottom),name+": hidden panel ignores clicks");
  p.setVisible(true);

  GuiGraphics g=new GuiGraphics(gui[0]*2+gui[2],gui[1]*2+gui[3]);
  g.fill(gui[0],gui[1],gui[0]+gui[2],gui[1]+gui[3],0xFF030806);
  g.fill(page[0],page[1],page[0]+page[2],page[1]+1,0xFF1A8038);
  p.update(dir(6,false,bound,bound,AntennaDirectoryPacket.RESULT_OK));
  p.draw(g,font,bottom);
  for(Button b:bs){g.fill(b.getX(),b.getY(),b.getX()+b.getWidth(),b.getY()+b.getHeight(),0xFF0B2216);g.drawString(font,b.getMessage().getString(),b.getX()+4,b.getY()+2,0xFFB8E8C0,false);}
  g.fill(p.input.getX(),p.input.getY(),p.input.getX()+p.input.getWidth(),p.input.getY()+p.input.getHeight(),0xFF07111A);
  for(int[] e:extra) g.fill(e[0],e[1],e[0]+e[2],e[1]+e[3],0xFF0B2216);
  for(int[] t:g.text) check(t[0]+t[2]<=x+w+2,name+": text '"+g.strings.get(g.text.indexOf(t))+"' stays inside the page width");
  javax.imageio.ImageIO.write(g.image,"png",new java.io.File(png));
  System.out.println("FAILS="+fails); System.exit(fails==0?0:1);
 }
 static int[] parse(String s){String[] p=s.split(",");int[] r=new int[p.length];for(int i=0;i<p.length;i++)r[i]=Integer.parseInt(p[i].trim());return r;}
 static List<int[]> parseList(String s){List<int[]> l=new ArrayList<>();if(s.isEmpty())return l;for(String q:s.split(";"))l.add(parse(q));return l;}
}
"""


def workstation_stub():
    """MIL_* colours copied from the real RadarWorkstationUi so the preview uses the same palette."""
    real = (SCR / "RadarWorkstationUi.java").read_text(encoding="utf-8")
    consts = re.findall(r"public static final int (MIL_\w+) = (0x[0-9A-Fa-f]+);", real)
    body = "".join(f" public static final int {n}={v};" for n, v in consts)
    return "package com.yourname.radaraddon.client.screen;\npublic class RadarWorkstationUi {" + body + "}"


def contracts():
    srcs = {n: (SCR / f"{n}.java").read_text(encoding="utf-8")
            for n in ("SearchRadarScreen", "TrackingRadarScreen", "AirborneRadarScreen")}
    for n, s in srcs.items():
        check("new AntennaBindPanel(this.font, menu.getBlockPos())" in s, f"{n}: builds the shared AntennaBindPanel")
        for w in ("ant.input", "ant.set", "ant.share", "ant.excl"):
            check(f"this.addRenderableWidget(this.{w});" in s, f"{n}: registers {w}")
        check("ant.update(pkt)" in s and "ant.draw(g, this.font," in s and "ant.click(" in s, f"{n}: directory/draw/click go through the panel")
        for gone in ("antCsInput", "SetAntennaCallsignPacket", "AntennaBindUi.hit(", "AntennaBindUi.draw("):
            check(gone not in s, f"{n}: no private copy of the ANT page ({gone})")
    s = srcs["SearchRadarScreen"]
    check("ant.layout(x, toolY, panelW);" in s and "ant.draw(g, this.font, this.topPos + btnBarY - 6)" in s, "search layout call pinned")
    check("this.listY = chromeTop + 76;" in s and "int railW = Mth.clamp(this.imageWidth * 38 / 100, 200, 280);" in s, "search formula pinned")
    s = srcs["TrackingRadarScreen"]
    check("ant.layout(this.leftPos + WEAP_X, this.topPos + QUEUE_Y - 2, this.imageWidth - WEAP_X - 6);" in s
          and "ant.draw(g, this.font, this.topPos + SOFT_Y - 4)" in s, "tracking layout call pinned")
    check("WEAP_X = SA_X + SA_SIZE + gap;" in s and "int softH = 48;" in s, "tracking formula pinned")
    s = srcs["AirborneRadarScreen"]
    check("private int antAreaH() { return Math.min(ppiSize, railY - 2 - ppiY); }" in s
          and "private int antX() { return ppiX + 6; }" in s and "private int antToolY() { return ppiY + 10; }" in s
          and "private int antW() { return ppiSize - 12; }" in s
          and "private int antDlY() { return ppiY + antAreaH() - AntennaBindPanel.TOOL_H - 6; }" in s
          and "private int antBottom() { return antDlY() - 6; }" in s, "airborne ANT geometry pinned")
    check("this.ppiSize = Mth.clamp(Math.min(innerH - 6, (int) (innerW * 0.58f) - 4), 220, 400);" in s, "airborne ppi formula pinned")
    a = s.index("this.ant = new AntennaBindPanel(")
    b = s.index("layoutAntPage(false);", a)
    blk = s[a:b]
    check("DdiSoftKey" not in blk and "RadarGuiTheme.StyledButton" in blk and "RadarGuiTheme.SelectableButton" in blk
          and 'RadarFieldFocus.style(this.antDlInput, "DL")' in blk, "airborne ANT DL row uses workstation buttons + styled field")
    check('RadarWorkstationUi.drawGroupBox(g, this.font, ppiX, ppiY, ppiSize, antAreaH(), "ANTENNA  IDENT / DISH")' in s,
          "airborne ANT page framed with the workstation group box")
    rd = s[s.index("    public void render(GuiGraphics g"):s.index("    private void drawCautionLamps")]
    check("drawMainDisplay(g);" in rd and "drawTrackTable(g);" in rd and rd.index("if (antPage) {") < rd.index("drawMainDisplay(g);"),
          "airborne: ANT replaces the PPI only; track table stays")
    mc = s[s.index("    public boolean mouseClicked(double mx, double my, int button) {"):]
    check(mc.index("if (inAntArea(mx, my)) {") < mc.index("volAzX >= 0"), "airborne: ANT area clicks never reach SLEW/volume/PPI")
    for keep in ("DdiSoftKey(x, by, 32, 18,\n                Component.literal(\"ANT\")", "ddi(x, by, 28, 18, \"BIND\""):
        check(keep in s, "airborne rail keys unchanged: " + keep.split('"')[1])


def main():
    out_dir = Path(sys.argv[sys.argv.index("--out") + 1]) if "--out" in sys.argv else Path(tempfile.gettempdir()) / "ar_ant_png"
    out_dir.mkdir(parents=True, exist_ok=True)
    contracts()
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        sys.exit("javac/java not found")
    with tempfile.TemporaryDirectory() as td:
        src, out = Path(td) / "src", Path(td) / "out"
        files = []
        for rel, body in STUBS.items():
            f = src / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(body, encoding="utf-8")
            files.append(str(f))
        f = src / "com/yourname/radaraddon/client/screen/RadarWorkstationUi.java"
        f.write_text(workstation_stub(), encoding="utf-8")
        files.append(str(f))
        for rel in REAL:
            f = src / "com/yourname/radaraddon" / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text((J / rel).read_text(encoding="utf-8-sig"), encoding="utf-8")
            files.append(str(f))
        h = src / "PanelHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        out.mkdir()
        c = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(out)] + files, capture_output=True, text=True)
        check(c.returncode == 0, "real AntennaBindPanel/AntennaBindUi/RadarFieldFocus compile against fixtures")
        if c.returncode != 0:
            print(c.stderr[-3000:])
            sys.exit(1)
        for sw, sh in ((640, 360), (854, 480), (1280, 720)):
            for geom in (search_geom(sw, sh), tracking_geom(sw, sh), airborne_geom(sw, sh)):
                png = out_dir / f"ant_{geom['name']}_{sw}x{sh}.png"
                args = [geom["name"] + f"@{sw}x{sh}", ",".join(map(str, geom["gui"])), str(geom["x"]), str(geom["tool"]),
                        str(geom["w"]), str(geom["bottom"]), ",".join(map(str, geom["page"])),
                        ";".join(",".join(map(str, e[1:])) for e in geom["extra"]),
                        ";".join(",".join(map(str, e[1:])) for e in geom["avoid"]), str(png)]
                r = subprocess.run([java, "-Djava.awt.headless=true", "-cp", str(out), "PanelHarness"] + args,
                                   capture_output=True, text=True)
                lines = [l for l in r.stdout.splitlines() if l.startswith(("PASS ", "FAIL "))]
                bad = [l for l in lines if l.startswith("FAIL ")]
                for l in bad:
                    print(l)
                check(r.returncode == 0 and not bad and lines, f"{geom['name']}@{sw}x{sh}: {len(lines)} panel checks"
                      + ("" if r.returncode == 0 else " " + r.stderr[-500:]))
    print("previews:", out_dir)
    print("RESULT", "PASS" if FAIL == 0 else f"FAIL ({FAIL})")
    sys.exit(0 if FAIL == 0 else 1)


if __name__ == "__main__":
    main()
