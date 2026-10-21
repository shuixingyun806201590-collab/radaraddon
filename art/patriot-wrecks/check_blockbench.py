from playwright.sync_api import sync_playwright
from pathlib import Path
import json
P=Path(__file__).resolve().parent;report={}
with sync_playwright() as p:
 b=p.chromium.launch(executable_path='/usr/bin/chromium',headless=True,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
 page=b.new_page(viewport={'width':1600,'height':1000});page.goto('https://web.blockbench.net',wait_until='domcontentloaded',timeout=60000);page.wait_for_function('typeof Codecs!=="undefined"&&Codecs.project',timeout=60000)
 for name in ['patriot_launcher_pac2','patriot_launcher_pac3_mse','patriot_radar','p800_oniks_twin']:
  model=json.loads((P/(name+'_destroyed.bbmodel')).read_text());expected=len(model['elements'])
  r=page.evaluate('''model=>{Codecs.project.load(model,{path:model.name+'.bbmodel'});const p=Preview.selected;p.controls.target.set(model.name.includes('p800')?48:0,model.name.includes('p800')?-45:28,0);p.camera.position.set(180,150,230);p.camera.zoom=model.name.includes('p800')?1.05:1.4;p.camera.updateProjectionMatrix();p.controls.update();Canvas.updateAll();return {format:Format.id,meshes:Mesh.all.length,groups:Group.all.length,textures:Texture.all.map(t=>({name:t.name,width:t.getUVWidth(),height:t.getUVHeight()})),faces:Mesh.all.reduce((n,m)=>n+Object.keys(m.faces).length,0),maxFaceVertices:Math.max(...Mesh.all.flatMap(m=>Object.values(m.faces).map(f=>f.vertices.length)))}}''',model)
  assert r['meshes']==expected,(name,r);assert r['format']=='free';assert r['maxFaceVertices']<=4;assert r['faces']==sum(len(e['faces']) for e in model['elements']);assert len(r['textures'])==2;report[name]=r
  page.wait_for_timeout(700);page.screenshot(path=str(P/'previews'/('bb_'+name+'.png')))
 b.close()
(P/'blockbench_validation.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
