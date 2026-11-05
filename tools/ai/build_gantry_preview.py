"""Gantry crane 3D preview (PL-015 GAN-A): a page built from the mod's own block models and textures - a line of heavy
rail, the gantry base, a lattice gantry with a trolley hung under the girder carrying the boom head and hook, and the
new blocks on their own (trolley both ways up, base off / lit, rail). For checking the art; no game logic.
Run: python tools/ai/build_gantry_preview.py --three <dir with three.min.js + OrbitControls.js> --out <file.html>
     [--shot <png>]  (needs playwright: renders the page headless and saves a screenshot)
"""
from pathlib import Path
import argparse
import base64
import json

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
MODELS = ("crane_trolley", "crane_gantry_base", "crane_gantry_base_powered", "crane_rail", "telescopic_boom",
          "crane_boom_head", "crane_hook")

PAGE = r'''<!doctype html><html><head><meta charset="utf-8"><title>Gantry preview</title>
<style>html,body{margin:0;height:100%;background:#8fb4d6}#stage{width:100%;height:100%}</style></head>
<body><div id="stage"></div>
__LIB__
<script>
const MODELS=__MODELJSON__;const TEX=__TEXJSON__;
const stage=document.getElementById('stage');
const renderer=new THREE.WebGLRenderer({antialias:true,preserveDrawingBuffer:true});
renderer.setPixelRatio(1);renderer.shadowMap.enabled=true;stage.appendChild(renderer.domElement);
const scene=new THREE.Scene();scene.background=new THREE.Color(0x8fb4d6);
const cam=new THREE.PerspectiveCamera(40,1,0.1,300);
const orbit=new THREE.OrbitControls(cam,renderer.domElement);
scene.add(new THREE.HemisphereLight(0xe8eef5,0x4a4234,0.75));
const sun=new THREE.DirectionalLight(0xfff4e0,0.8);sun.position.set(10,22,14);sun.castShadow=true;
sun.shadow.mapSize.set(2048,2048);Object.assign(sun.shadow.camera,{left:-25,right:25,top:25,bottom:-25});scene.add(sun);
const loader=new THREE.TextureLoader();const T={};
for(const k in TEX){const t=loader.load(TEX[k]);t.magFilter=THREE.NearestFilter;t.minFilter=THREE.NearestFilter;T[k]=t;}
const MAT={};function mat(k){return MAT[k]||(MAT[k]=new THREE.MeshLambertMaterial({map:T[k],alphaTest:0.5,side:THREE.FrontSide}));}
const FACES={up:{axis:1,at:'to',uv:p=>[p[0],p[2]]},down:{axis:1,at:'from',uv:p=>[p[0],16-p[2]]},
 north:{axis:2,at:'from',uv:p=>[16-p[0],16-p[1]]},south:{axis:2,at:'to',uv:p=>[p[0],16-p[1]]},
 west:{axis:0,at:'from',uv:p=>[p[2],16-p[1]]},east:{axis:0,at:'to',uv:p=>[16-p[2],16-p[1]]}};
const NORMAL={up:[0,1,0],down:[0,-1,0],north:[0,0,-1],south:[0,0,1],west:[-1,0,0],east:[1,0,0]};
function buildModel(json){
  const g=new THREE.Group();
  for(const el of json.elements){for(const dir in el.faces){
    const f=el.faces[dir],F=FACES[dir];const tn=json.textures[f.texture.slice(1)];
    const ax=F.axis,o=[0,1,2].filter(a=>a!==ax);const fixed=el[F.at][ax];const pts=[];
    for(const a of [el.from[o[0]],el.to[o[0]]])for(const b of [el.from[o[1]],el.to[o[1]]]){const p=[0,0,0];p[ax]=fixed;p[o[0]]=a;p[o[1]]=b;pts.push(p);}
    const au=pts.map(F.uv);const fuv=f.uv||(()=>{const us=au.map(x=>x[0]),vs=au.map(x=>x[1]);return [Math.min(...us),Math.min(...vs),Math.max(...us),Math.max(...vs)];})();
    const us=au.map(x=>x[0]),vs=au.map(x=>x[1]);const u0=Math.min(...us),u1=Math.max(...us),v0=Math.min(...vs),v1=Math.max(...vs);
    // wind each face toward its outward normal (front faces only, as Minecraft culls back faces)
    const n=NORMAL[dir];let order=[0,1,3,0,3,2];
    const P=i=>pts[i];const c=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]];
    const sub=(a,b)=>[a[0]-b[0],a[1]-b[1],a[2]-b[2]];const nn=c(sub(P(1),P(0)),sub(P(3),P(0)));
    if(nn[0]*n[0]+nn[1]*n[1]+nn[2]*n[2]<0)order=[0,3,1,0,2,3];
    const pos=[],uv=[];
    for(const i of order){const p=pts[i];pos.push(p[0]/16-.5,p[1]/16-.5,p[2]/16-.5);
      const fu=(au[i][0]-u0)/((u1-u0)||1),fv=(au[i][1]-v0)/((v1-v0)||1);
      uv.push((fuv[0]+fu*(fuv[2]-fuv[0]))/16,1-(fuv[1]+fv*(fuv[3]-fuv[1]))/16);}
    const geo=new THREE.BufferGeometry();geo.setAttribute('position',new THREE.Float32BufferAttribute(pos,3));
    geo.setAttribute('uv',new THREE.Float32BufferAttribute(uv,2));geo.computeVertexNormals();
    const m=new THREE.Mesh(geo,mat(tn));m.castShadow=m.receiveShadow=true;g.add(m);}}
  return g;}
function put(name,x,y,z,ry,rx){const m=buildModel(MODELS[name]);const p=new THREE.Group();p.add(m);
  if(rx)m.rotation.x=rx;p.rotation.y=ry||0;p.position.set(x+.5,y+.5,z+.5);scene.add(p);return p;}
const gc=document.createElement('canvas');gc.width=gc.height=16;const cx=gc.getContext('2d');
for(let y=0;y<16;y++)for(let x=0;x<16;x++){const r=((x*7+y*13)%10)/10;cx.fillStyle=r<.3?'#5f8a3c':r<.7?'#6a9845':'#77a34d';cx.fillRect(x,y,1,1);}
const gt=new THREE.CanvasTexture(gc);gt.magFilter=THREE.NearestFilter;gt.wrapS=gt.wrapT=THREE.RepeatWrapping;gt.repeat.set(60,60);
const ground=new THREE.Mesh(new THREE.PlaneGeometry(60,60),new THREE.MeshLambertMaterial({map:gt}));
ground.rotation.x=-Math.PI/2;ground.receiveShadow=true;scene.add(ground);
const S=Math.PI;
// two rail lines along +z (travel south = +z: base faces south, y rotation 180 as the block state does)
for(let z=0;z<12;z++){put('crane_rail',0,0,z);put('crane_rail',8,0,z);}
put('crane_gantry_base',0,1,0,S);
// legs (lattice, vertical) at z 1, x 0 and 8; girder along x at y 6
for(let y=1;y<=5;y++){put('telescopic_boom',0,y,1,0,0);put('telescopic_boom',8,y,1,0,0);}
for(let x=0;x<=8;x++){const g=put('telescopic_boom',x,6,1,0,0);g.children[0].rotation.z=Math.PI/2;}
// trolley hung under the girder at x 4 (x 180, as vertical_direction=up), boom head and hook below it
put('crane_trolley',4,5,1,S,S);put('crane_boom_head',4,4,1);put('crane_hook',4,3,1);
// showcase on the side
put('crane_trolley',-4,0,2);put('crane_gantry_base',-4,0,5,S);put('crane_gantry_base_powered',-4,0,7,S);put('crane_rail',-4,0,9);
put('crane_trolley',-6,0,2,S/2);
function view(px,py,pz,tx,ty,tz){cam.position.set(px,py,pz);orbit.target.set(tx,ty,tz);orbit.update();}
window.setView=view;view(-9,9,16,3,3,4);
function size(){const w=stage.clientWidth,h=stage.clientHeight;renderer.setSize(w,h);cam.aspect=w/h;cam.updateProjectionMatrix();}
size();addEventListener('resize',size);(function loop(){requestAnimationFrame(loop);orbit.update();renderer.render(scene,cam);})();
</script></body></html>'''


def tex_uri(ref):
    """A texture reference to a data URI: the mod's own PNGs; Minecraft / Create ones (not in the repo) as a flat stand-in."""
    if ref.startswith("radaraddon:block/"):
        p = RES / "textures/block" / (ref.split("/", 1)[1] + ".png")
        return "data:image/png;base64," + base64.b64encode(p.read_bytes()).decode()
    from PIL import Image
    import io
    colour = {"minecraft:block/redstone_lamp": (110, 60, 40, 255), "minecraft:block/redstone_lamp_on": (250, 200, 120, 255)}
    im = Image.new("RGBA", (16, 16), colour.get(ref, (120, 120, 120, 255)))
    buf = io.BytesIO()
    im.save(buf, "PNG")
    return "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--three", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--shot")
    a = ap.parse_args()
    models = {n: json.loads((RES / f"models/block/{n}.json").read_text(encoding="utf-8")) for n in MODELS}
    tex = {}
    for m in models.values():
        for ref in m["textures"].values():
            tex.setdefault(ref, tex_uri(ref))
    three = Path(a.three)
    lib = ("<script>" + (three / "three.min.js").read_text(encoding="utf-8") + "</script>\n<script>"
           + (three / "OrbitControls.js").read_text(encoding="utf-8") + "</script>")
    html = PAGE.replace("__LIB__", lib).replace("__MODELJSON__", json.dumps(models)).replace("__TEXJSON__", json.dumps(tex))
    Path(a.out).write_text(html, encoding="utf-8")
    if a.shot:
        from playwright.sync_api import sync_playwright
        with sync_playwright() as p:
            b = p.chromium.launch(args=["--use-gl=swiftshader", "--enable-unsafe-swiftshader"])
            pg = b.new_page(viewport={"width": 1280, "height": 800})
            pg.goto(Path(a.out).resolve().as_uri())
            pg.wait_for_timeout(1500)
            shot = Path(a.shot)
            pg.screenshot(path=str(shot))
            pg.evaluate("setView(1.5,3.2,-1.8,4,3.6,1)")
            pg.wait_for_timeout(500)
            pg.screenshot(path=str(shot.with_name(shot.stem + "_trolley" + shot.suffix)))
            pg.evaluate("setView(-1.2,2.4,10.5,-4,0.6,5.5)")
            pg.wait_for_timeout(500)
            pg.screenshot(path=str(shot.with_name(shot.stem + "_blocks" + shot.suffix)))
            b.close()
    print("written", a.out)


if __name__ == "__main__":
    main()
