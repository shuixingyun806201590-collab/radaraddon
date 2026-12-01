"""Draw production roster screen through explicit font/widget/world doubles; label output as offline preview."""
from pathlib import Path
import sys,subprocess,tempfile,json,base64
from PIL import Image,ImageDraw,ImageFont
from test_crew_roster_client import S,FILES,TEST,P
root=Path(__file__).resolve().parents[2]
if len(sys.argv)!=2:raise SystemExit('Usage: python tools/ai/preview_crew_roster.py <output-directory>')
out=Path(sys.argv[1]).resolve();out.mkdir(parents=True,exist_ok=True)
data=json.loads((root/'src/main/resources/assets/radaraddon/lang/zh_cn.json').read_text(encoding='utf-8'));data['gui.back']='返回'
with tempfile.TemporaryDirectory(prefix='crew-roster-preview-')as tmp:
 tmp=Path(tmp);paths=[]
 for path,body in {**S,**FILES,P+'crew/client/CrewRosterClientTest.java':TEST}.items():
  f=tmp/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
 lang=tmp/'language.txt';lang.write_text('\n'.join(k+'\t'+base64.b64encode(v.encode()).decode()for k,v in data.items()),encoding='utf-8')
 result=subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp/'classes'),*paths],capture_output=True,text=True,encoding='utf-8');assert not result.returncode,result.stderr
 result=subprocess.run(['java','-cp',str(tmp/'classes'),'com.yourname.radaraddon.crew.client.CrewRosterClientTest',str(lang),str(out)],cwd=tmp,capture_output=True,text=True,encoding='utf-8');assert not result.returncode,result.stderr
for w,h in [(320,240),(426,240),(640,360)]:
 scale=3;im=Image.new('RGB',(w*scale,(h+20)*scale),(45,51,49));draw=ImageDraw.Draw(im)
 cjk=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',9*scale);ascii=ImageFont.truetype('C:/Windows/Fonts/consola.ttf',8*scale)
 for line in (out/f'roster-{w}.draw').read_text(encoding='utf-8').splitlines():
  p=line.split(' ');color=int(p[5]if p[0]=='R'else p[3])&0xffffffff;rgb=((color>>16)&255,(color>>8)&255,color&255)
  if p[0]=='R':
   a,b,x,y=map(int,p[1:5]);draw.rectangle((a*scale,b*scale,x*scale-1,y*scale-1),fill=rgb)
  else:
   x,y=int(p[1]),int(p[2]);offset=0
   for ch in base64.b64decode(p[4]).decode():
    draw.text(((x+offset)*scale,y*scale),ch,font=cjk if ord(ch)>=0x2e80 else ascii,fill=rgb);offset+=9 if ord(ch)>=0x2e80 else 6
 draw.text((6*scale,(h+4)*scale),'离线布局 · 替身字体/按钮 · 非游戏截图',font=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',8*scale),fill=(150,165,155))
 im.save(out/f'roster-{w}.png');print('Preview',out/f'roster-{w}.png')
