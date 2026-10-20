from playwright.sync_api import sync_playwright
from pathlib import Path
import json
P=Path(__file__).resolve().parent;report={};errors=[]
with sync_playwright() as p:
 b=p.chromium.launch(executable_path='/usr/bin/chromium',headless=True,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
 page=b.new_page(viewport={'width':1600,'height':1000});page.on('pageerror',lambda e:errors.append(str(e)))
 page.goto('http://127.0.0.1:8782/preview.html');page.wait_for_function('window.modelLoaded');page.wait_for_timeout(500)
 report['loaded']=page.evaluate('window.modelLoaded');page.screenshot(path=str(P/'mount/previews/viewer_loaded.png'))
 for label,key in [('原模组空挂架','empty'),('弹体','payload'),('挂载组合','loaded')]:
  page.get_by_role('button',name=label,exact=True).click();page.wait_for_function('(k)=>window.modelLoaded?.asset===k',arg=key);report[key]=page.evaluate('window.modelLoaded')
  if key=='empty':page.screenshot(path=str(P/'mount/previews/viewer_empty.png'))
 for label in ['侧视','俯视','尾部','腹部','线框','线框','自动旋转','自动旋转','透视']:page.get_by_role('button',name=label,exact=True).click()
 report['viewer_errors']=errors.copy()
 page.goto('https://web.blockbench.net',wait_until='domcontentloaded',timeout=60000);page.wait_for_function('typeof Codecs!=="undefined"&&Codecs.project',timeout=60000)
 for name in ['kh35u_mounted','mod_rack_empty']:
  model=json.loads((P/'mount'/f'{name}.bbmodel').read_text())
  result=page.evaluate('''model=>{Codecs.project.load(model,{path:model.name+'.bbmodel'});const p=Preview.selected;p.controls.target.set(8,6,8);p.camera.position.set(88,56,-92);p.camera.zoom=1.3;p.camera.updateProjectionMatrix();p.controls.update();Canvas.updateAll();return {format:Format.id,meshes:Mesh.all.length,groups:Group.all.length,textures:Texture.all.map(t=>({name:t.name,uvWidth:t.getUVWidth(),uvHeight:t.getUVHeight()})),faces:Mesh.all.reduce((n,m)=>n+Object.keys(m.faces).length,0)}}''',model)
  report[name]=result;page.wait_for_timeout(700);page.screenshot(path=str(P/'mount/previews'/f'bb_{name}.png'))
 b.close()
(P/'mount/browser_validation.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
