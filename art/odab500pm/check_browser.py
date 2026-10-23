"""Real Chromium/GLTF/GLSL checks, including reversible animation and reused resources."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import json,time,hashlib
P=Path(__file__).resolve().parent;report={};errors=[];console_errors=[];loads=[]
with sync_playwright() as p:
 b=p.chromium.launch(executable_path='/usr/bin/chromium',headless=True,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
 page=b.new_page(viewport={'width':1440,'height':900});page.on('pageerror',lambda e:errors.append(str(e)));page.on('console',lambda m:console_errors.append(m.text) if m.type=='error' and 'favicon' not in m.text and '404' not in m.text else None)
 page.on('response',lambda r:loads.append({'file':r.url.split('/')[-1],'status':r.status}) if any(r.url.endswith(x) for x in ['.glb','.png','.frag','.vert']) else None)
 page.goto('http://localhost:8791/preview.html');page.wait_for_function('window.odabReady===true',timeout=60000)
 states=[];connections=[]
 for t in [0,1.2,1.6,1.9,2.2,2.55,3.5,5.2,6.4,7.8,8.2,8.599,8.65,9.3,11,13.5,18,22,2.1]:
  page.evaluate('(t)=>window.reviewSetTime(t,"full")',t);s=page.evaluate('window.reviewState()');assert s['glError']==0;states.append(s)
  if 1.6<=t<=2.55:
   a=page.evaluate('window.reviewConnections()');assert a['knotError']<1e-6 and a['canopyEndpointError']<.002,a;connections.append({'time':t,**a})
  if t in [0,2.55,6.4,8.2,8.65,9.3,11,13.5,18,22]:page.screenshot(path=str(P/'previews'/('stage_'+str(t)+'.png')))
 # Actual animation tracks, not only pose JSON. Scrub back after reaching the end.
 anim=page.evaluate('''async()=>{const T=await import('./viewer/three.module.js'),a=window.odab.animAsset,m=new T.AnimationMixer(a.scene),clip=a.animations[0],action=m.clipAction(clip);action.setLoop(T.LoopOnce,1);action.clampWhenFinished=true;const r=[];for(const t of [0,.4,1.2,4,0]){action.reset().play();m.setTime(t);a.scene.updateMatrixWorld(true);const mesh=a.scene.getObjectByName('Canopy_24_gores');r.push({t,weight:mesh.morphTargetInfluences[0]});}return {clip:clip.name,tracks:clip.tracks.length,samples:r}}''');assert anim['samples'][0]['weight']<.01 and anim['samples'][2]['weight']>.95 and anim['samples'][-1]['weight']<.01,anim
 # Full plume must outlive flame, and all layers must disappear at the ending.
 assert states[10]['state']['stage']=='气雾停留' and not states[10]['visible']['fire']
 assert states[12]['visible']['fire'] and states[15]['visible']['smoke'] and not states[15]['visible']['fire']
 assert not any(states[-2]['visible'].values())
 # Each isolated state must hide the other volume layers.
 isolated={}
 for name,t in [('model',0),('parachute',2.4),('mist',7.7),('fire',9.4),('smoke',14),('shockwave',9.4),('dust',12)]:
  page.evaluate('([t,m])=>window.reviewSetTime(t,m)',[t,name]);s=page.evaluate('window.reviewState()');assert all(not visible or k==name for k,visible in s['visible'].items());isolated[name]=s['visible']
  if name in ['model','parachute']:page.screenshot(path=str(P/'previews'/('viewer_'+name+'.png')))
 # A supported control changes actual rendered pixels; return to exactly the same deterministic frame.
 page.evaluate('window.reviewSetTime(9.4,"full")');one=page.locator('canvas').screenshot();cfg=page.evaluate('window.reviewConfig()');changed=json.loads(json.dumps(cfg));changed['post']['heat']=0;changed['post']['bloom']=0;page.evaluate('c=>window.reviewApplyConfig(c)',changed);two=page.locator('canvas').screenshot();assert hashlib.sha256(one).digest()!=hashlib.sha256(two).digest()
 page.evaluate('c=>window.reviewApplyConfig(c)',cfg);page.evaluate('window.reviewSetTime(2.2,"full")');page.evaluate('window.reviewSetTime(9.4,"full")');again=page.locator('canvas').screenshot();assert hashlib.sha256(one).digest()==hashlib.sha256(again).digest(),'non deterministic scrub'
 # UI duration/hold editor shifts ignition and all subsequent phases together.
 page.select_option('#editStage','mist');hold=page.locator('#parameters input').nth(2);hold.fill('1.8');hold.dispatch_event('change');modified=page.evaluate('window.reviewConfig()');assert abs(modified['stages']['fire']['start']-9.6)<1e-6;page.evaluate('c=>window.reviewApplyConfig(c)',cfg)
 # Check separate GLBs and footprint, and sample portable motion curves from the production timeline.
 extra=page.evaluate('''async()=>{const {GLTFLoader}=await import('./viewer/GLTFLoader.js');const a=[];for(const f of ['parachute_open.glb','parachute_packed.glb']){const g=await new GLTFLoader().loadAsync(f);let n=0;g.scene.traverse(o=>{if(o.isMesh)n++});a.push({file:f,meshes:n});}return a;}''');assert all(a['meshes']==49 for a in extra)
 curves=page.evaluate('''async()=>{const {sample}=await import('./fx/timeline.js');const c=window.reviewConfig();return Array.from({length:259},(_,i)=>{const s=sample(i/30,c);return {frame:i+1,time:i/30,position:s.position,rotation:s.rotation,deploy:s.deploy}})}''');(P/'motion_curves.json').write_text(json.dumps(curves,separators=(',',':')))
 # The same effect uses the original project images at runtime.
 assert all(any(x['file']==n and x['status']==200 for x in loads) for n in ['explosionlarge_atlas.png','new_smoke1.png','gassmoke1.png','dust.png']),loads
 speed=lambda at:-(curves[int((at+.1)*30)]['position'][1]-curves[int(at*30)]['position'][1])/.1
 assert speed(3.5)<speed(1.3)*.4
 assert not errors and not console_errors,(errors,console_errors)
 report={'pass':True,'states':states,'connections':connections,'animation':anim,'isolated':isolated,'post_changes_pixels':True,'deterministic_reverse_scrub':True,'hold_editor_shifts_ignition':True,'descent_speed_reduction':True,'all_original_project_textures_loaded':True,'loads':loads,'errors':errors,'shader_errors':console_errors,'extra_models':extra}
 (P/'browser_validation.json').write_text(json.dumps(report,indent=2));print(json.dumps({'pass':True,'states':len(states),'animation_tracks':anim['tracks'],'max_connection_error':max(x['canopyEndpointError'] for x in connections),'resources':len(loads)}),flush=True);b.close()
