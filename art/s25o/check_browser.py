"""Load actual exported GLBs and exercise the viewer, including fin-root motion."""
from pathlib import Path
import json,math
from playwright.sync_api import sync_playwright
P=Path(__file__).resolve().parent
with sync_playwright() as p:
 b=p.chromium.launch(executable_path='/usr/bin/chromium',headless=True,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
 page=b.new_page(viewport={'width':1600,'height':1000});errors=[];loads=[]
 page.on('pageerror',lambda e:errors.append(str(e)))
 page.on('response',lambda r:loads.append({'file':r.url.rsplit('/',1)[-1],'status':r.status}) if r.url.endswith('.glb') else None)
 page.goto('http://localhost:8789/preview.html',wait_until='networkidle');page.wait_for_function('window.s25oReady===true',timeout=60000)
 states=[]
 for mode in ['mounted','flight','folded','empty','tube']:
  states.append(page.evaluate('m=>window.reviewSet(m)',mode));page.wait_for_timeout(250);page.screenshot(path=str(P/'previews'/('viewer_'+mode+'.png')))
 page.evaluate('window.reviewSet("flight",0)');closed=page.evaluate('window.reviewTail()')
 page.evaluate('window.reviewSet("flight",0.5)');middle=page.evaluate('window.reviewTail()')
 page.evaluate('window.reviewSet("flight",1)');opened=page.evaluate('window.reviewTail()')
 assert len(closed)==len(opened)==4,(closed,opened)
 for a,m,z in zip(closed,middle,opened):
  assert math.dist(a['position'],z['position'])<1e-6
  assert math.dist(a['quaternion'],z['quaternion'])>.2
  assert math.dist(a['quaternion'],m['quaternion'])>.1
 # Scrubbing back after clip end must work too (a clamped action can stay paused).
 page.evaluate('window.reviewSet("flight",0)');again=page.evaluate('window.reviewTail()')
 assert all(math.dist(a['quaternion'],z['quaternion'])<1e-6 for a,z in zip(closed,again))
 page.check('#wire');page.click('#side');page.click('#rear');page.uncheck('#wire');page.click('#hero')
 assert not errors,errors
 assert len({r['file'] for r in loads})==6 and all(r['status']==200 for r in loads),loads
 result={'pass':True,'glb_loads':loads,'states':states,'four_independent_tail_pivots':True,'fixed_pivot_world_positions':True,'scrub_back_after_clip_end':True,'tail_poses':{'closed':closed,'half':middle,'open':opened},'wireframe_and_camera_controls':'PASS','page_errors':errors}
 (P/'browser_validation.json').write_text(json.dumps(result,indent=2));print(json.dumps({'pass':True,'glbs':len(loads),'views':len(states),'fixed_tail_pivots':4,'errors':errors}));b.close()
