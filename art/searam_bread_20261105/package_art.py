"""Package actual rendered assets, editable models and the local viewer."""
import hashlib, json, subprocess, zipfile
from pathlib import Path
from PIL import Image
import make_model as art

def main():
    out=art.OUT
    art.caption(Image.open('/tmp/searam-hero.png'),'海拉姆 / 面包近防炮改装','本会话样稿 · 十一联装 · 原底座与雷达保留 · GLB 实模渲染').save(out/'preview.png')
    materials=Image.new('RGB',(1800,650),'#dce3e6')
    for i,(name,title) in enumerate([('interactive_preview.png','普通光照'),('unlit_preview.png','原色贴图'),('grey_preview.png','灰模')]):
        im=Image.open(out/name).crop((100,90,1300,875));im.thumbnail((600,530))
        tile=Image.new('RGB',(600,552),'#dce3e6');tile.paste(im,((600-im.width)//2,(552-im.height)//2))
        materials.paste(art.caption(tile,title,'浏览器实际加载同一 GLB'),(i*600,0))
    materials.save(out/'material_comparison.png')
    frames='/tmp/searam-frames/%04d.png'
    subprocess.run(['ffmpeg','-y','-v','error','-framerate','15','-i',frames,'-c:v','libx264','-crf','19','-pix_fmt','yuv420p','-movflags','+faststart',str(out/'tracking_demo.mp4')],check=True)
    subprocess.run(['ffmpeg','-y','-v','error','-framerate','15','-i',frames,'-vf','fps=12,scale=800:-1:flags=lanczos,split[a][b];[a]palettegen=max_colors=128[p];[b][p]paletteuse=dither=bayer:bayer_scale=4','-loop','0',str(out/'tracking_demo.gif')],check=True)
    (out/'preview_scene.blend1').unlink(missing_ok=True)
    report=json.loads((out/'validation.json').read_text())
    report['asset_sha256']={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in out.iterdir() if p.suffix in ('.bbmodel','.glb','.png','.mp4','.gif')}
    (out/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    dest=out/'searam_bread_study.zip'
    with zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for p in sorted(out.rglob('*')):
            if p.is_file() and p.suffix not in ('.zip','.blend1'):z.write(p,p.relative_to(out))
    with zipfile.ZipFile(dest) as z:
        assert z.testzip() is None
        assert len([n for n in z.namelist() if n.endswith('.bbmodel')])==3
        assert 'preview/vendor/LICENSE-three.txt' in z.namelist()
    print('PASS: complete editable ZIP:',dest.stat().st_size,'bytes')

if __name__=='__main__':main()
