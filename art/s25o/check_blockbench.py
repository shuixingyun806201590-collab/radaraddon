"""Import all five static projects into Blockbench Web, not only parse their JSON."""
from pathlib import Path
import json
from playwright.sync_api import sync_playwright
P=Path(__file__).resolve().parent;report={}
with sync_playwright() as p:
 b=p.chromium.launch(executable_path='/usr/bin/chromium',headless=True,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
 page=b.new_page(viewport={'width':1600,'height':1000});page.goto('https://web.blockbench.net',wait_until='domcontentloaded',timeout=60000);page.wait_for_function('typeof Codecs!=="undefined"&&Codecs.project',timeout=60000)
 for name in ['s25o_flight','s25o_folded','o25_launcher','s25o_mounted','o25_mounted_empty']:
  model=json.loads((P/(name+'.bbmodel')).read_text());expected=len(model['elements'])
  result=page.evaluate('''model=>{Codecs.project.load(model,{path:model.name+'.bbmodel'});const p=Preview.selected;const mounted=model.name.includes('mounted');p.controls.target.set(mounted?8:0,mounted?8:0,mounted?8:0);p.camera.position.set(mounted?150:-130,80,160);p.camera.zoom=3.1;p.camera.updateProjectionMatrix();p.controls.update();Canvas.updateAll();return {format:Format.id,meshes:Mesh.all.length,groups:Group.all.length,textures:Texture.all.map(t=>({name:t.name,width:t.getUVWidth(),height:t.getUVHeight()})),faces:Mesh.all.reduce((n,m)=>n+Object.keys(m.faces).length,0),maxFaceVertices:Math.max(...Mesh.all.flatMap(m=>Object.values(m.faces).map(f=>f.vertices.length)))}}''',model)
  assert result['format']=='free' and result['meshes']==expected and result['maxFaceVertices']<=4,(name,result)
  assert result['faces']==sum(len(e['faces']) for e in model['elements']);assert [t['width'] for t in result['textures']]==[512,64]
  report[name]=result;page.wait_for_timeout(500);page.screenshot(path=str(P/'previews'/('bb_'+name+'.png')))
 b.close()
(P/'blockbench_validation.json').write_text(json.dumps(report,indent=2));print(json.dumps({'imported':len(report),'meshes':{k:v['meshes'] for k,v in report.items()},'pass':True}))
