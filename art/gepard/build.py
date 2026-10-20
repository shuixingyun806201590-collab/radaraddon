"""Original Gepard game-art model and animation export.
Downloaded resources are visual references only and are not read by this build.
"""
from pathlib import Path
import base64
import hashlib
import json
import math
import struct
import sys
import uuid
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent
OUT = ROOT / "model-original"
OUT.mkdir(exist_ok=True)
PIXEL = True

def uid(s):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "radaraddon/gepard-original/" + s))

def rx(a):
    c, s = math.cos(a), math.sin(a)
    return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])

# Deliberately restrained painted-metal palette; nearest filtering, no PBR maps.
palette = [
    "#58634a", "#414b39", "#292e2a", "#77816b",
    "#a6aea0", "#3a4240", "#d6b168", "#635846",
    "#3c4739", "#909980", "#242e30", "#9ca58c",
    "#6a715c", "#4e5847", "#edb14f", "#53645e",
]
atlas = Image.new("RGBA", (256, 256))
d = ImageDraw.Draw(atlas)
for i, color in enumerate(palette):
    x, y = i % 4 * 64, i // 4 * 64
    d.rectangle((x, y, x + 63, y + 63), fill=color)
    rgb = tuple(int(color[j:j+2], 16) for j in (1, 3, 5))
    shade = tuple(max(0, c-7) for c in rgb)
    light = tuple(min(255, c+6) for c in rgb)
    # Large, quiet paint blocks instead of photograph noise.
    d.rectangle((x+5, y+8, x+27, y+10), fill=light)
    d.rectangle((x+31, y+40, x+58, y+43), fill=shade)
    d.line((x+3, y+61, x+60, y+61), fill=shade, width=1)
# Quiet olive pixel paint preserves the new panel silhouette.
for rect,color in [((3,4,23,6),"#606b52"),((38,22,60,24),"#505b43"),((12,45,32,47),"#535e46")]:
    d.rectangle(rect,fill=color)
# Dedicated perforated-metal pixel tile for engine/side screens, no alpha sorting.
x,y=0,192
d.rectangle((x,y,x+63,y+63),fill="#46513e")
for yy in range(y+3,y+62,5):
    for xx in range(x+3,x+62,5):d.rectangle((xx,yy,xx+1,yy+1),fill="#1c2421")
# Keep matte radar surfaces free of the generic panel streaks.
d.rectangle((128,128,191,191),fill="#2e3636")
atlas.save(OUT / "gepard_palette.png")

from geometry import make_vehicle
geometry,pivots,parent=make_vehicle()
# One surface per rigid part/palette tile, not one draw call per fin.
merged={}
for item in geometry:
    key=(item["group"],item["tile"])
    if key not in merged:
        merged[key]=item
    else:
        old=merged[key];offset=len(old["vertices"])
        old["vertices"]=np.concatenate((old["vertices"],item["vertices"]))
        old["faces"]=np.concatenate((old["faces"],item["faces"]+offset))
        old["original"]+=item["original"]
geometry=list(merged.values())
floor=min(g["vertices"][:,1].min() for g in geometry if g["group"]=="chassis")
for g in geometry:
    g["vertices"][:,1]-=floor
for p in pivots.values():
    p[1]-=floor

groups = list(pivots)

# Rigid parts and presentation clips remain separate for later game integration.
gltf = {
    "asset":{"version":"2.0","generator":"radaraddon original Gepard game-art pipeline",
             "copyright":"Newly authored radaraddon game-art geometry; no imported source mesh"},
    "scene":0, "scenes":[{"nodes":[i for i,g in enumerate(groups) if parent[g] is None]}], "nodes":[], "meshes":[],
    "materials":[], "textures":[{"source":0,"sampler":0}],
    "samplers":[{"magFilter":9728,"minFilter":9728,"wrapS":33071,"wrapT":33071}],
    "images":[{"uri":"gepard_palette.png"}], "buffers":[], "bufferViews":[], "accessors":[], "animations":[],
}
for mask in (False, True):
    gltf["materials"].append({
        "name": "paint_pixel" if not mask else "radar_lattice",
        "pbrMetallicRoughness":{"baseColorTexture":{"index":0},"metallicFactor":0,"roughnessFactor":1},
        "doubleSided":True,
        **({"alphaMode":"MASK","alphaCutoff":.5} if mask else {})
    })
gltf["materials"].append({"name":"exhaust_emissive","doubleSided":True,
    "pbrMetallicRoughness":{"baseColorTexture":{"index":0},"metallicFactor":0,"roughnessFactor":1},
    "emissiveTexture":{"index":0},"emissiveFactor":[1,1,1]})
blob = bytearray()
def accessor(a, kind, component=5126, target=None):
    a = np.array(a, dtype="<f4" if component==5126 else "<u4")
    while len(blob)%4: blob.append(0)
    offset = len(blob)
    blob.extend(a.tobytes())
    view = {"buffer":0,"byteOffset":offset,"byteLength":a.nbytes}
    if target: view["target"]=target
    gltf["bufferViews"].append(view)
    acc = {"bufferView":len(gltf["bufferViews"])-1,"componentType":component,"count":len(a),"type":kind}
    if kind in ("VEC3","SCALAR"):
        acc["min"]=np.atleast_1d(a.min(axis=0)).tolist()
        acc["max"]=np.atleast_1d(a.max(axis=0)).tolist()
    gltf["accessors"].append(acc)
    return len(gltf["accessors"])-1

for g in groups:
    local = pivots[g] - (pivots[parent[g]] if parent[g] else 0)
    gltf["nodes"].append({"name":g,"translation":local.tolist(),"children":[]})
    if g.startswith(("case_","flash_")):
        gltf["nodes"][-1]["scale"]=[0,0,0]
for g in groups:
    if parent[g]: gltf["nodes"][groups.index(parent[g])]["children"].append(groups.index(g))

bb = {"meta":{"format_version":"4.10","model_format":"free","box_uv":False},
      "name":"Gepard - original pixel model","model_identifier":"gepard_original",
      "resolution":{"width":256,"height":256},"elements":[],"outliner":[],"animations":[],
      "textures":[{"name":"gepard_palette.png","id":"0","uuid":uid("texture"),"width":256,"height":256,
                   "uv_width":256,"uv_height":256,"source":"data:image/png;base64,"+base64.b64encode((OUT/"gepard_palette.png").read_bytes()).decode()}]}
bbgroups = {g:{"name":g,"uuid":uid(g),"origin":(pivots[g]*16).tolist(),"rotation":[0,0,0],"children":[]} for g in groups}
for g in groups:
    if parent[g]: bbgroups[parent[g]]["children"].append(bbgroups[g])
    else: bb["outliner"].append(bbgroups[g])

for num, item in enumerate(geometry):
    group, tile, v, f = item["group"], item["tile"], item["vertices"], item["faces"]
    flat = v[f].reshape(-1,3)
    normals = np.cross(v[f[:,1]]-v[f[:,0]],v[f[:,2]]-v[f[:,0]])
    normals /= np.maximum(np.linalg.norm(normals,axis=1)[:,None],1e-12)
    averaged=np.zeros_like(v)
    for k in range(3):
        np.add.at(averaged,f[:,k],normals)
    averaged/=np.maximum(np.linalg.norm(averaged,axis=1)[:,None],1e-12)
    corners=averaged[f]
    # Smooth gentle curves but retain hard armor-panel corners.
    corners=np.where(((corners*normals[:,None]).sum(axis=2)>.86)[:,:,None],corners,normals[:,None])
    if PIXEL:
        corners=np.repeat(normals[:,None],3,axis=1)
    # World projected pixel tiles. UV remains within each atlas tile (no bleed).
    axes = np.abs(normals).argmax(axis=1)
    uv = np.zeros((len(f),3,2))
    for ax in range(3):
        pair = [[2,1],[0,2],[0,1]][ax]
        selected = v[f[axes==ax]][:,:,pair]
        # Shared bounds keep both triangles of a panel on the same UV plane.
        # Per-triangle wrapping would make diagonal color seams on flat armor.
        lower=v[:,pair].min(axis=0)
        extent=np.maximum(np.ptp(v[:,pair],axis=0),.001)
        projected=(selected-lower)/extent*59
        uv[axes==ax] = projected+2
    uv[:,:,0] += tile%4*64
    uv[:,:,1] += tile//4*64
    guv = uv.reshape(-1,2)/256
    node_id=len(gltf["nodes"]);mesh_id=len(gltf["meshes"])
    gltf["nodes"].append({"name":f"{group}_surface_{num}","mesh":mesh_id})
    gltf["nodes"][groups.index(group)]["children"].append(node_id)
    gltf["meshes"].append({"primitives":[{
        "attributes":{"POSITION":accessor(flat-pivots[group],"VEC3",target=34962),
                      "NORMAL":accessor(corners.reshape(-1,3),"VEC3",target=34962),
                      "TEXCOORD_0":accessor(guv,"VEC2",target=34962)},
        "material":2 if group.startswith("flash_") else (1 if tile==7 else 0)
    }]})
    ident=uid(f"surface{num}")
    faces={}
    for i,face in enumerate(f):
        keys=[f"v{j}" for j in face]
        faces[f"f{i}"]={"vertices":keys,"uv":{key:uv[i,k].tolist() for k,key in enumerate(keys)},"texture":0}
    bb["elements"].append({"name":f"{group}_{num}","type":"mesh","uuid":ident,
                           "origin":[0,0,0],"rotation":[0,0,0],
                           "vertices":{f"v{i}":(p*16).tolist() for i,p in enumerate(v)},"faces":faces})
    bbgroups[group]["children"].append(ident)

def animation(name, duration, tracks, loop=False):
    samplers, channels = [], []
    ba={"uuid":uid(name),"name":name,"length":duration,"loop":"loop" if loop else "hold",
        "override":False,"snapping":60,"animators":{}}
    for group, path, times, values in tracks:
        if path=="rotation":
            values=np.asarray(values,float)
            axis, angles=values[:,:3],values[:,3]
            quat=np.c_[axis*np.sin(angles[:,None]/2),np.cos(angles/2)]
            out=accessor(quat,"VEC4")
            bv=axis*np.degrees(angles[:,None])
            bv[:,:2]*=-1 # Blockbench 4 animation sign convention
            channel="rotation"
        elif path=="translation":
            values=np.asarray(values,float)
            local=pivots[group]-(pivots[parent[group]] if parent[group] else 0)
            out=accessor(values+local,"VEC3")
            bv=values*16;bv[:,0]*=-1
            channel="position"
        else:
            values=np.asarray(values,float)
            out=accessor(values,"VEC3")
            bv=values
            channel="scale"
        samplers.append({"input":accessor(times,"SCALAR"),"output":out,"interpolation":"LINEAR"})
        channels.append({"sampler":len(samplers)-1,"target":{"node":groups.index(group),"path":path}})
        frames=ba["animators"].setdefault(uid(group),{"name":group,"type":"bone","keyframes":[]})["keyframes"]
        for i,(t,vec) in enumerate(zip(times,bv)):
            frames.append({"uuid":uid(f"{name}/{group}/{channel}/{i}"),"channel":channel,"time":t,
                           "interpolation":"linear","data_points":[dict(zip(("x","y","z"),vec.tolist()))]})
    gltf["animations"].append({"name":name,"samplers":samplers,"channels":channels})
    bb["animations"].append(ba)


def smooth(t):
    t=max(0.,min(1.,float(t)));return t*t*(3-2*t)
def ry(a):
    c,s=math.cos(a),math.sin(a);return np.array([[c,0,s],[0,1,0],[-s,0,c]])
def pose(t):
    acquire=smooth(t/1.15);release=1-smooth((t-5.0)/1.6)
    yaw=math.radians(-28+15*smooth((t-1.3)/3))*acquire*release
    pitch=math.radians(24+9*smooth((t-1.3)/3))*acquire*release
    return yaw,pitch
markers={"note":"Original game presentation; illustrative timing, no weapon simulation.","clips":{}}
t=np.linspace(0,8,161)
animation('radar_scan',8,[('search_radar','rotation',t,[[0,1,0,x*math.tau/4] for x in t])],True)
animation('turret_traverse',8,[('turret','rotation',t,[[0,1,0,math.sin(x/8*math.tau)*math.radians(55)] for x in t])],True)
t=np.linspace(0,6,121)
animation('gun_elevation',6,[(g,'rotation',t,[[1,0,0,-math.radians(65)*math.sin(x/6*math.pi)**2] for x in t]) for g in ('gun_left','gun_right')],True)
animation('tracking_radar',6,[('track_yaw','rotation',t,[[0,1,0,math.sin(x/6*math.tau)*.45] for x in t]),('tracking_radar','rotation',t,[[1,0,0,-.4*math.sin(x/6*math.pi)**2] for x in t])],True)
t=np.linspace(0,5,101)
animation('radar_fold',5,[('search_arm','rotation',t,[[1,0,0,-math.radians(78)*(smooth(x/1.6) if x<2.6 else 1-smooth((x-2.6)/1.9))] for x in t])])
# Burst event schedule is deliberately presentation timing, not real cyclic rate.
events=[]
for side,sign in [('left',-1),('right',1)]:
    for i in range(18):events.append({'time':round(1.3+.15*i+(.065 if side=='right' else 0),4),'side':side,'index':i})
events.sort(key=lambda e:e['time'])
t=np.linspace(0,8.5,1021)
tracks=[('turret','rotation',t,[[0,1,0,pose(x)[0]] for x in t]),
        ('search_radar','rotation',t,[[0,1,0,x*math.tau/4] for x in t]),
        ('tracking_radar','rotation',t,[[1,0,0,-pose(x)[1]*.65] for x in t])]
for side in ('left','right'):
    times=[e['time'] for e in events if e['side']==side]
    recoil=[]
    for x in t:
        kick=0.
        for shot in times:
            age=x-shot
            if 0<=age<.13:kick=max(kick,.095*(smooth(age/.025) if age<.025 else 1-smooth((age-.025)/.105)))
        recoil.append([0,0,-kick])
    tracks.extend([('gun_'+side,'rotation',t,[[1,0,0,-pose(x)[1]] for x in t]),('barrel_'+side,'translation',t,recoil)])
for e in events:
    side=e['side'];sign=-1 if side=='left' else 1;shot=e['time'];i=e['index']
    yaw,pitch=pose(shot);gun=np.array([sign*1.36,2.74,-.60]);turret=np.array([0,1.7,.48])
    origin=turret+ry(yaw)@(gun+rx(-pitch)@np.array([sign*.39,-.34,-.20])-turret)
    velocity=ry(yaw)@np.array([sign*(1.5+.12*(i%4)),1.05+.1*(i%3),-.40])
    hit=(velocity[1]+math.sqrt(velocity[1]**2+12*(origin[1]-.13)))/6
    translation=[];rotation=[];scale=[]
    for x in t:
        age=max(0.,x-shot)
        travel=min(age,hit)+max(0.,min(age-hit,.85))*.40
        p=origin+velocity*np.array([travel,0,travel])
        if age<hit:p[1]=origin[1]+velocity[1]*age-3*age*age
        else:
            b=min(age-hit,.32);p[1]=.13+max(0.,.96*b-3*b*b)
        spin=min(age,hit+.45)*9+math.pi/2
        rest_angle=round(((hit+.45)*9+math.pi/2)/math.pi)*math.pi
        blend=smooth((age-hit)/.45)
        spin=spin*(1-blend)+rest_angle*blend
        if age>=hit:
            p[1]+=max(0.,abs(math.sin(spin))*.08-.012)
        p[1]=max(p[1],float(floor)+.08*abs(math.sin(spin))+.027*abs(math.cos(spin))+.004)
        translation.append(p.tolist())
        rotation.append([1,0,0,spin])
        size=0 if x<shot else 1-smooth((age-3.4)/.55)
        scale.append([size]*3)
    name=f'case_{side}_{i}'
    tracks.extend([(name,'translation',t,translation),(name,'rotation',t,rotation),(name,'scale',t,scale)])
animation('fire_burst',8.5,tracks)
markers['clips']['fire_burst']={'events':events,'acquire_end':1.15,'settle_end':8.5,'muzzles':['muzzle_left','muzzle_right']}
markers['shells']='Baked decorative toss/bounce/settle animation; not collision-enabled game entities.'
gltf["buffers"]=[{"byteLength":len(blob),"uri":"gepard.bin"}]
(OUT/"gepard.bin").write_bytes(blob)
(OUT/"gepard.gltf").write_text(json.dumps(gltf,separators=(",",":")),encoding="utf8")
(OUT/"gepard.bbmodel").write_text(json.dumps(bb,separators=(",",":")),encoding="utf8")
(OUT/"animation_markers.json").write_text(json.dumps(markers,indent=2),encoding="utf8")
# Standalone GLB embeds the palette for DCC import.
gltf["buffers"][0].pop("uri")
while len(blob)%4:blob.append(0)
img=(OUT/"gepard_palette.png").read_bytes()
gltf["bufferViews"].append({"buffer":0,"byteOffset":len(blob),"byteLength":len(img)})
blob.extend(img)
while len(blob)%4:blob.append(0)
gltf["images"]=[{"bufferView":len(gltf["bufferViews"])-1,"mimeType":"image/png"}]
gltf["buffers"][0]["byteLength"]=len(blob)
j=json.dumps(gltf,separators=(",",":")).encode()
while len(j)%4:j+=b" "
glb=struct.pack("<III",0x46546C67,2,12+8+len(j)+8+len(blob))+struct.pack("<II",len(j),0x4E4F534A)+j+struct.pack("<II",len(blob),0x004E4942)+blob
(OUT/"gepard.glb").write_bytes(glb)
rest_vertices=np.concatenate([g["vertices"] for g in geometry if not g["group"].startswith(("case_","flash_"))])
report={"imported_source_vertices":0,
        "output_triangles":sum(len(m["faces"]) for m in geometry),
        "parts":len(geometry),"animations":[a["name"] for a in gltf["animations"]],
        "dimensions":np.ptp(rest_vertices,axis=0).tolist(),"style":"original Minecraft-style low-poly geometry",
        "variant":"Gepard inspired game-art model; visual reference only, not an engineering replica",
        "sha256":{p.relative_to(OUT).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in OUT.rglob("*") if p.is_file() and p.name!="manifest.json"}}
(OUT/"manifest.json").write_text(json.dumps(report,indent=2),encoding="utf8")
print(json.dumps({k:v for k,v in report.items() if k!="sha256"},indent=2))
