"""NB-1 诺顿瞄准器方块模型检查：无闪烁（同平面、同朝向、互相重叠且露在外面的面）、无漏面（露在外面却被删掉的面 = 透缝）、
坐标/旋转合法、uv 在贴图内。

    python tools/ai/test_norden_model.py              # 当前模型：应 PASS
    python tools/ai/test_norden_model.py --rev 07cad38f   # R5 模型（八边形端面同平面，用户报"贴图闪烁"）：应 FAIL
    python tools/ai/test_norden_model.py --rev d4b8fe50   # R7 模型（顶面边缘被误删，用户报"顶层有条缝"）：应 FAIL

zfight 的判定与生成器共用 tools/ai/norden_model_kit.py；这里读的是提交进仓库的模型 JSON，不是生成器内存里的那份。
NOT_RUN：游戏内渲染（深度精度、光影包）。
"""
import json
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import norden_model_kit as kit  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
REL = 'src/main/resources/assets/radaraddon/models/block/norden_bombsight.json'


def load(rev):
    if rev:
        return json.loads(subprocess.run(['git', 'show', f'{rev}:{REL}'], cwd=ROOT, capture_output=True, text=True, check=True).stdout)
    return json.loads((ROOT / REL).read_text(encoding='utf-8'))


def flat_pair(model, rev):
    """A coplanar overlap is harmless only if both faces show the same pixels: same texture, same uv rect, and that rect
    of the texture is a single colour (checked on the PNG, not trusted from the generator)."""
    from PIL import Image
    cache = {}

    def uniform(tex, uv):
        key = (tex, tuple(uv))
        if key in cache:
            return cache[key]
        loc = model['textures'].get(tex[1:], '')
        ns, path = loc.split(':', 1) if ':' in loc else ('minecraft', loc)
        rel = f'src/main/resources/assets/{ns}/textures/{path}.png'
        try:
            if rev:
                import io
                data = subprocess.run(['git', 'show', f'{rev}:{rel}'], cwd=ROOT, capture_output=True, check=True).stdout
                im = Image.open(io.BytesIO(data)).convert('RGBA')
            else:
                im = Image.open(ROOT / rel).convert('RGBA')
        except Exception:
            cache[key] = False
            return False
        W, H = im.size
        x0, y0 = int(round(uv[0] * W / 16)), int(round(uv[1] * H / 16))
        x1, y1 = int(round(uv[2] * W / 16)), int(round(uv[3] * H / 16))
        px = {im.getpixel((x, y)) for x in range(min(x0, x1), max(x0, x1)) for y in range(min(y0, y1), max(y0, y1))}
        cache[key] = len(px) == 1
        return cache[key]

    def allow(fa, fb):
        return (fa.get('texture') == fb.get('texture') and fa.get('uv') == fb.get('uv') and fa.get('uv') is not None
                and uniform(fa['texture'], fa['uv']))
    return allow


def main():
    rev = sys.argv[sys.argv.index('--rev') + 1] if '--rev' in sys.argv else None
    m = load(rev)
    els = m['elements']
    checks = fails = 0

    def check(ok, name):
        nonlocal checks, fails
        checks += 1
        if not ok:
            fails += 1
            print('FAIL', name)

    bad = kit.check_ranges(els)
    check(not bad, f'ranges/rotations {bad}')
    fights = kit.zfight(els, allow=flat_pair(m, rev))
    check(not fights, f'z-fight pairs: {len(fights)} e.g. {fights[:3]}')
    gaps = kit.holes(els)  # R8: a culled face that is still partly exposed shows as a see-through gap
    check(not gaps, f'missing visible faces (gaps): {gaps}')
    uv_bad = [e['name'] for e in els for f in e['faces'].values() if any(v < 0 or v > 16 for v in f.get('uv', [0, 0, 16, 16]))]
    check(not uv_bad, f'uv outside 0..16: {uv_bad[:5]}')
    textures = m.get('textures', {})
    for e in els:
        for d, f in e['faces'].items():
            ref = f.get('texture', '')
            if not (ref.startswith('#') and ref[1:] in textures):
                check(False, f'{e["name"]}.{d} texture {ref} not in model textures')
                break
    for key, loc in (textures.items() if rev is None else ()):  # a past revision's textures are not in this tree
        ns, path = loc.split(':', 1)
        png = ROOT / f'src/main/resources/assets/{ns}/textures/{path}.png'
        check(png.exists(), f'texture {key} -> {png} exists')
    check(m.get('ambientocclusion') is False or rev is not None, 'ambient occlusion off (rotated parts)')
    faces = sum(len(e['faces']) for e in els)
    print(f'model {"@" + rev if rev else "(tree)"}: elements={len(els)} faces={faces} z-fight={len(fights)} gaps={len(gaps)}')
    print(f'{"PASS" if fails == 0 else "FAIL"} {checks - fails}/{checks}')
    return 0 if fails == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
