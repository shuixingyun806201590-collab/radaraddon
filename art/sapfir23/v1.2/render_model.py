"""Offline orthographic renders of the actual exported meshes and texture, no browser."""
from pathlib import Path
import json,math
import numpy as np
from PIL import Image,ImageDraw,ImageFont
from preview_fonts import preview_font
P=Path(__file__).resolve().parent;D=json.loads((P/'model-data.json').read_text());T=np.array(Image.open(P/'sapfir23-atlas.png').convert('RGB'))
def render(az,el,gray=False,w=1200,h=850):
 pix=np.empty((h,w,3),dtype=np.uint8);pix[:]=(238,240,233);depth=np.full((h,w),-1e9);sc=min(w/36,h/26)
 ca,sa,ce,se=math.cos(az),math.sin(az),math.cos(el),math.sin(el)
 for m in D['meshes']:
  vs=np.array(m['v']);v=vs-np.array([0,7.5,.6]);u=v[:,0]*ca-v[:,2]*sa;z=v[:,0]*sa+v[:,2]*ca
  ps=np.array([w/2+u*sc,h*.52-(v[:,1]*ce-z*se)*sc,v[:,1]*se+z*ce]).T
  for f in m['f']:
   ix=f['v'];uv=np.array(f['uv']);q=ps[ix];nn=np.cross(vs[ix[1]]-vs[ix[0]],vs[ix[2]]-vs[ix[0]]);nn/=np.linalg.norm(nn)
   shade=.86+.26*np.dot(nn,[-.34,.88,-.30])
   for j in range(1,len(ix)-1):
    a,b,c=q[[0,j,j+1]];aa=b-a;bb=c-a;det=aa[0]*bb[1]-bb[0]*aa[1]
    if det>=-.001:continue
    l=max(0,int(min(a[0],b[0],c[0])));r=min(w-1,int(max(a[0],b[0],c[0]))+1);t=max(0,int(min(a[1],b[1],c[1])));bo=min(h-1,int(max(a[1],b[1],c[1]))+1)
    if r<l or bo<t:continue
    yy,xx=np.mgrid[t:bo+1,l:r+1];xx=xx+.5-a[0];yy=yy+.5-a[1];s=(xx*bb[1]-bb[0]*yy)/det;k=(aa[0]*yy-xx*aa[1])/det
    zz=a[2]+aa[2]*s+bb[2]*k;mask=(s>=0)&(k>=0)&(s+k<=1)&(zz>depth[t:bo+1,l:r+1])
    coords=uv[0]+s[:,:,None]*(uv[j]-uv[0])+k[:,:,None]*(uv[j+1]-uv[0]);coords=np.clip(coords.astype(int),0,255)
    col=np.array([154,164,158]) if gray else T[coords[:,:,1],coords[:,:,0]]
    col=np.clip(col*shade+[3,4,3],0,255).astype(np.uint8)
    pix[t:bo+1,l:r+1][mask]=col if gray else col[mask];depth[t:bo+1,l:r+1][mask]=zz[mask]
 return Image.fromarray(pix)
views=[('preview-front',2.4,.31,False),('preview-rear',-.65,.38,False),('preview-side',math.pi/2,.05,False),('preview-gray',2.4,.31,True),('preview-face',math.pi,0,False),('preview-top',math.pi,1.56,False)]
for name,a,b,g in views:render(a,b,g).save(P/(name+'.png'))
sheet=Image.new('RGB',(1600,1200),(238,240,233));dr=ImageDraw.Draw(sheet)
font=preview_font(24)
for i,name in enumerate(['preview-front','preview-rear','preview-side','preview-gray']):
 im=Image.open(P/(name+'.png')).resize((800,567),Image.Resampling.LANCZOS);x=(i%2)*800;y=(i//2)*600;sheet.paste(im,(x,y));dr.text((x+24,y+555),['01 / 前侧视','02 / 后侧视','03 / 侧视','04 / 灰模'][i],font=font,fill=(68,90,75))
sheet.save(P/'Sapfir-23-views.png');print('Rendered 6 views and contact sheet from exported mesh data.')
