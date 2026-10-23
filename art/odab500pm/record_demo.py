"""Record actual deterministic browser frames to H.264, not a slide show."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import subprocess,time,json
P=Path(__file__).resolve().parent;D=P.parent/'deliverables';D.mkdir(exist_ok=True)
FPS=24;FRAMES=22*FPS+1;start=time.monotonic()
with sync_playwright() as p:
 b=p.chromium.launch(executable_path='/usr/bin/chromium',headless=True,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
 page=b.new_page(viewport={'width':1280,'height':720},device_scale_factor=1);errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
 page.goto('http://localhost:8791/preview.html?record=1');page.wait_for_function('window.odabReady===true',timeout=60000);page.evaluate('window.odab.config.budget.volumeSteps=72')
 proc=subprocess.Popen(['ffmpeg','-y','-loglevel','error','-f','image2pipe','-framerate',str(FPS),'-vcodec','png','-i','-','-an','-c:v','libx264','-preset','fast','-crf','19','-pix_fmt','yuv420p','-movflags','+faststart',str(D/'odab500pm-full-sequence.mp4')],stdin=subprocess.PIPE)
 for i in range(FRAMES):
  t=i/FPS;page.evaluate('(t)=>window.reviewSetTime(t,"full")',t);data=page.screenshot();proc.stdin.write(data)
  if i in [0,60,156,196,208,224,264,336,432]: (P/'previews'/('cinematic_%03d.png'%i)).write_bytes(data)
  if i%48==0:print(json.dumps({'frame':i,'total':FRAMES,'elapsed_seconds':round(time.monotonic()-start,1)}),flush=True)
 proc.stdin.close();assert proc.wait()==0;assert not errors,errors;b.close()
(P/'video_validation.json').write_text(json.dumps({'pass':True,'frames':FRAMES,'fps':FPS,'width':1280,'height':720,'duration':FRAMES/FPS,'silent_visual_demo':True,'file':'odab500pm-full-sequence.mp4','page_errors':errors},indent=2));print('VIDEO_DONE',flush=True)
