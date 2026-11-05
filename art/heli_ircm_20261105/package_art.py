"""Assemble previews and a self-contained editable pod package."""
import hashlib,io,json,subprocess,zipfile
from PIL import Image
import make_model as art

def main():
    art.setup();out=art.OUT;d=json.loads((out/'heli_ircm.bbmodel').read_text());tex=Image.open(out/'heli_ircm.png')
    art.caption(Image.open('/tmp/heli-ircm-pair.png'),'两款直升机红外对抗吊舱','左：俄式翼尖长舱　/　右：方舱球头吊舱　·　同尺度实际 GLB 渲染').save(out/'comparison.png')
    art.caption(Image.open('/tmp/heli-ircm-pair.png'),'两款直升机红外对抗吊舱','长舱安装在两侧翼尖；第一款方正主舱、保留原球头').save(out/'preview.png')
    sheet=Image.new('RGB',(1800,698),'#dce3e6')
    for i,(grey,unlit,title) in enumerate([(False,False,'普通光照'),(False,True,'原色贴图'),(True,False,'灰模')]):
        im=art.shared.render(d,tex,[-1,.3,-1.4],(600,600),grey=grey,unlit=unlit)
        sheet.paste(art.caption(im,title,'同一模型、相机与尺度'),(i*600,0))
    sheet.save(out/'material_comparison.png')
    # A separate identical-material comparison for the new type.
    side=json.loads((out/'heli_ircm_lateral.bbmodel').read_text());side_tex=Image.open(out/'heli_ircm_lateral.png')
    for i,(grey,unlit,title) in enumerate([(False,False,'普通光照'),(False,True,'原色贴图'),(True,False,'灰模')]):
        im=art.shared.render(side,side_tex,[-1,.3,-1.4],(600,600),grey=grey,unlit=unlit)
        sheet.paste(art.caption(im,title,'翼尖长舱型 / 同一相机与尺度'),(i*600,0))
    sheet.save(out/'lateral_material_comparison.png')
    coverage=Image.new('RGB',(1800,643),'#dce3e6')
    for i,name in enumerate(['coverage.png','lateral_coverage.png']):
        im=Image.open(out/name).resize((900,643),Image.Resampling.LANCZOS);coverage.paste(im,(i*900,0))
    art.caption(coverage,'覆盖范围示意','左：下半球　/　右：单舱朝外侧、上下盲区　·　仅游戏设计意图，未接逻辑').save(out/'coverage_comparison.png')
    for filename,folder in [('head_sweep','ball_'),('lateral_orbit','lateral_')]:
        frames='/tmp/heli-ircm-'+folder+'frames/%04d.png'
        subprocess.run(['ffmpeg','-y','-v','error','-framerate','15','-i',frames,'-c:v','libx264','-crf','19','-pix_fmt','yuv420p','-movflags','+faststart',str(out/(filename+'.mp4'))],check=True)
        subprocess.run(['ffmpeg','-y','-v','error','-framerate','15','-i',frames,'-vf','fps=12,scale=800:-1:flags=lanczos,split[a][b];[a]palettegen=max_colors=128[p];[b][p]paletteuse=dither=bayer:bayer_scale=4','-loop','0',str(out/(filename+'.gif'))],check=True)
    for backup in out.glob('*.blend1'):backup.unlink()
    for stale in ['lateral_head_sweep.mp4','lateral_head_sweep.gif','lateral_head_turned.png','preview_scene.blend']:(out/stale).unlink(missing_ok=True)
    old=json.loads(subprocess.check_output(['git','show','5e3f343d:docs/ai/assets/heli_ircm_20261105/heli_ircm.bbmodel'],cwd=art.ROOT))
    oldtex=Image.open(io.BytesIO(subprocess.check_output(['git','show','5e3f343d:docs/ai/assets/heli_ircm_20261105/heli_ircm.png'],cwd=art.ROOT)))
    import numpy as np
    bounds=np.array([[x,y,z] for x in [-.34,.34] for y in [-.34,.80] for z in [-1.02,1.02]])*16
    before_after=Image.new('RGB',(1800,848),'#dce3e6')
    for i,(model,texture,title) in enumerate([(old,oldtex,'修改前 / 原主舱'),(d,tex,'修改后 / 方正主舱、保留球头')]):
        before_after.paste(art.caption(art.shared.render(model,texture,[-1,.3,-1.4],(900,750),bounds=bounds),title,'同一相机与尺度'),(i*900,0))
    before_after.save(out/'shape_before_after.png')
    report=json.loads((out/'validation.json').read_text())
    report['sha256']={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in out.iterdir() if p.suffix in ('.bbmodel','.glb','.png','.mp4','.gif')}
    (out/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    dest=out/'heli_ircm_pod.zip'
    with zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for p in sorted(out.rglob('*')):
            if p.is_file() and p.suffix not in ('.zip','.blend1'):z.write(p,p.relative_to(out))
    with zipfile.ZipFile(dest) as z:
        assert z.testzip() is None
        assert len([n for n in z.namelist() if n.endswith('.bbmodel')])==6
        assert 'preview/vendor/LICENSE-three.txt' in z.namelist()
    print('PASS: editable ZIP',dest.stat().st_size,'bytes')

if __name__=='__main__':main()
