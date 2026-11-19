"""A three.js page of Minecraft block models for looking at art side by side - ours, CBC's, the ported Bread models -
with what the gantry preview leaves out: element rotation (Bread's and our 45 degree bevels, levers) and face UV
rotation. Parents are followed and #texture keys resolved; textures embedded. For art checks only, not a Minecraft
render (no AO, no shading model of its own): the game is still the last word (docs/ai/reference/munition-modeling.md).
Use: build(out_html, assets_roots, spec, three_dir) or
     python tools/ai/model_study_page.py OUT.html SPEC.json THREE_DIR ASSETS_ROOT [ASSETS_ROOT ...]
assets roots hold <namespace>/models and <namespace>/textures (an extracted jar's assets/, src/main/resources/assets).
spec: [{"model": "ns:block/name", "at": [x, y, z], "q": [[..], [..], [..]] (images of model x, y, z; optional)}]
The page exposes setView(px, py, pz, tx, ty, tz) for screenshots.
"""
import base64
import json
import sys
from pathlib import Path


def _find(roots, ns, kind, rel):
    for r in roots:
        f = Path(r) / ns / kind / rel
        if f.exists():
            return f
    return None


def load(ref, roots):
    """Elements and embedded textures of model ref, parents followed."""
    def read(r):
        ns, p = r.split(":") if ":" in r else ("minecraft", r)
        f = _find(roots, ns, "models", p + ".json")
        if f is None:
            raise FileNotFoundError(f"model {r} in none of {roots}")
        return json.loads(f.read_text(encoding="utf-8"))
    m = read(ref)
    tex = dict(m.get("textures", {}))
    while "elements" not in m and m.get("parent"):
        pm = read(m["parent"])
        tex = {**pm.get("textures", {}), **tex}
        m = {**pm, "textures": tex}
    data = {}
    for k in tex:
        v = tex[k]
        while v.startswith("#"):
            v = tex.get(v[1:], "")
        ns, p = v.split(":") if ":" in v else ("minecraft", v)
        f = _find(roots, ns, "textures", p + ".png")
        if f is not None:
            data[k] = "data:image/png;base64," + base64.b64encode(f.read_bytes()).decode()
    return {"elements": m.get("elements", []), "tex": data}


PAGE = r"""<!doctype html><html><head><meta charset=utf-8><title>Model study</title><style>body{margin:0;background:#cfd8dc}</style></head><body>
<script>__THREE__</script><script>__ORBIT__</script><script>
const R=new THREE.WebGLRenderer({antialias:true});R.setSize(innerWidth,innerHeight);R.shadowMap.enabled=true;document.body.appendChild(R.domElement);
const scene=new THREE.Scene();scene.background=new THREE.Color(0xd5dde1);
const cam=new THREE.PerspectiveCamera(35,innerWidth/innerHeight,0.05,200);const orbit=new THREE.OrbitControls(cam,R.domElement);
scene.add(new THREE.HemisphereLight(0xffffff,0x8a9096,0.75));const sun=new THREE.DirectionalLight(0xffffff,0.55);sun.position.set(-4,9,6);sun.castShadow=true;scene.add(sun);
const g=new THREE.Mesh(new THREE.PlaneGeometry(80,80),new THREE.MeshLambertMaterial({color:0xb9c2c6}));g.rotation.x=-Math.PI/2;g.receiveShadow=true;scene.add(g);
const grid=new THREE.GridHelper(40,40,0x9aa4a8,0xa9b2b6);grid.position.y=0.001;scene.add(grid);
const L=new THREE.TextureLoader();const cache={};
function mat(uri){if(!uri)return new THREE.MeshLambertMaterial({color:0xff00ff});if(!cache[uri]){const t=L.load(uri);t.magFilter=t.minFilter=THREE.NearestFilter;
 cache[uri]=new THREE.MeshLambertMaterial({map:t,transparent:true,alphaTest:0.5});}return cache[uri];}
// Minecraft's own face UV (FaceBakery) for faces without uv
const F={north:{ax:2,at:'from',n:[0,0,-1],uv:p=>[16-p[0],16-p[1]]},south:{ax:2,at:'to',n:[0,0,1],uv:p=>[p[0],16-p[1]]},
 east:{ax:0,at:'to',n:[1,0,0],uv:p=>[16-p[2],16-p[1]]},west:{ax:0,at:'from',n:[-1,0,0],uv:p=>[p[2],16-p[1]]},
 up:{ax:1,at:'to',n:[0,1,0],uv:p=>[p[0],p[2]]},down:{ax:1,at:'from',n:[0,-1,0],uv:p=>[p[0],16-p[2]]}};
// element rotation about origin, right-handed about +axis (as Minecraft's BlockElementRotation), rescale optional
function rot(p,r){if(!r||!r.angle)return p;const a=r.angle*Math.PI/180,o=r.origin,ax={x:0,y:1,z:2}[r.axis];const q=[p[0]-o[0],p[1]-o[1],p[2]-o[2]];
 const i=(ax+1)%3,j=(ax+2)%3,c=Math.cos(a),s=Math.sin(a);const sc=r.rescale?1/Math.cos(Math.abs(a)):1;
 const qi=q[i]*c-q[j]*s,qj=q[i]*s+q[j]*c;q[i]=qi*sc;q[j]=qj*sc;return [q[0]+o[0],q[1]+o[1],q[2]+o[2]];}
function build(M){const grp=new THREE.Group();for(const el of M.elements){for(const d in el.faces){const f=el.faces[d],D=F[d];const o=[0,1,2].filter(a=>a!==D.ax);const pts=[];
 for(const a of [el.from[o[0]],el.to[o[0]]])for(const b of [el.from[o[1]],el.to[o[1]]]){const p=[0,0,0];p[D.ax]=el[D.at][D.ax];p[o[0]]=a;p[o[1]]=b;pts.push(p);}
 const au=pts.map(D.uv);const us=au.map(x=>x[0]),vs=au.map(x=>x[1]);const u0=Math.min(...us),u1=Math.max(...us),v0=Math.min(...vs),v1=Math.max(...vs);const fuv=f.uv||[u0,v0,u1,v1];
 const sub=(a,b)=>[a[0]-b[0],a[1]-b[1],a[2]-b[2]],cr=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]];const nn=cr(sub(pts[1],pts[0]),sub(pts[3],pts[0]));
 let order=[0,1,3,0,3,2];if(nn[0]*D.n[0]+nn[1]*D.n[1]+nn[2]*D.n[2]<0)order=[0,3,1,0,2,3];const pos=[],uv=[];const turns=(f.rotation||0)/90;
 for(const k of order){const p=rot(pts[k],el.rotation);pos.push(p[0]/16-.5,p[1]/16-.5,p[2]/16-.5);let fu=(au[k][0]-u0)/((u1-u0)||1),fv=(au[k][1]-v0)/((v1-v0)||1);
  for(let t=0;t<turns;t++){const nu=fv,nv=1-fu;fu=nu;fv=nv;}uv.push((fuv[0]+fu*(fuv[2]-fuv[0]))/16,1-(fuv[1]+fv*(fuv[3]-fuv[1]))/16);}
 const geo=new THREE.BufferGeometry();geo.setAttribute('position',new THREE.Float32BufferAttribute(pos,3));geo.setAttribute('uv',new THREE.Float32BufferAttribute(uv,2));geo.computeVertexNormals();
 const m=new THREE.Mesh(geo,mat(M.tex[f.texture.replace('#','')]));m.castShadow=m.receiveShadow=true;grp.add(m);}}return grp;}
const MODELS=__MODELS__;
for(const M of MODELS){const inner=build(M);const p=new THREE.Group();p.add(inner);
 if(M.q){const b=M.q;inner.quaternion.setFromRotationMatrix(new THREE.Matrix4().makeBasis(new THREE.Vector3(...b[0]),new THREE.Vector3(...b[1]),new THREE.Vector3(...b[2])));}
 p.position.set(M.at[0]+.5,M.at[1]+.5,M.at[2]+.5);scene.add(p);}
window.setView=(px,py,pz,tx,ty,tz)=>{cam.position.set(px,py,pz);orbit.target.set(tx,ty,tz);orbit.update();};setView(-3,3,6,2,0.6,0.5);
(function loop(){R.render(scene,cam);requestAnimationFrame(loop);})();
</script></body></html>"""


def build(out, roots, spec, three_dir):
    models = [dict(s, **load(s["model"], roots)) for s in spec]
    three = Path(three_dir)
    html = (PAGE.replace("__THREE__", (three / "three.min.js").read_text(encoding="utf-8"))
            .replace("__ORBIT__", (three / "OrbitControls.js").read_text(encoding="utf-8"))
            .replace("__MODELS__", json.dumps(models)))
    Path(out).write_text(html, encoding="utf-8")
    return out


if __name__ == "__main__":
    o, sp, th, *rs = sys.argv[1:]
    print("written", build(o, rs, json.loads(Path(sp).read_text(encoding="utf-8")), th))
