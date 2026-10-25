"""Read generated ModelPart geometry for a source-level size audit (not a JVM bake)."""
import re, itertools, math
import numpy as np

def numbers(s):
    return [float(n.rstrip('fFdD')) for n in s.split(',')]

def rotation(x,y,z):
    cx,sx,cy,sy,cz,sz=math.cos(x),math.sin(x),math.cos(y),math.sin(y),math.cos(z),math.sin(z)
    return np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]]) @ np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]]) @ np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])

def read_geometry(path):
    source=path.read_text(encoding='utf8')
    parts={'partdefinition':np.eye(4)}; boxes=[]
    for match in re.finditer(r'(?:PartDefinition\s+(\w+)\s*=\s*)?(\w+)\s*\.addOrReplaceChild\(\s*"[^"]+",\s*(.*?),\s*PartPose\.(offsetAndRotation|offset)\(([^;]+?)\)\);',source,re.S):
        name,parent,builder,posekind,pose=match.groups()
        vals=numbers(pose);matrix=np.eye(4);matrix[:3,3]=vals[:3]
        if posekind=='offsetAndRotation':matrix[:3,:3]=rotation(*vals[3:])
        assert parent in parts,(path,name,parent)
        matrix=parts[parent]@matrix
        if name: parts[name]=matrix
        for box in re.finditer(r'\.addBox\(([-\d.fF,\s]+),\s*new CubeDeformation\(([-\d.fF]+)\)\)',builder):
            vals=numbers(box[1]);assert len(vals)==6,(path,vals)
            deformation=float(box[2].rstrip('fF'));lo=np.array(vals[:3])-deformation;hi=np.array(vals[:3])+vals[3:]+deformation
            points=np.array(list(itertools.product(*zip(lo,hi))))
            points=points@matrix[:3,:3].T+matrix[:3,3]
            boxes.append({'vertices':points,'solid':min(vals[3:])>.05,'part':name})
    expected=source.count('.addBox(')
    assert len(boxes)==expected and boxes,(path,len(boxes),expected)
    allpoints=np.vstack([b['vertices']for b in boxes]);axis=int(np.argmax(np.ptp(allpoints,axis=0)))
    length=np.ptp(allpoints,axis=0)[axis]
    core=[b for b in boxes if b['solid'] and np.ptp(b['vertices'],axis=0)[axis]>.3*length]
    assert core,path
    cp=np.vstack([b['vertices']for b in core])
    return boxes,axis,allpoints,cp
