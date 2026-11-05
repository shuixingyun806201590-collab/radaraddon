"""Targeted CBC source evidence for the square-tube art revision."""
from pathlib import Path
import json,zipfile,io,hashlib
from PIL import Image,ImageDraw,ImageFont
OUT=Path(__file__).resolve().parents[2]/'docs/ai/assets/cbc_light_lance_20261106'
JAR=Path('D:/5/libs/createbigcannons-5.8.3edited.jar')
def main():
    sheet=Image.new('RGB',(1200,1060),'#dbe1e4');draw=ImageDraw.Draw(sheet)
    font=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',21);small=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',17)
    report={}
    with zipfile.ZipFile(JAR) as z:
        for row,(name,label) in enumerate([('steel_cannon_barrel','普通钢炮管'),('cast_iron_cannon_barrel','铸铁炮管'),('built_up_steel_cannon_barrel','加强钢炮管')]):
            path='assets/createbigcannons/models/block/'+name+'.json';raw=z.read(path);model=json.loads(raw)
            par='assets/createbigcannons/models/'+model['parent'].split(':')[1]+'.json';parent=z.read(par);geo=json.loads(parent)
            report[name]={'model_sha256':hashlib.sha256(raw).hexdigest(),'parent':par,'parent_sha256':hashlib.sha256(parent).hexdigest(),'elements':geo['elements'],'textures':{}}
            draw.text((20,18+row*350),label+' · CBC 原资源',font=font,fill='#263947')
            for i,key in enumerate(['side','end']):
                tp='assets/createbigcannons/textures/'+model['textures'][key].split(':')[1]+'.png';blob=z.read(tp);im=Image.open(io.BytesIO(blob)).convert('RGBA')
                report[name]['textures'][key]={'path':tp,'size':list(im.size),'sha256':hashlib.sha256(blob).hexdigest()}
                sheet.paste(im.resize((256,256),Image.Resampling.NEAREST),(20+i*300,64+row*350),im.resize((256,256),Image.Resampling.NEAREST))
                draw.text((20+i*300,322+row*350),key+' / '+str(im.size),font=small,fill='#263947')
            e=geo['elements'][0];dims=[b-a for a,b in zip(e['from'],e['to'])]
            draw.text((660,90+row*350),'几何：'+str(len(geo['elements']))+' 个方柱',font=font,fill='#263947')
            draw.text((660,135+row*350),'尺寸：'+' × '.join(map(str,dims))+' 模型单位',font=small,fill='#263947')
            draw.text((660,185+row*350),'四侧面复用同一张 side 贴图',font=small,fill='#263947')
            draw.text((660,225+row*350),'端面轮廓由像素层次表达',font=small,fill='#263947')
    sheet.save(OUT/'cbc_style_reference.png');(OUT/'cbc_style_reference.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
if __name__=='__main__':main()
