"""Original Tor game-art model and animation export.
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
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "radaraddon/tor-original/" + s))

def rx(a):
    c, s = math.cos(a), math.sin(a)
    return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])

# Deliberately restrained painted-metal palette; nearest filtering, no PBR maps.
palette = [
    "#68735a", "#5b674f", "#303637", "#78816b",
    "#d2d6c5", "#414b45", "#c9bc80", "#4d5c4c",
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
# Wire mesh uses an alpha-tested grid in its own tile.
d.rectangle((192,64,255,127),fill=(0,0,0,0))
for j in range(0,64,4):
    d.line((192+j,64,192+j,127),fill="#89947b",width=1)
    d.line((192,64+j,255,64+j),fill="#65725b",width=1)
atlas.save(OUT / "tor_palette.png")

# All delivery geometry is authored in original_geometry.py. The downloaded
# glTF and baked mesh are deliberately not inputs to this generator.
from original_geometry import make_vehicle
pivots = {
    "chassis": np.zeros(3),
    "combat_module": np.array([0.,2.0,-.25]),
    "search_radar": np.array([0.,3.46,-1.80]),
    "tracking_radar": np.array([0.,2.89,1.63]),
}
for i,(z,x) in enumerate((z,x) for z in (-.36,.22) for x in (-.45,-.15,.15,.45)):
    pivots[f"missile_{i+1}"]=np.array([x,.60,z])
    pivots[f"plume_{i+1}"]=pivots[f"missile_{i+1}"].copy()
pivots["rear_cover"]=np.array([0.,3.33,-.62])
pivots["front_cover"]=np.array([0.,3.33,.48])
geometry=make_vehicle(pivots)

def lathe(profile, count=12):
    if PIXEL:count=min(count,8)
    verts=[]
    for y,r in profile:
        verts.extend([[math.cos(j*2*math.pi/count)*r,y,math.sin(j*2*math.pi/count)*r] for j in range(count)])
    faces=[]
    for k in range(len(profile)-1):
        for j in range(count):
            a=k*count+j;b=k*count+(j+1)%count;c=b+count;dd=a+count
            faces.extend([[a,b,c],[a,c,dd]])
    # Cap each end without zero-area triangles.
    verts.extend([[0,profile[0][0],0],[0,profile[-1][0],0]])
    for j in range(count):
        faces.extend([[len(verts)-2,(j+1)%count,j],
                      [len(verts)-1,(len(profile)-1)*count+j,(len(profile)-1)*count+(j+1)%count]])
    return np.array(verts),np.array(faces)

for i in range(1,9):
    g=f"missile_{i}"
    def add_shape(tile, v, f, name=g):
        geometry.append(dict(group=name,tile=tile,vertices=v+pivots[name],faces=f,original=0))
    # Distinct nose, collar and nozzle; restrained 12-sided game geometry.
    v,f=lathe([(0,.085),(.08,.108),(.22,.108),(2.28,.108),(2.38,.096)])
    add_shape(4,v,f)
    v,f=lathe([(2.38,.096),(2.43,.085),(2.67,.008)])
    add_shape(5,v,f)
    v,f=lathe([(0,.068),(.04,.086),(.12,.086)])
    add_shape(2,v,f)
    for y in (.38,1.84):
        v,f=lathe([(y,.110),(y+.026,.110)])
        add_shape(14 if y==1.84 else 5,v,f)
    for y,span,length in ((.08,.025,.38),(2.04,.025,.17)):
        for a in (math.pi/4,3*math.pi/4,5*math.pi/4,7*math.pi/4):
            v=np.array([[.092,y,-.012],[.108+span,y,-.012],[.108+span,y+length*.42,-.012],[.092,y+length,-.012],
                        [.092,y,.012],[.108+span,y,.012],[.108+span,y+length*.42,.012],[.092,y+length,.012]])
            f=np.array([[0,2,1],[0,3,2],[4,5,6],[4,6,7],[0,1,5],[0,5,4],[1,2,6],[1,6,5],[2,3,7],[2,7,6],[3,0,4],[3,4,7]])
            c,s=math.cos(a),math.sin(a);v=v@np.array([[c,0,-s],[0,1,0],[s,0,c]])
            add_shape(5,v,f)
    # Exhaust uses the mod particle sequences, not solid mesh cones.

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
parent = {g: ("combat_module" if g not in ("chassis","combat_module") else None) for g in groups}
for i in range(1,9):
    parent[f"plume_{i}"]=f"missile_{i}"
# A missile is inherited from the combat module until its presentation clip exits.
# Final integration must spawn the independent projectile at the release marker.
gltf = {
    "asset":{"version":"2.0","generator":"radaraddon original Tor game-art pipeline",
             "copyright":"Newly authored radaraddon game-art geometry; no imported source mesh"},
    "scene":0, "scenes":[{"nodes":[0,1]}], "nodes":[], "meshes":[],
    "materials":[], "textures":[{"source":0,"sampler":0}],
    "samplers":[{"magFilter":9728,"minFilter":9728,"wrapS":33071,"wrapT":33071}],
    "images":[{"uri":"tor_palette.png"}], "buffers":[], "bufferViews":[], "accessors":[], "animations":[],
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
    if g.startswith("plume_"):
        gltf["nodes"][-1]["scale"]=[0,0,0]
for g in groups:
    if parent[g]: gltf["nodes"][groups.index(parent[g])]["children"].append(groups.index(g))

bb = {"meta":{"format_version":"4.10","model_format":"free","box_uv":False},
      "name":"9K330 Tor - original pixel model","model_identifier":"tor_9k330_original",
      "resolution":{"width":256,"height":256},"elements":[],"outliner":[],"animations":[],
      "textures":[{"name":"tor_palette.png","id":"0","uuid":uid("texture"),"width":256,"height":256,
                   "uv_width":256,"uv_height":256,"source":"data:image/png;base64,"+base64.b64encode((OUT/"tor_palette.png").read_bytes()).decode()}]}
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
        "material":2 if group.startswith("plume_") else (1 if tile==7 else 0)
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

animation("radar_scan",8,[("search_radar","rotation",np.linspace(0,8,17),
                          [[0,1,0,a] for a in np.linspace(0,2*math.pi,17)])],True)
times=np.linspace(0,10,121)
angles=np.sin(times/10*2*math.pi)*math.radians(40)
animation("turret_traverse",10,[("combat_module","rotation",times,[[0,1,0,a] for a in angles])],True)
animation("tracking_elevation",6,[("tracking_radar","rotation",[0,1.5,3,4.5,6],
                                 [[1,0,0,a] for a in [0,-.17,0,.12,0]])],True)
# Authored cinematic motion only: the nose follows the tangent of a smooth arc.
# Shared samples also drive the world-space preview smoke emitter.
def ease(t):
    t=max(0.,min(1.,float(t)))
    return t*t*t*(t*(t*6-15)+10)
flight_times=np.linspace(0,4.2,505)
flight_positions=[];flight_angles=[];position=np.zeros(3);previous=np.zeros(3)
for t in flight_times:
    angle=math.radians(65)*ease((t-1.45)/1.85)
    speed=6*ease((t-.60)/.20)+12*ease((t-1.35)/2.05)
    velocity=np.array([0,math.cos(angle)*speed,math.sin(angle)*speed])
    if flight_positions:position=position+(previous+velocity)*.5/120
    flight_positions.append(position.copy().tolist());flight_angles.append(angle)
    previous=velocity
markers={}
for i in range(8):
    cover="rear_cover" if i<4 else "front_cover"
    sign=-1 if i<4 else 1
    ca=[];scales=[]
    for t in flight_times:
        opening=ease(t/.55) if t<2.7 else 1-ease((t-2.7)/.9)
        ca.append([1,0,0,sign*opening*math.radians(105)])
        ignition=ease((t-1.35)/.18)
        pulse=1+.065*math.sin(41*t)+.025*math.sin(73*t)
        scales.append([ignition*(1+.035*math.sin(37*t)),ignition*pulse,ignition*(1+.035*math.sin(37*t))])
    animation(f"launch_{i+1}",4.2,[
        (cover,"rotation",flight_times,ca),
        (f"missile_{i+1}","translation",flight_times,flight_positions),
        (f"missile_{i+1}","rotation",flight_times,[[1,0,0,a] for a in flight_angles]),
        (f"plume_{i+1}","scale",flight_times,scales)])
    markers[f"launch_{i+1}"]={"cover_open":.55,"ejection":.6,"projectile_handoff":1.35,
                            "ignition":1.35,"turn_start":1.45,"cover_close":2.7,
                            "cover":cover,"cell":i+1,
                            "note":"Authored game-art motion only. World-space smoke uses launch_fx.json."}
(OUT/"launch_fx.json").write_text(json.dumps({
    "version":1,"duration":4.2,"ignition":1.35,"turn_start":1.45,
    "smoke_interval":.025,"smoke_lifetime":6.7,
    "ejection_puff_time":.62,"sample_rate":120,
    "times":flight_times.tolist(),"positions":flight_positions,"angles":flight_angles,
    "space":"offset from each missile rest pivot, before parent transform",
    "particle_sequences":"particle_sequences.json",
    "particle_ids":["radaraddon:rocketmissiletrail_4","radaraddon:newsmoke_3","radaraddon:newsmoke_4"]
},separators=(",",":")),encoding="utf8")
from fx_assets import import_mod_particles
import_mod_particles(OUT)

# Inspection-only clip opens both large covers without firing any cell.
inspection_times=np.linspace(0,1,61)
animation("bay_inspection",1,[(cover,"rotation",inspection_times,
          [[1,0,0,sign*math.radians(105)*ease(float(t))] for t in inspection_times])
          for cover,sign in (("rear_cover",-1),("front_cover",1))])

gltf["buffers"]=[{"byteLength":len(blob),"uri":"tor_9k330.bin"}]
(OUT/"tor_9k330.bin").write_bytes(blob)
(OUT/"tor_9k330.gltf").write_text(json.dumps(gltf,separators=(",",":")),encoding="utf8")
(OUT/"tor_9k330.bbmodel").write_text(json.dumps(bb,separators=(",",":")),encoding="utf8")
(OUT/"animation_markers.json").write_text(json.dumps(markers,indent=2),encoding="utf8")
# Standalone GLB embeds the palette for DCC import.
gltf["buffers"][0].pop("uri")
while len(blob)%4:blob.append(0)
img=(OUT/"tor_palette.png").read_bytes()
gltf["bufferViews"].append({"buffer":0,"byteOffset":len(blob),"byteLength":len(img)})
blob.extend(img)
while len(blob)%4:blob.append(0)
gltf["images"]=[{"bufferView":len(gltf["bufferViews"])-1,"mimeType":"image/png"}]
gltf["buffers"][0]["byteLength"]=len(blob)
j=json.dumps(gltf,separators=(",",":")).encode()
while len(j)%4:j+=b" "
glb=struct.pack("<III",0x46546C67,2,12+8+len(j)+8+len(blob))+struct.pack("<II",len(j),0x4E4F534A)+j+struct.pack("<II",len(blob),0x004E4942)+blob
(OUT/"tor_9k330.glb").write_bytes(glb)
rest_vertices=np.concatenate([g["vertices"] for g in geometry if not g["group"].startswith("plume_")])
report={"imported_source_vertices":0,
        "output_triangles":sum(len(m["faces"]) for m in geometry),
        "parts":len(geometry),"animations":[a["name"] for a in gltf["animations"]],
        "dimensions":np.ptp(rest_vertices,axis=0).tolist(),"style":"original Minecraft-style low-poly geometry",
        "variant":"9K330 inspired game-art model; visual reference only, not an engineering replica",
        "sha256":{p.relative_to(OUT).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in OUT.rglob("*") if p.is_file() and p.name!="manifest.json"}}
(OUT/"manifest.json").write_text(json.dumps(report,indent=2),encoding="utf8")
print(json.dumps({k:v for k,v in report.items() if k!="sha256"},indent=2))
