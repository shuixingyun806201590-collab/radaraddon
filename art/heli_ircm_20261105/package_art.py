"""Assemble previews and a self-contained editable pod package."""
import hashlib,json,subprocess,zipfile
from PIL import Image
import make_model as art

def main():
    art.setup();out=art.OUT;d=json.loads((out/'heli_ircm.bbmodel').read_text());tex=Image.open(out/'heli_ircm.png')
    art.caption(Image.open('/tmp/heli-ircm-hero.png'),'直升机红外对抗吊舱','紧凑舱身 · 双吊耳 · 独立转头 · 实际 GLB 渲染').save(out/'preview.png')
    sheet=Image.new('RGB',(1800,698),'#dce3e6')
    for i,(grey,unlit,title) in enumerate([(False,False,'普通光照'),(False,True,'原色贴图'),(True,False,'灰模')]):
        im=art.shared.render(d,tex,[-1,.3,-1.4],(600,600),grey=grey,unlit=unlit)
        sheet.paste(art.caption(im,title,'同一模型、相机与尺度'),(i*600,0))
    sheet.save(out/'material_comparison.png')
    frames='/tmp/heli-ircm-frames/%04d.png'
    subprocess.run(['ffmpeg','-y','-v','error','-framerate','15','-i',frames,'-c:v','libx264','-crf','19','-pix_fmt','yuv420p','-movflags','+faststart',str(out/'head_sweep.mp4')],check=True)
    subprocess.run(['ffmpeg','-y','-v','error','-framerate','15','-i',frames,'-vf','fps=12,scale=800:-1:flags=lanczos,split[a][b];[a]palettegen=max_colors=128[p];[b][p]paletteuse=dither=bayer:bayer_scale=4','-loop','0',str(out/'head_sweep.gif')],check=True)
    (out/'preview_scene.blend1').unlink(missing_ok=True)
    report=json.loads((out/'validation.json').read_text())
    report['sha256']={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in out.iterdir() if p.suffix in ('.bbmodel','.glb','.png','.mp4','.gif')}
    (out/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    dest=out/'heli_ircm_pod.zip'
    with zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for p in sorted(out.rglob('*')):
            if p.is_file() and p.suffix not in ('.zip','.blend1'):z.write(p,p.relative_to(out))
    with zipfile.ZipFile(dest) as z:
        assert z.testzip() is None
        assert len([n for n in z.namelist() if n.endswith('.bbmodel')])==2
        assert 'preview/vendor/LICENSE-three.txt' in z.namelist()
    print('PASS: editable ZIP',dest.stat().st_size,'bytes')

if __name__=='__main__':main()
