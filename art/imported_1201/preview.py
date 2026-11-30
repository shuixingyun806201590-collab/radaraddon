"""Offline preview of the exact exported model UVs and original mod rack."""
from pathlib import Path
import importlib.util
import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('air_preview',HERE.parent/'air_rounds/preview.py')
render=importlib.util.module_from_spec(spec);spec.loader.exec_module(render)
page=Image.new('RGB',(1200,730),(247,248,247));d=ImageDraw.Draw(page)
font=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',20)
small=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',15)
d.text((24,14),'新增导弹 · 原有通用挂架',font=font,fill='#24343e')
d.text((24,48),'资源离线预览；尺寸：1 格 = 1 米。并非游戏内验收截图。',font=small,fill='#57656c')
rack=render.rail();rt=np.asarray(Image.open(render.ASSETS/'textures/block/gua_jia_.png').convert('RGB'))
for i,(name,label) in enumerate([('light_ir_c','轻型近距红外空空导弹三型 · 2.9 米'),('air_medium_antiship','空射中型反舰导弹 · 3.8 米')]):
    top=90+i*310;d.text((24,top),label,font=font,fill='#24343e')
    faces=render.mesh(name+'_mounted')
    for pts,uv,ns,tid in faces:uv[:,1]=1-uv[:,1]
    tex=np.asarray(Image.open(render.ASSETS/f'textures/sam/{name}.png').convert('RGB'))
    page.paste(render.render(faces+rack,[tex,rt],1152,260,[.5,.55,.5],215,[1,.55,.25]),(24,top+34))
page.save(HERE/'mounted.png')
print(HERE/'mounted.png')
