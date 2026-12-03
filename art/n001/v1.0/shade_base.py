"""Local V1.1 native material edit: pixel contact shading for the approved base.

Only base UV islands move into previously unused atlas space. Geometry, all other
UVs, the existing 96 atlas rows and the viewer's lighting are left unchanged.
"""
import json, math
import numpy as np
from PIL import Image

PREFIXES=('runner_','mount_foot_','crossmember_','isolation_pad_','equipment_tray','cabinet_','rack_','drive_','cheek_','service_')

def apply_base_shadows(root,meshes,atlas):
 old=np.asarray(atlas).copy();records=[];tri=[];owners=[]
 for mi,m in enumerate(meshes):
  for f in m['f']:
   p=np.array([m['v'][i] for i in f['v']],float)
   for j in range(1,len(p)-1):tri.append(p[[0,j,j+1]]);owners.append(mi)
   if not m['n'].startswith(PREFIXES):continue
   uv=np.array(f['uv']);lo=uv.min(axis=0);span=uv.max(axis=0)-lo
   wh=np.maximum(2,np.ceil(span*1.5).astype(int))
   records.append({'mi':mi,'m':m,'f':f,'p':p,'uv':uv,'lo':lo,'span':span,'wh':wh})
 triangles=np.array(tri);owners=np.array(owners);tmin=triangles.min(axis=1);tmax=triangles.max(axis=1)
 # Larger islands first; one-pixel edge padding protects the exported texture.
 records.sort(key=lambda r:(-int(r['wh'][1]),-int(r['wh'][0])))
 x=0;y=96;row=0;changed=set();ao_values=[]
 for r in records:
  w,h=map(int,r['wh']);pw,ph=w+2,h+2
  if x+pw>256:x=0;y+=row;row=0
  if y+ph>224:raise ValueError('Local base islands exceed the spare atlas area')
  f,p,uv=r['f'],r['p'],r['uv'];lo,span=r['lo'],r['span']
  affine=np.linalg.lstsq(np.column_stack([uv,np.ones(len(uv))]),p,rcond=None)[0]
  yy,xx=np.mgrid[0:h,0:w]
  samples=np.column_stack([lo[0]+(xx.ravel()+.5)*span[0]/w,
                           lo[1]+(yy.ravel()+.5)*span[1]/h])
  positions=np.column_stack([samples,np.ones(len(samples))])@affine
  n=np.cross(p[1]-p[0],p[2]-p[0]);n/=np.linalg.norm(n)
  e=p[1]-p[0];e/=np.linalg.norm(e);v=np.cross(n,e)
  # Fixed hemisphere samples; source triangles, not an AABB approximation.
  rays=[]
  for k in range(16):
   u=(k+.5)/16;a=k*math.pi*(3-math.sqrt(5))
   rays.append(n*math.sqrt(1-u)+(e*math.cos(a)+v*math.sin(a))*math.sqrt(u))
  rays=np.array(rays);distance=1.5
  sel=(owners!=r['mi']) & np.all(tmax>=p.min(axis=0)-distance,axis=1) & np.all(tmin<=p.max(axis=0)+distance,axis=1)
  nearby=triangles[sel];occ=np.zeros(len(positions))
  if len(nearby):
   e1=nearby[:,1]-nearby[:,0];e2=nearby[:,2]-nearby[:,0]
   hh=np.cross(rays[:,None,:],e2[None,:,:]);det=np.einsum('tj,rtj->rt',e1,hh)
   valid=np.abs(det)>1e-8;inv=np.divide(1.,det,out=np.zeros_like(det),where=valid)
   for start in range(0,len(positions),96):
    pp=positions[start:start+96]+n*.035;s=pp[:,None,:]-nearby[None,:,0]
    a=np.einsum('ptj,rtj->prt',s,hh)*inv[None,:,:]
    q=np.cross(s,e1[None,:,:]);b=np.einsum('rj,ptj->prt',rays,q)*inv[None,:,:]
    dist=np.einsum('tj,ptj->pt',e2,q)[:,None,:]*inv[None,:,:]
    hit=valid[None,:,:]&(a>=0)&(b>=0)&(a+b<=1)&(dist>.025)&(dist<distance)
    nearest=np.where(hit,dist,distance).min(axis=2)
    occ[start:start+len(pp)]=np.mean(np.where(nearest<distance,.55+.45*(1-nearest/distance),0),axis=1)
  # Four discrete, restrained levels. No pure black and no soft gradients.
  shade=np.round(np.clip(occ,0,.9)*4)/4*.32
  name=r['m']['n'];bounds=np.array(r['m']['v']);height=bounds[:,1].max()-bounds[:,1].min()
  # A narrow face retains a readable lower plane at normal viewing distance.
  if abs(n[1])<.2:
   fraction=(positions[:,1]-bounds[:,1].min())/max(height,.001)
   if name.startswith('runner_flange_'):shade+=np.where(fraction<.48,.10,0)
   elif name.startswith('runner_'):shade+=np.where(fraction<.35,.06,0)
   elif name.startswith('isolation_pad_'):shade+=np.where(fraction>.62,.09,0)
   elif name.startswith('mount_foot_'):shade+=np.where(fraction<.45,.08,0)
  pix=old[np.clip(samples[:,1].astype(int),0,255),np.clip(samples[:,0].astype(int),0,255)].astype(float)
  # Preserve the existing material hue and original sparse pixel shapes.
  pix[:,:3]*=(1-np.minimum(shade,.34))[:,None]
  pix=np.clip(np.round(pix),0,255).astype(np.uint8).reshape(h,w,4)
  padded=np.pad(pix,((1,1),(1,1),(0,0)),mode='edge')
  atlas.paste(Image.fromarray(padded),(x,y))
  f['uv']=[[round(float(x+1+(a-lo[0])*w/span[0]),5),round(float(y+1+(b-lo[1])*h/span[1]),5)] for a,b in uv]
  changed.add(name);ao_values.extend(shade.tolist());x+=pw;row=max(row,ph)
 assert np.array_equal(old[:96],np.asarray(atlas)[:96])
 atlas.save(root/'n001-atlas.png')
 result={'revision':'N001-V1.0','changed_parts':sorted(changed),'face_islands':len(records),
         'atlas_last_row':y+row,'geometry_changed':False,'original_atlas_rows_preserved':96,
         'shade_levels':'Four quantized contact levels plus narrow lower-face tint',
         'max_darkening':round(float(min(.34,max(ao_values))),3),'viewer_light_changed':False}
 (root/'base-material-edit.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
 return result
