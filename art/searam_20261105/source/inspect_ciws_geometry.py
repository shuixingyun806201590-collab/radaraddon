"""Measure and render a shape-only contact sheet from the unmodified Java cuboids."""
import json
from pathlib import Path
import numpy as np
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from mpl_toolkits.mplot3d.art3d import Poly3DCollection

ROOT = Path(__file__).resolve().parent
d = json.loads((ROOT / 'ciws_source_geometry.json').read_text())
matrices = {}
meshes = []

def rotation(angles):
    x, y, z = angles
    cx, cy, cz = np.cos([x, y, z]); sx, sy, sz = np.sin([x, y, z])
    return np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]]) @ np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]]) @ np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])

for part in d['parts']:
    m = np.eye(4);m[:3,:3] = rotation(part['rotation_radians']);m[:3,3] = part['pivot']
    if part['parent'] is not None:
        m = matrices[part['parent']] @ m
    matrices[part['name']] = m
    for c in part['cubes']:
        lo=np.array(c['origin'])-c['deform'];hi=np.array(c['origin'])+c['size']+c['deform']
        x,y,z=lo;X,Y,Z=hi
        points=np.array([[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]])
        points=points @ m[:3,:3].T + m[:3,3]
        points=(points * [-1,-1,1] + [0,24,0]) / 16
        meshes.append((part['name'],c['name'],points))
all_points=np.concatenate([p for _,_,p in meshes])
lo,hi=all_points.min(axis=0),all_points.max(axis=0)
metrics={'minimum_blocks':lo.tolist(),'maximum_blocks':hi.tolist(),'dimensions_blocks':(hi-lo).tolist(),
         'part_count':len(d['parts']),'cuboid_count':len(meshes),
         'notes':'Computed with each local Euler transform and exact CubeDeformation. Y is world-up, barrel faces -Z. No UV/size edits.'}
(ROOT/'ciws_source_bounds.json').write_text(json.dumps(metrics,indent=2)+'\n')
print(json.dumps(metrics,indent=2))

faces=[[0,1,2,3],[4,5,6,7],[0,4,7,3],[1,5,6,2],[0,1,5,4],[3,2,6,7]]
colors={'base':'#959da5','yaw':'#b5bdc4','cube_r1':'#9da7af','cube_r2':'#9da7af','pitch':'#d4d8dc','gun':'#5c646e'}
fig=plt.figure(figsize=(12,9),facecolor='#17202b')
for i,(title,elev,azim) in enumerate([('FRONT',0,-90),('SIDE',0,0),('TOP',90,-90),('THREE QUARTER',19,-47)]):
    ax=fig.add_subplot(2,2,i+1,projection='3d',facecolor='#17202b')
    for name,_,p in meshes:
        p=p[:,[0,2,1]]
        ax.add_collection3d(Poly3DCollection([p[f] for f in faces],facecolors=colors[name],edgecolors='#29333d',linewidths=.4))
    ax.set(xlim=(lo[0]-.15,hi[0]+.15),ylim=(lo[2]-.15,hi[2]+.15),zlim=(lo[1],hi[1]+.15))
    ax.set_box_aspect((hi-lo)[[0,2,1]])
    ax.view_init(elev=elev,azim=azim);ax.set_proj_type('ortho');ax.set_axis_off()
    ax.set_title(title,color='white',fontsize=12,pad=-2)
fig.suptitle('CURRENT BREAD CIWS - EXACT SOURCE GEOMETRY\nShape inspection only: original atlas is supplied separately',color='white',fontsize=14)
fig.subplots_adjust(left=0,right=1,bottom=.01,top=.90,wspace=.01,hspace=.05)
fig.savefig(ROOT/'ciws_source_shape.png',dpi=150,facecolor=fig.get_facecolor())
