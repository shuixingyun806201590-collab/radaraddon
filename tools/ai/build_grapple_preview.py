"""GRP-1 grapple cannon art preview (for the user before the art is final, card section 3.2): a page built from the
generated models and textures - the cannon assembled lying along +x (winch breech + three narrow barrels on a grey
stand standing in for CBC's cannon mount), a hook in flight off the muzzle on its rope, a hook standing on its own, and
the breech at pull levels 0..3. For checking the art only; no game logic.
Run: python tools/ai/gen_grapple_art.py --preview-only --out <dir>
     python tools/ai/build_grapple_preview.py --art <dir> --three <dir with three.min.js + OrbitControls.js> --out <html> [--shot <png>]
"""
from pathlib import Path
import argparse
import base64
import json
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_gantry_preview import PAGE as GANTRY_PAGE  # noqa: E402

MODELS = ("grapple_barrel", "grapple_hook", "grapple_breech_p0", "grapple_breech_p1", "grapple_breech_p2", "grapple_breech_p3")

# the gantry page's renderer, a different scene
SCENE = r'''
const ROT_X=-Math.PI/2;
function view(px,py,pz,tx,ty,tz){cam.position.set(px,py,pz);orbit.target.set(tx,ty,tz);orbit.update();}
function lay(name,x,y,z){const p=put(name,x,y,z,0,0);p.children[0].rotation.z=ROT_X;return p;}
// deck under it all
const deck=new THREE.Mesh(new THREE.BoxGeometry(18,0.2,12),new THREE.MeshLambertMaterial({color:0x6f6a60}));deck.position.set(3,-0.1,0);deck.receiveShadow=true;scene.add(deck);
// stand-in mount (CBC's cannon mount is not ours to draw here)
const mount=new THREE.Mesh(new THREE.BoxGeometry(1.2,1,1.2),new THREE.MeshLambertMaterial({color:0x8a8f93}));mount.position.set(1.5,0.5,0.5);mount.castShadow=true;scene.add(mount);
lay('grapple_breech_p1',0,1,0);for(let i=1;i<=3;i++)lay('grapple_barrel',i,1,0);
// hook in flight 5 blocks off the muzzle, rope from the muzzle to its eye
lay('grapple_hook',8.6,1,0);
const ropeTex=loader.load(ROPE);ropeTex.magFilter=ropeTex.minFilter=THREE.NearestFilter;ropeTex.wrapS=THREE.RepeatWrapping;ropeTex.repeat.set(16,1);
const rope=new THREE.Mesh(new THREE.BoxGeometry(4.65,0.09,0.09),new THREE.MeshLambertMaterial({map:ropeTex}));rope.position.set(4+4.65/2,1.5,0.5);rope.castShadow=true;scene.add(rope);
// a hook standing, and the breech at pull levels 0..3
put('grapple_hook',6,0,4,0,0);
for(let p=0;p<4;p++)put('grapple_breech_p'+p,3.5-1.6*p,0,-4,0,0);   // level 0..3 left to right seen from the front
'''


def tex_uri(art, ref):
    key = ref.split(":", 1)[1]
    p = Path(art) / "textures" / (key + ".png")
    return "data:image/png;base64," + base64.b64encode(p.read_bytes()).decode()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--art", required=True)
    ap.add_argument("--three", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--shot")
    a = ap.parse_args()
    models = {n: json.loads((Path(a.art) / f"models/block/{n}.json").read_text(encoding="utf-8")) for n in MODELS}
    tex = {}
    for m in models.values():
        for ref in m["textures"].values():
            tex.setdefault(ref, tex_uri(a.art, ref))
    three = Path(a.three)
    lib = ("<script>" + (three / "three.min.js").read_text(encoding="utf-8") + "</script>\n<script>"
           + (three / "OrbitControls.js").read_text(encoding="utf-8") + "</script>")
    page = GANTRY_PAGE
    start = page.index("// two rail lines")
    end = page.index("window.setView=view")
    page = page[:start] + SCENE + "\n" + page[end:]
    page = page.replace("<title>Gantry preview</title>", "<title>Grapple cannon preview</title>")
    page = page.replace("const MODELS=__MODELJSON__;", "const ROPE=" + json.dumps(tex_uri(a.art, "radaraddon:entity/grapple_rope")) + ";const MODELS=__MODELJSON__;")
    html = page.replace("__LIB__", lib).replace("__MODELJSON__", json.dumps(models)).replace("__TEXJSON__", json.dumps(tex))
    Path(a.out).write_text(html, encoding="utf-8")
    if a.shot:
        from playwright.sync_api import sync_playwright
        shot = Path(a.shot)
        views = (("all", "setView(-3.5,5.5,9.5,3.5,1,0.5)"), ("breech", "setView(-0.6,2.6,3.2,0.6,1.4,0.6)"),
                 ("hook", "setView(9.8,2.3,2.4,9.2,1.4,0.5)"), ("levels", "setView(2,2.4,-7.5,1.5,0.5,-3.5)"))
        with sync_playwright() as p:
            b = p.chromium.launch(args=["--use-gl=swiftshader", "--enable-unsafe-swiftshader"])
            pg = b.new_page(viewport={"width": 1100, "height": 700})
            pg.goto(Path(a.out).resolve().as_uri())
            pg.wait_for_timeout(1500)
            for name, js in views:
                pg.evaluate(js)
                pg.wait_for_timeout(500)
                pg.screenshot(path=str(shot.with_name(f"{shot.stem}_{name}{shot.suffix}")))
            b.close()
    print("written", a.out)


if __name__ == "__main__":
    main()
