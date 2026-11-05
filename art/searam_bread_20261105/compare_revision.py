"""Render the exact previous commit and current model with one fixed camera."""
import base64, io, json, subprocess
import numpy as np
from PIL import Image
import make_model as art

def main():
    art.setup();relative='docs/ai/assets/searam_bread_20261105/searam_bread.bbmodel'
    previous=json.loads(subprocess.check_output(['git','show','7aa2f39b:'+relative],cwd=art.ROOT))
    current=json.loads((art.ROOT/relative).read_text())
    bounds=np.array([[x,y,z] for x in [-19,19] for y in [0,59] for z in [-44,18]])
    sheet=Image.new('RGB',(1800,1098),'#dce3e6')
    for i,(d,title,subtitle) in enumerate([
        (previous,'调整前','舱壳宽 1.60 / 高 1.10 / 长 1.83 格'),
        (current,'调整后','舱壳宽 1.36 / 高 0.92 / 长 1.43 格')]):
        tex=Image.open(io.BytesIO(base64.b64decode(d['textures'][0]['source'].split(',')[1])))
        im=art.shared.render(d,tex,[-1,.5,-1.6],(900,1000),bounds=bounds)
        sheet.paste(art.caption(im,title,subtitle+' · 同一相机与尺度'),(900*i,0))
    sheet.save(art.OUT/'revision_compare.png')
    print('Rendered same-camera same-scale R1 / R2 comparison')

if __name__=='__main__':main()
