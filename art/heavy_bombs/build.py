"""Original exterior props, metres; restrained semi-realistic mod style, no copied meshes."""
from pathlib import Path
import math, json
import numpy as np
from PIL import Image, ImageDraw
from exporter import export

ROOT=Path(__file__).resolve().parent
PALETTES={
 'green':['#454f39','#3b4533','#5b654c','#4f5942'],
 'gray':['#747d75','#626c65','#8b9389','#7b857a'],
 'dark':['#3d443d','#303831','#515a4f','#464e43'],
 'yellow':['#b99e4e','#a08a45','#cbb66a','#baa557'],
 'metal':['#5b645e','#48534d','#79847b','#667269'],
}

class Builder:
 def __init__(self,name,label):
  self.name=name;self.label=label;self.parts=[];self.image=Image.new('RGBA',(512,512),(0,0,0,0));self.draw=ImageDraw.Draw(self.image)
  self.x=2;self.y=2;self.row=0;self.regions={}
 def tile(self,style,w,h):
  w=max(2,int(math.ceil(w*32)));h=max(2,int(math.ceil(h*32)));key=(style,w,h)
  if key in self.regions:return self.regions[key]
  if self.x+w+2>512:self.x=2;self.y+=self.row+3;self.row=0
  assert self.y+h+2<512
  x,y=self.x,self.y;self.x+=w+3;self.row=max(h,self.row)
  material=style.split(':')[0];c=PALETTES[material]
  patch=Image.new('RGBA',(w,h),c[0]);d=ImageDraw.Draw(patch)
  if ':body' in style:
   for xx in [2,w-3]:
    d.line((xx,1,xx,h-2),fill=c[1]);d.point((min(xx+1,w-1),1),fill=c[3])
   # Deliberately placed paint chips, not uniform procedural noise.
   if w>22 and h>4:
    d.rectangle((w//3,1,w//3+2,1),fill=c[3]);d.rectangle((w-10,h-2,w-8,h-2),fill=c[2])
  if ':label' in style:
   glyphs={'F':['111','100','110','100','100'],'A':['010','101','111','101','101'],'B':['110','101','110','101','110'],'M':['101','111','111','101','101'],'O':['111','101','101','101','111'],'3':['110','001','010','001','110'],'9':['111','101','111','001','111'],'0':['111','101','101','101','111'],'-':['000','000','111','000','000']}
   glyphs.update({'G':['111','100','101','101','111'],'U':['101','101','101','101','111'],'5':['111','100','110','001','110'],'7':['111','001','010','010','010']})
   text='GBU-57' if self.name=='gbu57' else ('3000' if self.name=='fab3000' else '9000')
   xx=max(3,(w-len(text)*4)//2);yy=max(0,(h-5)//2)
   for char in text:
    for j,line in enumerate(glyphs[char]):
     for i,v in enumerate(line):
      if v=='1' and xx+i<w-2 and yy+j<h:d.point((xx+i,yy+j),fill='#d0cfad')
    xx+=4
  self.image.paste(patch,(x,y));self.image.paste(patch.resize((w+2,h+2),Image.Resampling.NEAREST),(x-1,y-1));self.image.paste(patch,(x,y))
  self.regions[key]=(x,y,w,h);return x,y,w,h
 def face(self,points,style='green',group='body',normals=None):
  v=np.array(points,float);normal=np.cross(v[1]-v[0],v[2]-v[0]);assert np.linalg.norm(normal)>1e-10
  # Local planar axes, true physical pixel density rather than global palette projection.
  axis=v[1]-v[0];axis/=np.linalg.norm(axis);normal/=np.linalg.norm(normal);up=np.cross(normal,axis)
  uv=np.stack(((v-v[0])@axis,(v-v[0])@up),axis=1);lo=uv.min(0);span=uv.max(0)-lo
  x,y,w,h=self.tile(style,*span);uv=(uv-lo)/np.maximum(span,1e-10)
  uv[:,1]=1-uv[:,1]
  if ':label' in style and normal[2]<0:uv[:,0]=1-uv[:,0]
  uv=uv*[w,h]+[x,y]
  f=np.array([[0,i,i+1] for i in range(1,len(v)-1)])
  vertex_normals=np.array(normals,float) if normals is not None else np.repeat(normal[None,:],len(v),axis=0)
  vertex_normals/=np.linalg.norm(vertex_normals,axis=1)[:,None]
  self.parts.append(dict(group=group,tile=0,vertices=v,faces=f,uv=uv[f],normals=vertex_normals,original=1))
 def box(self,c,s,style='green',group='body'):
  v=np.array([[-1,-1,-1],[1,-1,-1],[1,1,-1],[-1,1,-1],[-1,-1,1],[1,-1,1],[1,1,1],[-1,1,1]])*np.array(s)/2+c
  for f in [[0,3,2,1],[4,5,6,7],[0,1,5,4],[3,7,6,2],[0,4,7,3],[1,2,6,5]]:self.face(v[f],style,group)
 def lathe(self,profile,style='green',group='body',sides=16,label=False):
  # Sixteen-sided silhouette; keep fins and collars crisp rather than smoothing all parts.
  angles=np.arange(sides)*math.tau/sides+math.pi/sides
  rings=[np.array([[x,r*math.cos(a),r*math.sin(a)] for a in angles]) for x,r in profile]
  slopes=[(profile[k+1][1]-profile[k][1])/(profile[k+1][0]-profile[k][0]) for k in range(len(profile)-1)]
  nodal=[slopes[0]]+[(slopes[k-1]+slopes[k])/2 for k in range(1,len(profile)-1)]+[slopes[-1]]
  def norm(k,i):return[-nodal[k],math.cos(angles[i]),math.sin(angles[i])]
  for j in range(len(rings)-1):
   for i in range(sides):
    nxt=(i+1)%sides;st=style
    if label and j==1 and i in [3,11]:st=style.split(':')[0]+':label'
    self.face([rings[j][nxt],rings[j+1][nxt],rings[j+1][i],rings[j][i]],st,group,[norm(j,nxt),norm(j+1,nxt),norm(j+1,i),norm(j,i)])
  self.face(rings[0][::-1],style.split(':')[0],group);self.face(rings[-1],style.split(':')[0],group)
 def ring(self,x0,x1,r,thick,style,group='tail'):
  angles=np.arange(16)*math.tau/16+math.pi/16
  def pt(x,rr,a):return[x,rr*math.cos(a),rr*math.sin(a)]
  for i,a in enumerate(angles):
   b=angles[(i+1)%16]
   for p in [[pt(x0,r,a),pt(x0,r,b),pt(x1,r,b),pt(x1,r,a)],
             [pt(x0,r-thick,b),pt(x0,r-thick,a),pt(x1,r-thick,a),pt(x1,r-thick,b)],
             [pt(x0,r-thick,a),pt(x0,r-thick,b),pt(x0,r,b),pt(x0,r,a)],
             [pt(x1,r,a),pt(x1,r,b),pt(x1,r-thick,b),pt(x1,r-thick,a)]]:self.face(p,style,group)
 def fin(self,poly,angle,thickness,style,group='tail'):
  # Planar polygon in longitudinal/radial coordinates, finite thickness.
  def pt(x,r,t):return[x,r*math.cos(angle)-t*math.sin(angle),r*math.sin(angle)+t*math.cos(angle)]
  a=[pt(x,r,-thickness/2) for x,r in poly];b=[pt(x,r,thickness/2) for x,r in poly]
  self.face(a[::-1],style,group);self.face(b,style,group)
  for i in range(len(a)):
   j=(i+1)%len(a);self.face([a[i],a[j],b[j],b[i]],style,group)
 def lug(self,x,r,style):
  # Connected, blocky suspension eyes. Three cuboids, genuine opening.
  for dx in [-.07,.07]:self.box([x+dx,r+.035,0],[.045,.15,.07],style,'fittings')
  self.box([x,r+.105,0],[.185,.045,.07],style,'fittings')
 def save(self,spec):
  groups=list(dict.fromkeys(p['group'] for p in self.parts));pivots={g:np.zeros(3) for g in groups};parent={g:None for g in groups}
  report=export(ROOT/'models',self.name,self.parts,pivots,parent,[],self.image)
  report.update(spec);report['label']=self.label;report['texels_per_metre']=32;report['scope']='Original semi-realistic exterior art; not game integration'
  (ROOT/'models'/self.name/'manifest.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf8');return report

def fab(name,L,D):
 b=Builder(name,'FAB-3000 M54' if name=='fab3000' else 'FAB-9000 M54');r=D/2;a=-L/2;z=L/2
 # Short blunt nose, broad cylinder and a distinct tapered tail, never stretch a missile mesh.
 b.lathe([(a,.13*r),(a+.025*L,.36*r),(a+.055*L,.60*r),(a+.09*L,.79*r),(a+.13*L,.92*r),(a+.175*L,.99*r),(a+.205*L,r)],'gray', 'nose')
 b.ring(a+.125*L,a+.15*L,.96*r,.08,'metal','nose')
 b.lathe([(a+.205*L,r),(a+.24*L,r),(a+.64*L,r),(a+.69*L,.94*r)],'gray:body',label=True)
 b.lathe([(a+.69*L,.94*r),(a+.76*L,.77*r),(a+.82*L,.53*r),(a+.89*L,.28*r),(z-.03,.21*r)],'dark','tail')
 # Four broad fins meet the aft stabilizer band; nose ring is a separate visible silhouette.
 for ang in [math.pi/4,3*math.pi/4,5*math.pi/4,7*math.pi/4]:
  b.fin([(a+.69*L,.22*r),(a+.73*L,1.02*r),(z,1.02*r),(z,.20*r)],ang,.035,'gray','tail')
 b.ring(z-.17*L,z,1.02*r,.035,'gray','tail')
 for xx in [a+.34*L,a+.55*L]:b.lug(xx,r*.924,'metal')
 return b.save({'length_m':L,'body_diameter_m':D,'dimension_status':'public reference proportions; primary dimensional sheet not verified'})

def mop():
 b=Builder('gbu57','GBU-57 MOP');L=6.2484;r=.8001/2;a=-L/2;z=L/2
 # Rebuilt MOP exterior, not a rescaled MOAB. Public overall proportions only.
 b.lathe([(a,.045),(a+.14,.12),(a+.32,.235),(a+.52,.33),(a+.70,.385),(a+.86,r)],'green','nose')
 b.lathe([(a+.86,r),(a+1.02,r),(z-1.3,r),(z-1.12,.395)],'green:body',label=True)
 b.ring(a+.90,a+.95,r+.006,.018,'yellow','marking_band')
 b.lathe([(z-1.12,.395),(z-.91,.35),(z-.66,.285),(z-.34,.22),(z,.185)],'dark','tail')
 # Restrained longitudinal stabilizing surfaces at the aft body.
 for n in range(4):
  ang=n*math.pi/2+math.pi/4
  b.fin([(z-2.05,.38),(z-1.72,.56),(z-.68,.56),(z-.32,.22)],ang,.035,'green','fins')
 # Grid openings face the airflow. Bars have real axial depth, unlike flat side lattices.
 for n in range(4):
  angle=n*math.pi/2+math.pi/4
  def gridbar(rr,tt,sr,st):
   old=len(b.parts);b.box([z-.23,rr,tt],[.18,sr,st],'metal','grid_fins')
   for p in b.parts[old:]:
    for key in ['vertices','normals']:
     v=p[key];yy=v[:,1].copy();zz=v[:,2].copy();v[:,1]=yy*math.cos(angle)-zz*math.sin(angle);v[:,2]=yy*math.sin(angle)+zz*math.cos(angle)
  for rr in [.27,.46,.65,.84]:gridbar(rr,0,.032,.59)
  for tt in [-.28,-.093,.093,.28]:gridbar(.555,tt,.602,.032)
  gridbar(.25,0,.20,.12)
 for xx in [-.68,.48]:b.lug(xx,r*.98,'green')
 b.box([-.10,r*.98+.022,0],[1.9,.065,.10],'green','fittings')
 return b.save({'length_m':L,'body_diameter_m':2*r,'dimension_status':'Public exterior proportions: 20.5 ft / 31.5 in; photographic details simplified, not an engineering drawing','reference':'https://www.af.mil/About-Us/Fact-Sheets/Display/Article/104614/massive-ordnance-penetrator/'})

if __name__=='__main__':
 reports=[fab('fab3000',3.3,.82),fab('fab9000',5.05,1.2),mop()]
 (ROOT/'manifest.json').write_text(json.dumps(reports,ensure_ascii=False,indent=2),encoding='utf8');print(json.dumps(reports,ensure_ascii=False,indent=2))
