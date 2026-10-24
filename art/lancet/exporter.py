"""Exporter snapshot from the original T-72 art pipeline; Euler animation tracks."""
from pathlib import Path
import base64, json, struct, uuid, math
import numpy as np

def quaternion(e):
    x,y,z=np.array(e)/2;cx,cy,cz=np.cos([x,y,z]);sx,sy,sz=np.sin([x,y,z])
    return [sx*cy*cz+cx*sy*sz,cx*sy*cz-sx*cy*sz,cx*cy*sz+sx*sy*cz,cx*cy*cz-sx*sy*sz]

def export(root,name,geometry,pivots,parent,clips,atlas):
    OUT=Path(root)/name;OUT.mkdir(parents=True,exist_ok=True)
    atlas.save(OUT/'palette.png')
    PIXEL=True
    def uid(s):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon/wreck/'+name+'/'+s))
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
    floor=min((g["vertices"][:,1].min() for g in geometry if g["group"]=="chassis"),default=0)
    for g in geometry:
        g["vertices"][:,1]-=floor
    for p in pivots.values():
        p[1]-=floor

    groups = list(pivots)

    # Rigid parts and presentation clips remain separate for later game integration.
    gltf = {
        "asset":{"version":"2.0","generator":"radaraddon original Lancet game-art pipeline",
                 "copyright":"Newly authored radaraddon game-art geometry; no imported source mesh"},
        "scene":0, "scenes":[{"nodes":[i for i,g in enumerate(groups) if parent[g] is None]}], "nodes":[], "meshes":[],
        "materials":[], "textures":[{"source":0,"sampler":0}],
        "samplers":[{"magFilter":9728,"minFilter":9728,"wrapS":33071,"wrapT":33071}],
        "images":[{"uri":"palette.png"}], "buffers":[], "bufferViews":[], "accessors":[], "animations":[],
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
          "name":"Vehicle wreck - original pixel model","model_identifier":name,
          "resolution":{"width":256,"height":256},"elements":[],"outliner":[],"animations":[],
          "textures":[{"name":"palette.png","id":"0","uuid":uid("texture"),"width":256,"height":256,
                       "uv_width":256,"uv_height":256,"source":"data:image/png;base64,"+base64.b64encode((OUT/"palette.png").read_bytes()).decode()}]}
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
        if PIXEL and tile not in (8,13):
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
                out=accessor(np.array([quaternion(e) for e in values]),"VEC4")
                bv=np.degrees(values);bv[:,:2]*=-1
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


    for clip,duration,tracks in clips:animation(clip,duration,tracks)
    markers={"scope":"stylized wreck animation; not game damage logic"}
    gltf["buffers"]=[{"byteLength":len(blob),"uri":"model.bin"}]
    (OUT/"model.bin").write_bytes(blob)
    (OUT/"model.gltf").write_text(json.dumps(gltf,separators=(",",":")),encoding="utf8")
    (OUT/"model.bbmodel").write_text(json.dumps(bb,separators=(",",":")),encoding="utf8")
    (OUT/"animation_markers.json").write_text(json.dumps(markers,indent=2),encoding="utf8")
    # Standalone GLB embeds the palette for DCC import.
    gltf["buffers"][0].pop("uri")
    while len(blob)%4:blob.append(0)
    img=(OUT/"palette.png").read_bytes()
    gltf["bufferViews"].append({"buffer":0,"byteOffset":len(blob),"byteLength":len(img)})
    blob.extend(img)
    while len(blob)%4:blob.append(0)
    gltf["images"]=[{"bufferView":len(gltf["bufferViews"])-1,"mimeType":"image/png"}]
    gltf["buffers"][0]["byteLength"]=len(blob)
    j=json.dumps(gltf,separators=(",",":")).encode()
    while len(j)%4:j+=b" "
    glb=struct.pack("<III",0x46546C67,2,12+8+len(j)+8+len(blob))+struct.pack("<II",len(j),0x4E4F534A)+j+struct.pack("<II",len(blob),0x004E4942)+blob
    (OUT/"model.glb").write_bytes(glb)
    report={"name":name,"triangles":sum(len(g['faces']) for g in geometry),"meshes":len(geometry),"groups":len(groups),"animations":[c[0] for c in clips],"finite":all(np.isfinite(g['vertices']).all() for g in geometry)}
    (OUT/'manifest.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
    return report
