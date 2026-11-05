const {chromium}=require('playwright');const fs=require('fs');const path=require('path');
const root=path.resolve(__dirname,'../../docs/ai/assets/heli_ircm_20261105');
(async()=>{
 const browser=await chromium.launch({executablePath:'/usr/bin/chromium',headless:true,args:['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader']});
 const page=await browser.newPage({viewport:{width:1400,height:1000},deviceScaleFactor:1}),errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:8779/preview/');await page.waitForFunction(()=>window.artReady==='heli_ircm');
 const models=[],coverage=[];
 for(const name of ['heli_ircm_mounted','heli_ircm_lateral_mounted','heli_ircm','heli_ircm_lateral']){
  await page.selectOption('#model',name);await page.waitForFunction(n=>window.artReady===n,name);
  const count=await page.evaluate(()=>{let n=0;window.artViewer.root.traverse(o=>{if(o.isMesh)n++;});return n;});
  if(!count)throw Error('No model geometry');models.push({name,meshes:count});
 }
 for(const name of ['heli_ircm','heli_ircm_lateral']){
  const prefix=name.includes('lateral')?'lateral_':'';
  await page.selectOption('#model',name);await page.waitForFunction(n=>window.artReady===n,name);
  await page.evaluate(()=>{window.artViewer.controls.enableDamping=false;});
  for(const mode of ['lit','unlit','grey']){
   await page.selectOption('#material',mode);await page.waitForTimeout(100);await page.screenshot({path:path.join(root,prefix+mode+'_preview.png')});
  }
  await page.selectOption('#material','lit');await page.locator('#play').click();await page.waitForTimeout(250);await page.locator('#play').click();
  if(Number(await page.locator('#time').textContent())<=0)throw Error('Play failed');
  await page.locator('#reset').click();if(await page.locator('#time').textContent()!=='0.00')throw Error('Reset failed');
  await page.locator('#coverage').click();await page.waitForTimeout(150);
  if(await page.locator('#coverage').getAttribute('aria-pressed')!=='true')throw Error('coverage toggle failed');
  const data=await page.evaluate(()=>{
   const v=window.artViewer,p=v.coverage.children[0].geometry.attributes.position.array;
   return {visible:v.coverage.visible,vertices:p.length/3,lowY:Math.min(...Array.from(p).filter((_,i)=>i%3===1)),highY:Math.max(...Array.from(p).filter((_,i)=>i%3===1)),separateFromAsset:!v.root.getObjectByName('coverage_intent_overlay')};
  });
  if(!data.visible||!data.separateFromAsset||data.vertices!==735)throw Error('coverage overlay missing or baked into asset');
  if(name==='heli_ircm'&&data.highY>1e-6)throw Error('lower hemisphere reaches above horizon');
  if(name.includes('lateral')&&Math.max(Math.abs(data.lowY),Math.abs(data.highY))>=1.24)throw Error('lateral poles not blank');
  coverage.push({name,...data});
  await page.screenshot({path:path.join(root,prefix+'coverage.png')});
  await page.locator('#coverage').click();await page.locator('#reset').click();
  await page.evaluate(()=>window.artViewer.setTime(3));await page.screenshot({path:path.join(root,prefix+'head_turned.png')});
  const hide=await page.addStyleTag({content:'header,.tools,#status,.note{display:none}'});await page.setViewportSize({width:1200,height:800});
  const frames='/tmp/heli-ircm-'+(prefix||'ball_')+'frames';fs.mkdirSync(frames,{recursive:true});
  for(let i=0;i<=90;i++){
   await page.evaluate(t=>{const v=window.artViewer;v.setTime(t);v.renderer.render(v.scene,v.camera)},i/15);
   await page.screenshot({path:path.join(frames,String(i).padStart(4,'0')+'.png')});
  }
  await hide.evaluate(el=>el.remove());await page.setViewportSize({width:1400,height:1000});
 }
 if(errors.length)throw Error(errors.join('\n'));
 fs.writeFileSync(path.join(root,'browser_validation.json'),JSON.stringify({models,materials:['lit','unlit','grey'],play_pause_reset:true,coverage,frames_per_variant:91,errors},null,2));
 await browser.close();console.log('PASS: 4 WebGL models; 3 materials on both types; coverage overlays, playback/reset; 182 frames; no JS errors');
})().catch(e=>{console.error(e);process.exit(1)});
