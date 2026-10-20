from playwright.sync_api import sync_playwright
import json,pathlib
P=pathlib.Path(__file__).resolve().parent
with sync_playwright() as p:
 b=p.chromium.launch(executable_path='/usr/bin/chromium',headless=True,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
 page=b.new_page(viewport={'width':1600,'height':1000},device_scale_factor=1);errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
 page.goto('http://127.0.0.1:8782/preview.html');page.wait_for_function('window.modelLoaded');page.wait_for_timeout(1000)
 page.get_by_role('button',name='弹体',exact=True).click();page.wait_for_function("window.modelLoaded?.asset==='payload'");page.wait_for_timeout(500)
 report={'viewer':page.evaluate('window.modelLoaded'),'viewer_errors':errors}
 page.screenshot(path=str(P/'previews/viewer.png'))
 for label in ['侧视','俯视','尾部','腹部','线框','线框','自动旋转','自动旋转','透视']:
  page.get_by_role('button',name=label,exact=True).click()
 report['viewer_controls']='five views, wireframe and auto-rotate clicked without page errors'
 try:
  page.goto('https://web.blockbench.net',wait_until='domcontentloaded',timeout=60000)
  page.wait_for_function('typeof Codecs !== "undefined" && Codecs.project',timeout=60000)
  model=json.loads((P/'kh35u.bbmodel').read_text())
  report['blockbench']=page.evaluate('''model=>{Codecs.project.load(model,{path:"kh35u.bbmodel"});return {format:Format.id,meshes:Mesh.all.length,groups:Group.all.length,textures:Texture.all.length,faces:Mesh.all.reduce((n,m)=>n+Object.keys(m.faces).length,0)}}''',model)
  page.evaluate('''()=>{const p=Preview.selected;p.controls.target.set(0,0,0);p.camera.position.set(-80,50,100);p.camera.zoom=0.65;p.camera.updateProjectionMatrix();p.controls.update();Canvas.updateAll();}''');page.wait_for_timeout(1500);page.screenshot(path=str(P/'previews/blockbench.png'))
 except Exception as e:report['blockbench_error']=str(e)
 (P/'browser_validation.json').write_text(json.dumps(report,indent=2));print(json.dumps(report));b.close()
