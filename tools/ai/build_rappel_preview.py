"""RP-1 rappel anchor preview: a stand-in helicopter door with a lattice beam, the anchor under its end, the rope to the
ground and a figure on it, plus the stowed / deployed blocks. Builds on build_gantry_preview (its page and model loader).
Run: python tools/ai/build_rappel_preview.py <dir with three/three.min.js + three/OrbitControls.js> (writes rappel_preview.html
there; screenshots: node with playwright, see the scratch script in the RP-1 card)
"""
import sys, json
from pathlib import Path
sys.path.insert(0, "tools/ai")
import build_gantry_preview as g
S = Path(sys.argv[1])
models = {n: json.loads((g.RES / f"models/block/{n}.json").read_text()) for n in ("rappel_anchor", "rappel_anchor_stowed", "telescopic_boom")}
tex = {}
models["rappel_anchor_stowed"]=json.loads((g.RES / "models/block/rappel_anchor_stowed.json").read_text())
for m in models.values():
    for ref in m["textures"].values():
        tex.setdefault(ref, g.tex_uri(ref))
scene = r'''
// a stand-in helicopter cabin floor + door beam at y 12 (grey boxes), the anchor under the beam's end, rope to the ground
const hull=new THREE.MeshLambertMaterial({color:0x4b5240});
function box(x,y,z,w,h,d){const m=new THREE.Mesh(new THREE.BoxGeometry(w,h,d),hull);m.position.set(x,y,z);m.castShadow=m.receiveShadow=true;scene.add(m);}
box(-2.5,11.5,0.5,6,1,4);box(-2.5,15.5,0.5,6,1,4);box(-5,13.5,0.5,1,3,4);box(-2.5,13.5,-1.0,6,3,1);
for(let x=0;x<=1;x++){const b=put('telescopic_boom',x,14,0);b.children[0].rotation.z=Math.PI/2;}
put('rappel_anchor',1,13,0);
const rl=12.95;const rt=new THREE.TextureLoader().load(TEX['radaraddon:block/crane_cable']);rt.magFilter=rt.minFilter=THREE.NearestFilter;rt.wrapS=rt.wrapT=THREE.RepeatWrapping;
const rg=new THREE.BoxGeometry(0.09,rl,0.09);const uv=rg.attributes.uv;for(let i=0;i<uv.count;i++)uv.setY(i,uv.getY(i)*rl);
const rope=new THREE.Mesh(rg,new THREE.MeshLambertMaterial({map:rt}));rope.position.set(1.5,13-0.05-rl/2,0.5);rope.castShadow=true;scene.add(rope);
// a figure sliding down (1.8 tall), hands on the rope
const fig=new THREE.Mesh(new THREE.BoxGeometry(0.6,1.8,0.3),new THREE.MeshLambertMaterial({color:0x3a5a7a}));fig.position.set(1.5,6.5,0.85);fig.castShadow=true;scene.add(fig);
// showcase: stowed and deployed on their own
put('rappel_anchor_stowed',-4,1,5);put('rappel_anchor',-2,1,5);
for(let x=-5;x<=-1;x++){const b=put('telescopic_boom',x,2,5);b.children[0].rotation.z=Math.PI/2;}
function view(px,py,pz,tx,ty,tz){cam.position.set(px,py,pz);orbit.target.set(tx,ty,tz);orbit.update();}
window.setView=view;view(9,10,14,0,7,1);
function size(){const w=stage.clientWidth,h=stage.clientHeight;renderer.setSize(w,h);cam.aspect=w/h;cam.updateProjectionMatrix();}
size();addEventListener('resize',size);(function loop(){requestAnimationFrame(loop);orbit.update();renderer.render(scene,cam);})();
'''
page = g.PAGE
i = page.index("const S=Math.PI;")
j = page.index("</script></body></html>")
page = page[:i] + scene + page[j:]
three = S / "three"
lib = "<script>" + (three / "three.min.js").read_text() + "</script>\n<script>" + (three / "OrbitControls.js").read_text() + "</script>"
html = page.replace("__LIB__", lib).replace("__MODELJSON__", json.dumps(models)).replace("__TEXJSON__", json.dumps(tex))
out = S / "rappel_preview.html"; out.write_text(html)
print("ok")
