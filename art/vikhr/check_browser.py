import asyncio,json,math
from pathlib import Path
from playwright.async_api import async_playwright
P=Path(__file__).resolve().parent
async def main():
 async with async_playwright() as p:
  browser=await p.chromium.launch(executable_path='/usr/bin/chromium',headless=True,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
  page=await browser.new_page(viewport={'width':1440,'height':900},device_scale_factor=1);errors=[]
  page.on('pageerror',lambda e:errors.append(str(e)))
  await page.goto('http://localhost:8784/preview.html');await page.wait_for_function('window.vikhrReady === true',timeout=60000)
  states=[]
  for mode,times in [('single',[0,.4,.8,1.3,2.2,4.6]),('salvo',[0,1.3,4.2,8.1])]:
   for t in times:
    state=await page.evaluate('([t,m])=>window.reviewSetTime(t,m)',[t,mode]);states.append(state)
    if mode=='single' and t in [0,.8,1.3,2.2]:await page.screenshot(path=str(P/'previews'/f'viewer_{t}.png'))
  assert abs(states[0]['rounds'][2]['fold']-math.pi*2/3)<.001
  assert abs(states[0]['rounds'][2]['frontFold']+math.pi/2)<.001
  baked=await page.evaluate('window.reviewSetTime(1.15,"single")');procedural=await page.evaluate('window.reviewAim(0,0)')
  for key in ['fold','frontFold']:
   assert abs(baked['rounds'][2][key]-procedural['rounds'][2][key])<.025,(key,baked,procedural)
  await page.uncheck('#interactive')
  await page.evaluate('window.reviewSetTime(2.2,"single")');base=await page.evaluate('window.reviewState()');bent=await page.evaluate('window.reviewAim(3,2)');assert bent['rounds'][2]['position'][1]>base['rounds'][2]['position'][1]
  await page.select_option('#asset','missile');await page.screenshot(path=str(P/'previews'/'viewer_missile.png'))
  assert not errors,errors
  assert states[0]['meshCount']==205
  assert {x['name'] for x in states[0]['clips']}=={'single','salvo'}
  for s in states:
   if s['mode']=='single':
    assert s['mask']==(63 if s['time']<.55 else 59)
    for i in [0,1,3,4,5]:assert abs(s['rounds'][i]['position'][0])<1e-6
   if s['time']==8.1:assert s['mask']==0
  (P/'browser_validation.json').write_text(json.dumps({'errors':errors,'states':states,'interactive_direction_changes_position':True,'separate_front_tail_fold_axes':True,'baked_and_procedural_fold_match':True},indent=2))
  print(json.dumps({'errors':errors,'states':len(states),'clips':states[0]['clips'],'final_single':states[5]['rounds'][2],'final_salvo_mask':states[-1]['mask']},ensure_ascii=False))
  await browser.close()
asyncio.run(main())
