from pathlib import Path
from playwright.sync_api import sync_playwright
import json,math
P=Path(__file__).resolve().parent
ids=['patriot_launcher_pac2','patriot_launcher_pac3_mse','patriot_radar','p800_oniks_twin'];errors=[];states=[];loads=[]
with sync_playwright() as p:
 b=p.chromium.launch(executable_path='/usr/bin/chromium',headless=True,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
 page=b.new_page(viewport={'width':1600,'height':1000});page.on('pageerror',lambda e:errors.append(str(e)));page.on('response',lambda r:loads.append({'file':r.url.split('/')[-1],'status':r.status}) if '.glb' in r.url else None)
 page.goto('http://localhost:8786/preview.html',wait_until='networkidle');page.wait_for_function('window.wreckReady===true',timeout=60000)
 for name in ids:
  for mode in ['intact','destroyed','compare']:
   r=page.evaluate('([a,v])=>window.reviewSet(a,v)',[name,mode]);assert all(math.isfinite(x) and x>0 for x in r['bounds']);states.append(r);page.wait_for_timeout(250)
   if mode=='compare':
    r['left_label']=page.locator('#labels .badge').first.inner_text();assert r['left_label']==('摧毁后' if name=='patriot_radar' else '原模型'),(name,r);page.screenshot(path=str(P/'previews'/('viewer_'+name+'.png')))
 page.locator('#wire').check();page.locator('#wire').uncheck();page.locator('#reset').click();b.close()
assert not errors,errors
assert len(loads)==8 and all(x['status']==200 for x in loads),loads
report={'pass':True,'glb_loads':loads,'states':states,'wireframe_reset_controls':'PASS','page_errors':errors};(P/'browser_validation.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
