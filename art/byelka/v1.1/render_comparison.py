"""Render both actual mesh versions with an identical camera and lighting."""
from pathlib import Path
import ast,json,math,base64
from io import BytesIO
import numpy as np
from PIL import Image,ImageDraw
from preview_fonts import preview_font
P=Path(__file__).resolve().parent
source=(P/'render_model.py').read_text(encoding='utf-8')
function=next(n for n in ast.parse(source).body if isinstance(n,ast.FunctionDef) and n.name=='render')
code=ast.get_source_segment(source,function)
sheet=Image.new('RGB',(1600,700),(238,240,233));dr=ImageDraw.Draw(sheet)
for i,(filename,title) in enumerate([('baseline-model-v1.0.json','修改前 · V1.0'),('model-data.json','修改后 · 阵面加高 8%')]):
 d=json.loads((P/filename).read_text(encoding='utf-8'))
 tex=np.array(Image.open(BytesIO(base64.b64decode(d['atlas'].split(',')[1]))).convert('RGB'))
 context={'D':d,'T':tex,'np':np,'math':math,'Image':Image}
 exec(compile(code,'mesh-comparison-renderer','exec'),context)
 im=context['render'](math.pi,0,w=800,h=600)
 sheet.paste(im,(i*800,55));dr.text((i*800+35,25),title,font=preview_font(26),fill=(53,75,65))
dr.text((35,650),'相同镜头与比例 · 后部模型、全部贴图及 UV 保持原样',font=preview_font(23),fill=(75,94,80))
sheet.save(P/'height-comparison.png')
print('Rendered before/after from actual meshes at the same scale.')
