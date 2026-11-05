"""Offline mock of the in-game manual screen (ConsoleManualScreen geometry at GUI scale 3 of a 1920x1080 window).
NOT a game screenshot: same layout numbers as the Java code, text from zh_cn, pictures from the shipped assets.
Writes mock_fc.png / mock_anim.png next to this file. Needs a CJK font (WenQuanYi Zen Hei)."""
import json, math
from PIL import Image, ImageDraw, ImageFont
from pathlib import Path
OUT = Path(__file__).resolve().parent
R = str(OUT.parents[2] / 'src/main/resources/assets/radaraddon') + '/'
L=json.load(open(R+'lang/zh_cn.json',encoding='utf-8')); D=json.load(open(R+'console_manual/data.json'))
S=3; GW,GH=640,360; w=min(GW-16,560); h=min(GH-16,340); left=(GW-w)//2; top=(GH-h)//2
F=ImageFont.truetype('/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc',8*S)
AMBER=(255,168,38);DIM=(138,90,20);BG=(14,11,7);PANEL=(26,19,10);TEXT=(255,217,160);MUTED=(176,128,64);HOT=(58,42,16)
def tr(k,*a):
    s=L.get(k,k)
    for x in a: s=s.replace('%s',str(x),1)
    return s
def width(s): return F.getlength(s)/S
def split(s,wd):
    out=[];cur=''
    for ch in s:
        if width(cur+ch)>wd and cur: out.append(cur);cur=ch
        else: cur+=ch
    if cur: out.append(cur)
    return out
def base(tab):
    im=Image.new('RGB',(GW*S,GH*S),(40,40,40));g=ImageDraw.Draw(im)
    def fill(x0,y0,x1,y1,c): g.rectangle((x0*S,y0*S,x1*S-1,y1*S-1),fill=c)
    def text(s,x,y,c): g.text((x*S,y*S-1),s,font=F,fill=c)
    fill(left,top,left+w,top+h,BG);fill(left+1,top+1,left+w-1,top+14,PANEL)
    for e in [(left,top+h-1,left+w,top+h),(left,top,left+w,top+1),(left,top,left+1,top+h),(left+w-1,top,left+w,top+h)]: fill(*e,DIM)
    text(tr('item.radaraddon.console_manual'),left+6,top+4,AMBER)
    tabs=['place','search','fc','procs','anim'];tw=(w-12-2*4)//5
    for i,t in enumerate(tabs): button(g,fill,text,left+6+i*(tw+2),top+16,tw,16,tr('console.manual.tab.'+t),i!=tab)
    return im,g,fill,text
def button(g,fill,text,x,y,bw,bh,label,active):
    fill(x,y,x+bw,y+bh,(0,0,0));fill(x+1,y+1,x+bw-1,y+bh-1,(110,110,110) if active else (60,60,60))
    text(label,x+(bw-width(label))/2,y+(bh-8)/2,(255,255,255) if active else (160,160,160))
def typename(t): s=L['item.radaraddon.console_part_'+t]; return s.split('：',1)[1]
def portname(t,p):
    o='crt' if t.startswith('crt_') else t; s=L.get(f'console.port.{o}.{p}',p); return s.split(' · ',1)[1] if ' · ' in s else s
# ---- template page (fire control, desk)
im,g,fill,text=base(2); T=D['templates'][1]; sh=T['shots'][0]
y0=top+38;contentW=w-12;leftW=contentW*56//100
for i,s in enumerate(T['shots']): button(g,fill,text,left+6+i*48,y0,46,14,tr('console.manual.shot.'+s['key']),i!=0)
availH=top+h-6-62-(y0+18); iw=leftW; ih=round(iw*sh['h']/sh['w'])
if ih>availH: ih=availH; iw=round(ih*sh['w']/sh['h'])
ix,iy=left+6,y0+18
fill(ix-1,iy-1,ix+iw+1,iy+ih+1,DIM)
pic=Image.open(R+sh['tex']).convert('RGB').resize((iw*S,ih*S)); im.paste(pic,(ix*S,iy*S))
num={r['id']:r['n'] for r in T['rows']}; k=0.6 if iw<360 else 0.8
hot='lock'
for pid,(x,y) in sh['marks'].items():
    n=str(num[pid]); px=ix+round(x/100*iw); py=iy+round(y/100*ih); bw=round((width(n)+4)*k); bh=round(10*k)
    fill(px-bw//2-1,py-bh//2-1,px-bw//2+bw+1,py-bh//2+bh+1,(0,0,0)); fill(px-bw//2,py-bh//2,px-bw//2+bw,py-bh//2+bh,(255,255,255) if pid==hot else AMBER)
    sf=ImageFont.truetype('/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc',int(8*S*k)); g.text(((px-bw//2+2*k)*S,(py-bh//2+1*k)*S-1),n,font=sf,fill=(26,18,3))
listX0=left+6+leftW+8; listX1=left+w-6; listY0=y0; listY1=top+h-6
cap=iy+ih+4
for s in split(tr('console.manual.fc.intro'),max(iw,listX0-ix-8)): text(s,ix,cap,TEXT);cap+=10
cap+=2
for s in split(tr('console.manual.hint_parts'),max(iw,listX0-ix-8)): text(s,ix,cap,MUTED);cap+=10
y=listY0- 0; lw=listX1-listX0-4
rows=T['rows'][8:]
for r in rows:
    lines=[(f"{r['n']}  {r['label']}",AMBER,0)]
    for s in split(typename(r['type'])+' · '+tr('console.manual.place_fmt',r['col'],tr('console.manual.kind.'+r['kind'])),lw-10): lines.append((s,MUTED,10))
    if not r['wires']: lines.append((tr('console.manual.no_wire'),MUTED,10))
    for p,o,c in r['wires']:
        for s in split(tr('console.manual.wire_out' if o else 'console.manual.wire_in',portname(r['type'],p),tr('console.port.core.'+c)),lw-10): lines.append((s,TEXT,10))
    for s in split(tr('console.manual.use.'+r['type']),lw-10): lines.append((s,MUTED,10))
    hh=len(lines)*10+4
    if y>listY1: break
    if r['id']==hot: fill(listX0,y,listX1,min(y+hh-2,listY1),HOT)
    ly=y+2
    for s,c,ind in lines:
        if ly+8<=listY1: text(s,listX0+2+ind,ly,c)
        ly+=10
    if y+hh<=listY1: fill(listX0,y+hh-1,listX1,y+hh,(42,31,14))
    y+=hh
im.save(str(OUT / 'mock_fc.png'))
# ---- anim page
im,g,fill,text=base(4); A=D['anim']; sc=A['scenarios'][1]; t=sc['phases'][min(11,len(sc['phases'])-1)]+1.0
x=left+6
for i,s_ in enumerate(A['scenarios']): button(g,fill,text,x,y0,78,14,tr('console.manual.anim.'+s_['id']),i!=1); x+=80
bx=left+w-6-46-2-2*20
button(g,fill,text,bx,y0,18,14,'<',True); button(g,fill,text,bx+20,y0,46,14,tr('console.manual.anim.pause'),True); button(g,fill,text,bx+68,y0,18,14,'>',True)
availH=top+h-6-46-(y0+18); iw=w-12; ih=round(iw*A['h']/A['w'])
if ih>availH: ih=availH; iw=round(ih*A['w']/A['h'])
ix=left+(w-iw)//2; iy=y0+18
fill(ix-1,iy-1,ix+iw+1,iy+ih+1,DIM)
f=min(sc['frames']-1,int(t*A['fps'])); pic=Image.open(R+f"textures/gui/console_manual/anim/{sc['id']}_{f:02d}.png").convert('RGB').resize((iw*S,ih*S)); im.paste(pic,(ix*S,iy*S))
by=iy+ih+2; length=sc['frames']/A['fps']; fill(ix,by,ix+iw,by+2,PANEL); fill(ix,by,ix+int(iw*t/length),by+2,AMBER)
p=max(i for i,v in enumerate(sc['phases']) if t>=v)
text(f"{tr('console.manual.anim.'+sc['id'])} · {tr('console.manual.anim.'+sc['id']+'.'+str(p))}",left+8,by+5,AMBER)
ty=by+16
for s_ in split(tr(f"console.manual.anim.{sc['id']}.{p}.d"),w-16): text(s_,left+8,ty,TEXT); ty+=10
text(tr('console.manual.anim.note'),left+6,top+h-12,MUTED)
im.save(str(OUT / 'mock_anim.png'))
print('ok')
