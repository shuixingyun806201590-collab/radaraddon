"""Assemble previews and a self-contained editable pod package."""
import hashlib,json,subprocess,zipfile
from PIL import Image
import make_model as art

def main():
    art.setup();out=art.OUT;d=json.loads((out/'heli_ircm.bbmodel').read_text());tex=Image.open(out/'heli_ircm.png')
    art.caption(Image.open('/tmp/heli-ircm-pair.png'),'两款直升机红外对抗吊舱','左：俄式侧向窗带型　/　右：下半球球头型　·　同尺度实际 GLB 渲染').save(out/'comparison.png')
    art.caption(Image.open('/tmp/heli-ircm-pair.png'),'两款直升机红外对抗吊舱','球头款保留原造型；侧向款上下封闭、环形光学窗').save(out/'preview.png')
    sheet=Image.new('RGB',(1800,698),'#dce3e6')
    for i,(grey,unlit,title) in enumerate([(False,False,'普通光照'),(False,True,'原色贴图'),(True,False,'灰模')]):
        im=art.shared.render(d,tex,[-1,.3,-1.4],(600,600),grey=grey,unlit=unlit)
        sheet.paste(art.caption(im,title,'同一模型、相机与尺度'),(i*600,0))
    sheet.save(out/'material_comparison.png')
    # A separate identical-material comparison for the new type.
    side=json.loads((out/'heli_ircm_lateral.bbmodel').read_text());side_tex=Image.open(out/'heli_ircm_lateral.png')
    for i,(grey,unlit,title) in enumerate([(False,False,'普通光照'),(False,True,'原色贴图'),(True,False,'灰模')]):
        im=art.shared.render(side,side_tex,[-1,.3,-1.4],(600,600),grey=grey,unlit=unlit)
        sheet.paste(art.caption(im,title,'侧向窗带型 / 同一相机与尺度'),(i*600,0))
    sheet.save(out/'lateral_material_comparison.png')
    coverage=Image.new('RGB',(1800,643),'#dce3e6')
    for i,name in enumerate(['coverage.png','lateral_coverage.png']):
        im=Image.open(out/name).resize((900,643),Image.Resampling.LANCZOS);coverage.paste(im,(i*900,0))
    art.caption(coverage,'覆盖范围示意','左：下半球　/　右：侧向一圈、上下盲区　·　仅游戏设计意图，未接逻辑').save(out/'coverage_comparison.png')
    for prefix,folder in [('', 'ball_'),('lateral_','lateral_')]:
        frames='/tmp/heli-ircm-'+folder+'frames/%04d.png'
        subprocess.run(['ffmpeg','-y','-v','error','-framerate','15','-i',frames,'-c:v','libx264','-crf','19','-pix_fmt','yuv420p','-movflags','+faststart',str(out/(prefix+'head_sweep.mp4'))],check=True)
        subprocess.run(['ffmpeg','-y','-v','error','-framerate','15','-i',frames,'-vf','fps=12,scale=800:-1:flags=lanczos,split[a][b];[a]palettegen=max_colors=128[p];[b][p]paletteuse=dither=bayer:bayer_scale=4','-loop','0',str(out/(prefix+'head_sweep.gif'))],check=True)
    for backup in out.glob('*.blend1'):backup.unlink()
    report=json.loads((out/'validation.json').read_text())
    report['sha256']={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in out.iterdir() if p.suffix in ('.bbmodel','.glb','.png','.mp4','.gif')}
    (out/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    dest=out/'heli_ircm_pod.zip'
    with zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for p in sorted(out.rglob('*')):
            if p.is_file() and p.suffix not in ('.zip','.blend1'):z.write(p,p.relative_to(out))
    with zipfile.ZipFile(dest) as z:
        assert z.testzip() is None
        assert len([n for n in z.namelist() if n.endswith('.bbmodel')])==4
        assert 'preview/vendor/LICENSE-three.txt' in z.namelist()
    print('PASS: editable ZIP',dest.stat().st_size,'bytes')

if __name__=='__main__':main()
