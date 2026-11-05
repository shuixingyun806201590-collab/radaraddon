"""Build contact sheets and a standalone editable asset ZIP after validation."""
from pathlib import Path
import hashlib, json, shutil, subprocess, sys, zipfile
from PIL import Image
import make_model as m

def main():
    m.setup();out=m.OUT;tex=Image.open(out/'sea_sparrow.png')
    hero=Path(sys.argv[1]) if len(sys.argv)>1 else Path('/tmp/sea-sparrow-reference/blender_hero.png')
    m.caption(Image.open(hero),'RIM-7 海麻雀 / 独立四联装','原创 MC 美术 · 四筒装弹 · 筒盖独立开合 · 实际 GLB 渲染').save(out/'preview.png')
    views=[('quad_loaded',[-1,.7,1.5],'四联装 / 关闭'),('quad_open',[-.1,1.5,2.6],'四联装 / 装弹开盖'),
           ('quad_empty',[-.35,1.25,2.2],'四联装 / 空筒'),('rim7',[-.16,.12,1],'RIM-7 / 展开中翼')]
    sheet=Image.new('RGB',(1600,1392),'#dce3e6')
    for i,(name,v,title) in enumerate(views):
        d=json.loads((out/(name+'.bbmodel')).read_text());p=m.shared.render(d,tex,v,(800,600))
        sheet.paste(m.caption(p,title,'原色纹理与实际几何'),(800*(i%2),696*(i//2)))
    sheet.save(out/'states.png')
    d=json.loads((out/'rim7.bbmodel').read_text());sheet=Image.new('RGB',(1500,996),'#dce3e6')
    for i,(grey,unlit,title) in enumerate([(False,False,'正常光照'),(False,True,'原色 / 无光照'),(True,False,'灰模 / 连续斜面')]):
        p=m.shared.render(d,tex,[-.25,.08,1],(500,900),grey=grey,unlit=unlit)
        sheet.paste(m.caption(p,title,'同一份 RIM-7 导出模型'),(i*500,0))
    sheet.save(out/'material_comparison.png')
    m.caption(tex.resize((1024,1024),Image.Resampling.NEAREST),'像素图集 / 256 × 256','主要表面约 16 px/格；不同尺寸部件独立分配 UV').save(out/'texture_sheet.png')
    frames='/tmp/sea-sparrow-frames/%04d.png'
    subprocess.run(['ffmpeg','-y','-v','error','-framerate','20','-i',frames,'-c:v','libx264','-crf','19','-pix_fmt','yuv420p','-movflags','+faststart',str(out/'release_demo.mp4')],check=True)
    subprocess.run(['ffmpeg','-y','-v','error','-framerate','20','-i',frames,'-vf','fps=12,scale=800:-1:flags=lanczos,split[a][b];[a]palettegen=max_colors=128[p];[b][p]paletteuse=dither=bayer:bayer_scale=4','-loop','0',str(out/'release_demo.gif')],check=True)
    (out/'preview_scene.blend1').unlink(missing_ok=True)
    report=json.loads((out/'validation.json').read_text())
    report['sha256']={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in out.iterdir() if p.suffix in ('.bbmodel','.glb','.png')}
    (out/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    dest=out/'sea_sparrow_quad.zip'
    with zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for p in sorted(out.rglob('*')):
            if p.is_file() and p!=dest and p.suffix not in ('.blend1','.zip'):z.write(p,p.relative_to(out))
    with zipfile.ZipFile(dest) as z:
        assert z.testzip() is None
        assert len([n for n in z.namelist() if n.endswith('.bbmodel')])==6
    print('ZIP verified:',dest.stat().st_size,'bytes:',dest)

if __name__=='__main__':main()
