"""Original N035-Irbis inspired Minecraft prop. Run with Python + Pillow + numpy.
Visual model only: proportions are game art, not a technical reconstruction.
"""
from pathlib import Path
import json, math, uuid, base64, struct, hashlib
import numpy as np
from PIL import Image, ImageDraw

ROOT=Path(__file__).resolve().parent
AT=256
atlas=Image.new('RGBA',(AT,AT),(52,61,60,255))
draw=ImageDraw.Draw(atlas)
# Four functional tones, original colors. Sixteen pixels per block on broad faces.
pal={
 'sage':[(64,77,65),(91,109,90),(121,140,112),(155,169,137)],
 'canvas':[(119,121,108),(157,160,143),(195,199,179),(218,222,203)],
 'teal':[(44,72,79),(64,104,117),(94,144,158),(137,177,183)],
 'steel':[(69,80,78),(112,128,123),(159,175,165),(193,207,193)],
 'dark':[(31,40,40),(43,54,54),(60,72,70),(85,96,87)],
 'ochre':[(101,83,45),(142,118,61),(182,154,85),(211,188,119)],
 'cable':[(73,72,56),(106,106,80),(139,139,105),(168,165,127)],
 'blue':[(30,53,74),(42,76,104),(57,111,153),(100,146,174)],
 'red':[(88,55,46),(126,77,61),(156,99,79),(180,128,103)]}
tiles={}; nextslot=0
def tile(name,kind,mode='plain'):
 global nextslot
 x=(nextslot%8)*32;y=(nextslot//8)*32;nextslot+=1
 c=pal[kind]; draw.rectangle((x,y,x+31,y+31),fill=c[2])
 # Sparse squared paint and local shadow; deliberately no full-length black seams.
 for xx,yy,ww,hh,t in [(2,3,3,2,1),(23,21,4,3,1),(18,5,3,2,3),(6,25,2,3,1)]:
  col=tuple(round(c[2][k]*.70+c[t][k]*.30) for k in range(3))
  draw.rectangle((x+xx,y+yy,x+xx+ww,y+yy+hh),fill=col)
 if mode=='panel':
  draw.rectangle((x+1,y+1,x+12,y+1),fill=c[3])
  for xx,yy in [(2,2),(26,2),(2,26),(26,26)]:
   draw.rectangle((x+xx,y+yy,x+xx+1,y+yy+1),fill=c[0]);draw.point((x+xx,y+yy),fill=c[3])
  draw.rectangle((x+10,y+24,x+23,y+25),fill=c[1])
 if mode=='vent':
  for yy in [2,4,6]:
   draw.point((x+2,y+yy),fill=c[0]);draw.point((x+3,y+yy),fill=c[1])
  for yy in [6,11,16]:
   for xx in [5,10,15,20]:
    draw.rectangle((x+xx,y+yy,x+xx+1,y+yy+2),fill=c[0]);draw.point((x+xx,y+yy+3),fill=c[3])
 if mode=='canvas':
  for xx,yy in [(4,6),(12,22),(24,13)]:
   draw.rectangle((x+xx,y+yy,x+xx+3,y+yy+1),fill=tuple((c[1][k]+c[2][k]*2)//3 for k in range(3)))
 if mode=='front':
  # Own graphic ID, no attempt at copying unreadable Cyrillic maintenance instructions.
  rc=pal['red'][2]
  for yy,rows in [(9,[[2,3,6,7,10,11,14,15],[2,5,6,10,13,14],[2,3,5,6,7,10,11,13,14,15]])]:
   for dy,row in enumerate(rows):
    for xx in row:draw.point((x+7+xx,y+yy+dy),fill=rc)
  for off,glyph in [(0,['111','001','111','100','111']),(4,['111','001','111','001','111'])]:
   for gy,row in enumerate(glyph):
    for gx,cbit in enumerate(row):
     if cbit=='1':draw.point((x+13+off+gx,y+21+gy),fill=rc)
 tiles[name]=(x,y)
for key in pal:tile(key,key)
for key in ['sage','teal','steel','ochre','blue']:tile(key+'_panel',key,'panel')
tile('vent','steel','vent');tile('cloth','canvas','canvas');tile('face','ochre','plain')
atlas.save(ROOT/'irbis-atlas.png')
sample=Image.new('RGB',(960,260),(232,235,225));sd=ImageDraw.Draw(sample)
for i,key in enumerate(['face','cloth','teal_panel','steel_panel','vent','cable']):
 x,y=tiles[key];sample.paste(atlas.crop((x,y,x+32,y+32)).resize((128,128),Image.Resampling.NEAREST),(24+i*156,44));sd.text((24+i*156,186),key,fill=(45,61,56))
sample.save(ROOT/'material-swatches.png')

meshes=[]
def uid(s):return str(uuid.uuid5(uuid.NAMESPACE_URL,'irbis-art-v1/'+s))
def add(name,vs,faces,mat,group,uv=None):
 """Outward winding supplied by primitives. UV has uniform pixels/unit scale."""
 fs=[]
 for i,ix in enumerate(faces):
  p=np.array([vs[j] for j in ix],float)
  if uv is not None:coords=uv[i]
  else:
   e=p[1]-p[0];e/=np.linalg.norm(e);n=np.cross(p[1]-p[0],p[2]-p[0]);n/=np.linalg.norm(n);v=np.cross(n,e)
   coords=np.array([[np.dot(a-p[0],e),-np.dot(a-p[0],v)] for a in p]);coords-=coords.min(axis=0);coords+=1
  tx,ty=tiles[mat[i] if isinstance(mat,list) else mat]
  coords=[[round(float(a)+tx,5),round(float(b)+ty,5)] for a,b in coords]
  fs.append({'v':ix,'uv':coords})
 meshes.append({'n':name,'g':group,'v':[[round(float(a),6) for a in v] for v in vs],'f':fs})
def box(name,lo,hi,mat,group='equipment'):
 x,y,z=lo;X,Y,Z=hi
 vs=[[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]]
 add(name,vs,[[1,0,3,2],[4,5,6,7],[0,4,7,3],[5,1,2,6],[3,7,6,2],[0,1,5,4]],mat,group)
def ring(name,r1,r2,z1,z2,mat,group='frame',cy=14,n=12):
 vs=[]
 for z,r in [(z1,r2),(z2,r2),(z1,r1),(z2,r1)]:
  for i in range(n):a=2*math.pi*(i+.5)/n;vs.append([math.cos(a)*r,cy+math.sin(a)*r,z])
 fs=[]
 for i in range(n):
  j=(i+1)%n;fs += [[i,j,n+j,n+i],[2*n+j,2*n+i,3*n+i,3*n+j],[j,i,2*n+i,2*n+j],[n+i,n+j,3*n+j,3*n+i]]
 add(name,vs,fs,mat,group)
def drum(name,rings,mat,group='equipment',cx=0,cy=14,n=12,front=None):
 vs=[]
 for z,r in rings:
  for i in range(n):a=2*math.pi*(i+.5)/n;vs.append([cx+math.cos(a)*r,cy+math.sin(a)*r,z])
 fs=[];mats=[];uvs=[]
 for k in range(len(rings)-1):
  for i in range(n):
   j=(i+1)%n;ix=[k*n+i,k*n+j,(k+1)*n+j,(k+1)*n+i];fs.append(ix);mats.append(mat)
   w=np.linalg.norm(np.array(vs[ix[1]])-vs[ix[0]]);h=abs(rings[k+1][0]-rings[k][0]);uvs.append([[1,1],[1+w,1],[1+w,1+h],[1,1+h]])
 for k,reverse in [(0,True),(len(rings)-1,False)]:
  ci=len(vs);vs.append([cx,cy,rings[k][0]])
  for i in range(n):
   j=(i+1)%n;ix=[ci,k*n+j,k*n+i] if reverse else [ci,k*n+i,k*n+j];fs.append(ix);mats.append(front if reverse and front else mat)
   uvs.append([[16+(-1 if reverse else 1)*(vs[q][0]-cx),16-(vs[q][1]-cy)] for q in ix])
 add(name,vs,fs,mats,group,uvs)
def beam(name,a,b,width,mat,group='cables'):
 a=np.array(a,float);b=np.array(b,float);v=b-a;v/=np.linalg.norm(v);up=np.array([0,1.,0]) if abs(v[1])<.9 else np.array([1.,0,0]);u=np.cross(v,up);u/=np.linalg.norm(u);w=np.cross(u,v)
 vs=[(c+width/2*(su*u+sw*w)).tolist() for c in [a,b] for su,sw in [(-1,-1),(1,-1),(1,1),(-1,1)]]
 # Correct generic winding by convex-centroid check.
 fs=[[0,1,2,3],[7,6,5,4],[0,4,5,1],[1,5,6,2],[2,6,7,3],[3,7,4,0]];center=(a+b)/2
 for f in fs:
  p=np.array([vs[j] for j in f]);normal=np.cross(p[1]-p[0],p[2]-p[0])
  if np.dot(normal,p.mean(axis=0)-center)<0:f.reverse()
 add(name,vs,fs,mat,group)
def cable(name,path,width=.65,mat='cable'):
 for i in range(len(path)-1):beam(name+'_'+str(i),path[i],path[i+1],width*(.96**i),mat)
