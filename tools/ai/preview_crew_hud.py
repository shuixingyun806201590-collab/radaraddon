"""Capture shipping GuiGraphics calls with explicit font/world doubles; render a labelled layout preview."""
from pathlib import Path
import sys,subprocess,tempfile,json,base64
from PIL import Image,ImageDraw,ImageFont
r=Path(__file__).resolve().parents[2]
if len(sys.argv)!=2:raise SystemExit('Usage: python tools/ai/preview_crew_hud.py <output-directory>')
c=Path(sys.argv[1]).resolve()
c.mkdir(parents=True,exist_ok=True)
sys.path.insert(0,str(r/'tools/ai'))
from test_crew_hud import S,FILES,P
files={**S,**FILES}
key='net/minecraft/client/gui/GuiGraphics.java'
s=files[key].replace('public final int w,h;', 'public final java.util.List<String> calls=new java.util.ArrayList<>();public final int w,h;')
s=s.replace('rect.add(new int[]{a,b,c,d,color});','calls.add("R "+a+" "+b+" "+c+" "+d+" "+color);rect.add(new int[]{a,b,c,d,color});')
s=s.replace('text.add(s);','calls.add("T "+x+" "+y+" "+color+" "+java.util.Base64.getEncoder().encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));text.add(s);')
files[key]=s
files[P+'crew/client/Preview.java']='''package com.yourname.radaraddon.crew.client;
import com.yourname.radaraddon.crew.*;import net.minecraft.network.chat.Component;import net.minecraft.client.gui.GuiGraphics;import java.util.*;import java.nio.file.*;
public class Preview {
 public static void main(String[] args)throws Exception {
  for(String line:Files.readAllLines(Path.of(args[0]))){String[] p=line.split("\\t");Component.LANG.put(p[0],new String(Base64.getDecoder().decode(p[1]),java.nio.charset.StandardCharsets.UTF_8));}
  var status=new CrewGunStatusPacket(1,(byte)0,(byte)(3|128|16|32),(short)12,(short)7,(short)19,0,0,0,(byte)0,false,0,0,0,true,(byte)6,8);
  var list=new CrewWeaponListPacket(1,1,0,"w",Component.literal("混合武器组 · 主炮"),true,1,List.of(),new CrewWeaponGroupInfo("g","防空武器组",0,1,4,3,true,1),8,new CrewWeaponTools(384,0));
  var radar=new CrewRadarFramePacket(1,7,9,4,"radar",1,2000,2,1,1,3,0,List.of());
  var ir=new CrewIrStatePacket(1,8,true,0,.8f,net.minecraft.world.phys.Vec3.ZERO,null);
  var arm=new CrewArmStatePacket(1,8,false,1,0,net.minecraft.world.phys.Vec3.ZERO,null,null,List.of());
  net.minecraft.client.Minecraft.getInstance().options.keyHotbarSlots[1].label="2";
  CrewGunKeys.NEXT_WEAPON.label="N";CrewGunKeys.RADAR.label="Y";CrewGunKeys.IR_SEARCH.label="I";CrewGunKeys.ARM_NEXT.label="K";
  for(int[] size:new int[][]{{320,240},{640,360}}){
   var g=new GuiGraphics(size[0],size[1]);
   CrewCombatCards.weapon(g,status,list,0);
   CrewCombatCards.sensors(g,status,list,radar,ir,arm);
   Files.write(Path.of(args[1],"hud-"+size[0]+".draw"),g.calls);
  }
  var pending=new CrewGunStatusPacket(1,(byte)0,(byte)3,(short)4,(short)0,(short)0,0,0,0,(byte)0,false,0,0,0,false,(byte)(6|32|64),8);
  var missiles=new CrewWeaponListPacket(1,1,0,"m",Component.literal("空射中型集束巡航导弹"),true,1,List.of(),new CrewWeaponGroupInfo("m","对地导弹组",0,1,4,4,false,1),8,new CrewWeaponTools(16|32,0));
  var g=new GuiGraphics(640,360);CrewCombatCards.weapon(g,pending,missiles,0);CrewCombatCards.sensors(g,pending,missiles,radar,null,null);
  Files.write(Path.of(args[1],"hud-pending.draw"),g.calls);
 }
}'''
out=c
data=json.loads((r/'src/main/resources/assets/radaraddon/lang/zh_cn.json').read_text(encoding='utf-8'))
lang=out/'language.txt';lang.write_text('\n'.join(k+'\t'+base64.b64encode(v.encode()).decode()for k,v in data.items()if k.startswith('crew.radaraddon.')),encoding='utf-8')
with tempfile.TemporaryDirectory(prefix='crew-hud-preview-')as tmp:
 paths=[];tmp=Path(tmp)
 for path,body in files.items():
  f=tmp/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
 subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp/'classes'),*paths],check=True,capture_output=True)
 result=subprocess.run(['java','-cp',str(tmp/'classes'),'com.yourname.radaraddon.crew.client.Preview',str(lang),str(out)],cwd=tmp,capture_output=True,text=True,encoding='utf-8')
 if result.returncode:raise SystemExit(result.stderr)
for name,w,h in [('320',320,240),('640',640,360),('pending',640,360)]:
 scale=3;im=Image.new('RGBA',(w*scale,h*scale),(45,51,49,255));d=ImageDraw.Draw(im)
 font=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',9*scale)
 for line in (out/f'hud-{name}.draw').read_text(encoding='utf-8').splitlines():
  p=line.split(' ');color=int(p[5]if p[0]=='R'else p[3])&0xffffffff;rgba=((color>>16)&255,(color>>8)&255,color&255,255)
  if p[0]=='R':
   a,b,xx,yy=map(int,p[1:5]);d.rectangle((a*scale,b*scale,xx*scale-1,yy*scale-1),fill=rgba)
  else:
   x,y=int(p[1]),int(p[2]);text=base64.b64decode(p[4]).decode();
   # Match the explicit layout double: CJK nine pixels, ASCII six pixels.
   offset=0
   for ch in text:
    ff=font if ord(ch)>=0x2e80 else ImageFont.truetype('C:/Windows/Fonts/consola.ttf',8*scale)
    d.text(((x+offset)*scale,y*scale),ch,font=ff,fill=rgba);offset+=9 if ord(ch)>=0x2e80 else 6
 d.line((w*scale//2-6,h*scale//2,w*scale//2+6,h*scale//2),fill=(120,130,125),width=1)
 d.text((10*scale,(h-20)*scale),'离线布局预览 · 替身字体/弹药图标 · 非游戏截图',font=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',8*scale),fill=(150,165,155))
 im.convert('RGB').save(out/f'hud-{name}.png')
 print('Preview',out/f'hud-{name}.png')
