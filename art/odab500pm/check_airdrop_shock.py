from pathlib import Path
from playwright.sync_api import sync_playwright
from PIL import Image,ImageChops
import json,io
P=Path(__file__).resolve().parent
with sync_playwright() as p:
 b=p.chromium.launch(executable_path='/usr/bin/chromium',headless=True,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
 page=b.new_page(viewport={'width':1280,'height':800});errors=[];requests=[];page.on('pageerror',lambda e:errors.append(str(e)));page.on('request',lambda r:requests.append(r.url))
 page.goto('http://localhost:8791/preview.html');page.wait_for_function('window.odabReady===true',timeout=60000)
 data=page.evaluate('''async()=>{const T=await import('./viewer/three.module.js'),{GLTFLoader}=await import('./viewer/GLTFLoader.js'),{sample}=await import('./fx/timeline.js'),g=await new GLTFLoader().loadAsync('./airdrop.glb'),clip=g.animations.find(c=>c.name==='airdrop'),m=new T.AnimationMixer(g.scene),a=m.clipAction(clip),r=[];a.setLoop(T.LoopOnce,1);a.clampWhenFinished=true;for(const t of [0,1.6,2.2,3.5,8.6,0]){a.reset().play();m.setTime(t);const root=g.scene.getObjectByName('DROP_RIG'),canopy=g.scene.getObjectByName('Canopy_24_gores'),expected=sample(t,window.reviewConfig());r.push({t,position:root.position.toArray(),expected:expected.position,deploy:canopy.morphTargetInfluences[0],expectedDeploy:expected.deploy});}return {clip:clip.name,duration:clip.duration,tracks:clip.tracks.length,samples:r};}''')
 for s in data['samples']:
  assert max(abs(a-b) for a,b in zip(s['position'],s['expected']))<.002,s
  assert abs(s['deploy']-s['expectedDeploy'])<.003,s
 assert abs(data['duration']-8.6)<.001
 page.evaluate('window.reviewSetTime(9.55,"shockwave");window.reviewVisibility("embers",false)');one=page.locator('canvas').screenshot();(P/'previews/new_shockwave.png').write_bytes(one)
 wave=page.evaluate('''()=>{const x=window.odab.compositor,w=x.shockwave,g=w.geometry;return {visible:w.mesh.visible,vertices:g.attributes.position.count,finite:[...g.attributes.position.array,...g.attributes.aBend.array,...g.attributes.aWave.array].every(Number.isFinite),maximumAlpha:Math.max(...Array.from(g.attributes.aWave.array).filter((v,i)=>i%4===3)),separateReadTarget:w.material.uniforms.Sampler0.value===x.composite.texture&&x.composite!==x.main&&x.composite!==x.fx,oldRingObject:!!window.odab.effect.ring,glError:window.odab.renderer.getContext().getError()}}''')
 assert wave['visible'] and wave['vertices']==3456 and wave['finite'] and wave['maximumAlpha']>.1 and wave['separateReadTarget'] and not wave['oldRingObject'] and wave['glError']==0,wave
 page.evaluate('window.reviewVisibility("shockwave",false)');two=page.locator('canvas').screenshot();diff=ImageChops.difference(Image.open(io.BytesIO(one)).convert('RGB'),Image.open(io.BytesIO(two)).convert('RGB'));assert diff.getbbox() is not None
 changed=sum(1 for rgb in diff.getdata() if max(rgb)>6);assert changed>200,changed
 bad=page.evaluate('''()=>{const c=window.reviewConfig();c.stages.fire.duration=0;try{window.reviewApplyConfig(c);return false}catch(e){return window.reviewConfig().stages.fire.duration>0}}''');assert bad
 assert not any('warium_shock_ring' in u for u in requests) and not errors
 report={'pass':True,'airdrop':data,'new_shockwave':wave,'refraction_changed_pixels':changed,'old_ring_not_requested':True,'invalid_config_rejected':True,'page_errors':errors};(P/'airdrop_validation.json').write_text(json.dumps(report,indent=2));print(json.dumps({'pass':True,'airdrop_tracks':data['tracks'],'duration':data['duration'],'refraction_changed_pixels':changed}),flush=True);b.close()
