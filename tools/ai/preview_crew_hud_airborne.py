"""Offline preview of the crew combat HUD composited over a game screenshot (alpha honoured).
Usage: python3 tools/ai/preview_crew_hud_airborne.py <out-dir> <background.png> <texture-dir>
(texture-dir holds ap_shot/he_shell/big_cartridge_side from the CBC jar and two radaraddon item PNGs; item pictures are flat stand-ins for the 3D icons)."""
from pathlib import Path
import sys,subprocess,tempfile,json,base64,re
from PIL import Image,ImageDraw,ImageFont
r=Path(__file__).resolve().parents[2];out=Path(sys.argv[1]);bg=sys.argv[2];TD=sys.argv[3];out.mkdir(parents=True,exist_ok=True)
sys.path.insert(0,str(r/'tools/ai'))
from test_crew_hud import S,FILES,P
files={**S,**FILES}
key='net/minecraft/client/gui/GuiGraphics.java'
s=files[key].replace('public final int w,h;','public final java.util.List<String> calls=new java.util.ArrayList<>();public final int w,h;')
s=s.replace('rect.add(new int[]{a,b,c,d,color});','calls.add("R "+a+" "+b+" "+c+" "+d+" "+color);rect.add(new int[]{a,b,c,d,color});')
s=s.replace('text.add(s);','calls.add("T "+x+" "+y+" "+color+" "+java.util.Base64.getEncoder().encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));text.add(s);')
s=s.replace('items++;','calls.add("I "+x+" "+y+" "+stack);items++;')
files[key]=s
hm=(r/'src/main/java/com/yourname/radaraddon/client/hmd/HmdSymbology.java').read_text()
def meth(src,sig):
    i=src.index(sig);j=src.index('{',i);d=0
    for k in range(j,len(src)):
        d+=src[k]=='{';d-=src[k]=='}'
        if d==0:return src[i:k+1]
files[P+'client/hmd/HmdSymbology.java']='package com.yourname.radaraddon.client.hmd;import net.minecraft.client.gui.GuiGraphics;public final class HmdSymbology{public static final int WHITE=0xFFFFFFFF,DIM=0xFF2A5A38;\n'+'\n'.join(meth(hm,x) for x in ['public static int withAlpha(','public static int glowOf(','public static void hLine(','public static void vLine(','public static void corners('])+'\nstatic int clamp(int v,int a,int b){return Math.max(a,Math.min(b,v));}}'
files[P+'client/hmd/HmdSymbology.java']=files[P+'client/hmd/HmdSymbology.java'].replace('Mth.clamp','clamp')
files[P+'client/hmd/HudLayoutPrefs.java']='package com.yourname.radaraddon.client.hmd;public final class HudLayoutPrefs{public static int phos(){return 0xFF3CFF6A;}public static int amber(){return 0xFFE8A830;}}'
files[P+'crew/client/Preview.java']='''package com.yourname.radaraddon.crew.client;
import com.yourname.radaraddon.crew.*;import net.minecraft.network.chat.Component;import net.minecraft.client.gui.GuiGraphics;import java.util.*;import java.nio.file.*;
public class Preview {
 public static void main(String[] args)throws Exception {
  for(String line:Files.readAllLines(Path.of(args[0]))){String[] p=line.split("\\t");Component.LANG.put(p[0],new String(Base64.getDecoder().decode(p[1]),java.nio.charset.StandardCharsets.UTF_8));}
  net.minecraftforge.registries.ForgeRegistries.ITEMS.present=true;
  int W=Integer.parseInt(args[2]),H=Integer.parseInt(args[3]);
  net.minecraft.client.Minecraft.getInstance().options.keyHotbarSlots[0].label="1";net.minecraft.client.Minecraft.getInstance().options.keyHotbarSlots[1].label="2";
  CrewGunKeys.WEAPONS.label="U";CrewGunKeys.NEXT_WEAPON.label="N";CrewGunKeys.RADAR.label="Y";CrewGunKeys.IR_SEARCH.label="I";CrewGunKeys.ARM_NEXT.label="K";
  var radar=new CrewRadarFramePacket(1,7,9,4,"radar",1,2000,2,1,1,3,0,List.of());
  var ir=new CrewIrStatePacket(1,8,true,0,.8f,net.minecraft.world.phys.Vec3.ZERO,null);
  var arm=new CrewArmStatePacket(1,8,false,1,0,net.minecraft.world.phys.Vec3.ZERO,null,null,List.of());
  var status=new CrewGunStatusPacket(1,(byte)0,(byte)(3|128|16|32),(short)12,(short)7,(short)19,0,0,0,(byte)0,false,0,0,0,true,(byte)6,8);
  var list=new CrewWeaponListPacket(1,1,0,"w",Component.literal("混合武器组 · 主炮"),true,1,List.of(),new CrewWeaponGroupInfo("g","防空武器组",0,1,4,3,true,1),8,new CrewWeaponTools(384,0));
  var g=new GuiGraphics(W,H);CrewCombatCards.weapon(g,status,list,0);CrewCombatCards.sensors(g,status,list,radar,ir,arm);Files.write(Path.of(args[1],"ready.draw"),g.calls);
  var pending=new CrewGunStatusPacket(1,(byte)0,(byte)3,(short)4,(short)0,(short)0,0,0,0,(byte)0,false,0,0,0,false,(byte)(6|32|64),8);
  var missiles=new CrewWeaponListPacket(1,1,0,"m",Component.literal("空射中型集束巡航导弹"),true,1,List.of(),new CrewWeaponGroupInfo("m","对地导弹组",0,1,4,4,false,1),8,new CrewWeaponTools(16|32,0));
  g=new GuiGraphics(W,H);CrewCombatCards.weapon(g,pending,missiles,0);CrewCombatCards.sensors(g,pending,missiles,radar,null,null);Files.write(Path.of(args[1],"pending.draw"),g.calls);
  var blocked=new CrewGunStatusPacket(1,(byte)0,(byte)(1|128),(short)0,(short)7,(short)2,0,0,0,(byte)1,false,0,0,0,true,(byte)2,8);
  g=new GuiGraphics(W,H);CrewCombatCards.weapon(g,blocked,list,0);CrewCombatCards.sensors(g,blocked,list,null,new CrewIrStatePacket(1,8,true,1,.2f,net.minecraft.world.phys.Vec3.ZERO,null),null);Files.write(Path.of(args[1],"blocked.draw"),g.calls);
 }
}'''
data=json.loads((r/'src/main/resources/assets/radaraddon/lang/zh_cn.json').read_text(encoding='utf-8'))
lang=out/'language.txt';lang.write_text('\n'.join(k+'\t'+base64.b64encode(v.encode()).decode()for k,v in data.items()if k.startswith('crew.radaraddon.')),encoding='utf-8')
im0=Image.open(bg).convert('RGBA');scale=3;W,H=im0.size[0]//scale,im0.size[1]//scale
with tempfile.TemporaryDirectory()as tmp:
 tmp=Path(tmp);paths=[]
 for path,body in files.items():
  f=tmp/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
 res=subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp/'c'),*paths],capture_output=True,text=True)
 if res.returncode:raise SystemExit(res.stderr[-3000:])
 res=subprocess.run(['java','-cp',str(tmp/'c'),'com.yourname.radaraddon.crew.client.Preview',str(lang),str(out),str(W),str(H)],capture_output=True,text=True)
 if res.returncode:raise SystemExit(res.stderr[-3000:])
TEX={'ap_shot':TD+'/ap_shot.png','he_shell':TD+'/he_shell.png','big_cartridge':TD+'/big_cartridge_side.png','antitankmissile_1':TD+'/fan_tan_ke_dao_dan_pu_tong_.png','arm_missile':TD+'/arm_missile.png'}
cjk=ImageFont.truetype('/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc',9*scale)
asc=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSansMono-Bold.ttf',7*scale)
for name in ['ready','pending','blocked']:
 im=im0.copy();ov=Image.new('RGBA',im.size,(0,0,0,0))
 for line in (out/f'{name}.draw').read_text().splitlines():
  p=line.split(' ')
  if p[0]=='I':
   m=re.search(r'path=([a-z_0-9]+)',line);tx=TEX.get(m.group(1))
   if tx:
    t=Image.open(tx).convert('RGBA').crop((0,0,16,16)).resize((16*scale,16*scale),Image.NEAREST);im.alpha_composite(t,(int(p[1])*scale,int(p[2])*scale))
   else:
    d0=ImageDraw.Draw(im);d0.rectangle((int(p[1])*scale,int(p[2])*scale,(int(p[1])+16)*scale-1,(int(p[2])+16)*scale-1),outline=(200,200,200,255))
   continue
  color=int(p[5]if p[0]=='R'else p[3])&0xffffffff;rgba=((color>>16)&255,(color>>8)&255,color&255,(color>>24)&255)
  layer=Image.new('RGBA',im.size,(0,0,0,0));d=ImageDraw.Draw(layer)
  if p[0]=='R':
   a,b,xx,yy=map(int,p[1:5]);d.rectangle((a*scale,b*scale,xx*scale-1,yy*scale-1),fill=rgba)
  else:
   x,y=int(p[1]),int(p[2]);t=base64.b64decode(p[4]).decode();off=0
   for ch in t:
    c=ord(ch)>=0x2e80;d.text(((x+off)*scale,y*scale+(0 if c else 2)),ch,font=cjk if c else asc,fill=rgba);off+=9 if c else 6
  im=Image.alpha_composite(im,layer)
 d=ImageDraw.Draw(im);cx,cy=im.size[0]//2,im.size[1]//2;d.line((cx-8,cy,cx+8,cy),fill=(220,230,220,255));d.line((cx,cy-8,cx,cy+8),fill=(220,230,220,255))
 im.convert('RGB').save(out/f'{name}.png');print(out/f'{name}.png')
