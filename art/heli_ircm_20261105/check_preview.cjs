const {chromium}=require('playwright');const fs=require('fs');const path=require('path');
const root=path.resolve(__dirname,'../../docs/ai/assets/heli_ircm_20261105');
(async()=>{
 const browser=await chromium.launch({executablePath:'/usr/bin/chromium',headless:true,args:['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader']});
 const page=await browser.newPage({viewport:{width:1400,height:1000},deviceScaleFactor:1}),errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:8779/preview/');await page.waitForFunction(()=>window.artReady==='heli_ircm');
 const models=[],coverage=[];
 const names=['heli_ircm_mounted','heli_ircm_lateral_mounted','heli_ircm','heli_ircm_lateral','heli_ircm_lateral_right','heli_ircm_lateral_pair'];
 async function load(name){await page.selectOption('#model',name);await page.waitForFunction(n=>window.artReady===n,name);await page.evaluate(()=>{window.artViewer.controls.enableDamping=false;});}
 async function overlay(name,file){
  await page.locator('#coverage').click();await page.waitForTimeout(100);
  const data=await page.evaluate(()=>{
   const v=window.artViewer,meshes=[];v.coverage.traverse(o=>{if(o.isMesh)meshes.push(o)});
   return {visible:v.coverage.visible,sectors:meshes.length,vertices:meshes.map(o=>o.geometry.attributes.position.count),
    limits:meshes.map(o=>{const p=Array.from(o.geometry.attributes.position.array);return {minX:Math.min(...p.filter((_,i)=>i%3===0)),maxX:Math.max(...p.filter((_,i)=>i%3===0)),maxY:Math.max(...p.filter((_,i)=>i%3===1)),minY:Math.min(...p.filter((_,i)=>i%3===1))}}),separateFromAsset:!v.root.getObjectByName('coverage_intent_overlay')};
  });
  if(!data.visible||!data.separateFromAsset||data.vertices.some(n=>n!==735))throw Error('Invalid coverage overlay');
  if(name==='heli_ircm'&&data.limits[0].maxY>1e-6)throw Error('Lower hemisphere crosses horizon');
  if(name.includes('lateral')){
   if(data.limits.some(v=>Math.max(Math.abs(v.minY),Math.abs(v.maxY))>=1.24))throw Error('Blind poles missing');
   if(name.endsWith('_pair')){if(data.sectors!==2||data.limits[0].maxX>1e-6||data.limits[1].minX< -1e-6)throw Error('Pair coverage faces inward');}
   else if(data.limits[0].maxX>1e-6)throw Error('Left pod covers inboard side');
  }
  coverage.push({name,...data});await page.screenshot({path:path.join(root,file)});await page.locator('#coverage').click();
 }
 for(const name of names){
  await load(name);const count=await page.evaluate(()=>{let n=0;window.artViewer.root.traverse(o=>{if(o.isMesh)n++;});return n;});
  if(!count)throw Error('No model geometry');models.push({name,meshes:count});
  if(name.includes('lateral')&&!(await page.locator('#play').isDisabled()))throw Error('Static model has fake articulation control');
 }
 await overlay('heli_ircm_lateral_pair','wing_pair_coverage.png');
 await page.screenshot({path:path.join(root,'wing_pair_webgl.png')});
 for(const name of ['heli_ircm','heli_ircm_lateral']){
  const side=name.includes('lateral'),prefix=side?'lateral_':'';await load(name);
  for(const mode of ['lit','unlit','grey']){
   await page.selectOption('#material',mode);await page.waitForTimeout(100);await page.screenshot({path:path.join(root,prefix+mode+'_preview.png')});
  }
  await page.selectOption('#material','lit');
  if(!side){
   await page.locator('#play').click();await page.waitForTimeout(250);await page.locator('#play').click();
   if(Number(await page.locator('#time').textContent())<=0)throw Error('Play failed');
   await page.locator('#reset').click();if(await page.locator('#time').textContent()!=='0.00')throw Error('Reset failed');
  }
  await overlay(name,prefix+'coverage.png');await page.locator('#reset').click();
  if(!side){await page.evaluate(()=>window.artViewer.setTime(3));await page.screenshot({path:path.join(root,'head_turned.png')});}
  const hide=await page.addStyleTag({content:'header,.tools,#status,.note{display:none}'});await page.setViewportSize({width:1200,height:800});
  const frames='/tmp/heli-ircm-'+(side?'lateral_':'ball_')+'frames';fs.mkdirSync(frames,{recursive:true});
  const before=await page.evaluate(()=>window.artViewer.root.matrixWorld.elements.slice());
  for(let i=0;i<=90;i++){
   await page.evaluate(({t,side})=>{const v=window.artViewer;if(side){const a=-2.56+t/6*Math.PI*2;v.controls.target.set(0,.20,0);v.camera.position.set(Math.sin(a)*5.7,1.55,Math.cos(a)*5.7);v.controls.update();}else v.setTime(t);v.renderer.render(v.scene,v.camera)},{t:i/15,side});
   await page.screenshot({path:path.join(frames,String(i).padStart(4,'0')+'.png')});
  }
  const after=await page.evaluate(()=>window.artViewer.root.matrixWorld.elements.slice());if(JSON.stringify(before)!==JSON.stringify(after))throw Error('Camera orbit moved the asset');
  await hide.evaluate(el=>el.remove());await page.setViewportSize({width:1400,height:1000});
 }
 if(errors.length)throw Error(errors.join('\n'));
 fs.writeFileSync(path.join(root,'browser_validation.json'),JSON.stringify({models,materials:['lit','unlit','grey'],head_play_pause_reset:true,static_pods_controls_disabled:true,coverage,frames_per_variant:91,wingtip_video:'camera orbit only',errors},null,2));
 await browser.close();console.log('PASS: 6 GLBs; both material comparisons; head animation and static wingtip camera orbit; left/pair outboard overlays; no JS errors');
})().catch(e=>{console.error(e);process.exit(1)});
