const {chromium}=require('playwright');const fs=require('fs');const path=require('path');
const root=path.resolve(__dirname,'../../docs/ai/assets/heli_ircm_20261105');
(async()=>{
 const browser=await chromium.launch({executablePath:'/usr/bin/chromium',headless:true,args:['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader']});
 const page=await browser.newPage({viewport:{width:1400,height:1000},deviceScaleFactor:1}),errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:8779/preview/');await page.waitForFunction(()=>window.artReady==='heli_ircm');
 const models=[];
 for(const name of ['heli_ircm_mounted','heli_ircm']){
  await page.selectOption('#model',name);await page.waitForFunction(n=>window.artReady===n,name);
  const count=await page.evaluate(()=>{let n=0;window.artViewer.root.traverse(o=>{if(o.isMesh)n++;});return n;});
  if(!count)throw Error('No model geometry');models.push({name,meshes:count});
 }
 // Same controlled camera for texture comparisons, not automatic per-material fitting.
 await page.evaluate(()=>{const v=window.artViewer;v.controls.enableDamping=false;v.controls.target.set(0,.23,0);v.camera.position.set(-2.5,1.0,-3.4);v.controls.update();});
 for(const mode of ['lit','unlit','grey']){
  await page.selectOption('#material',mode);await page.waitForTimeout(150);await page.screenshot({path:path.join(root,mode+'_preview.png')});
 }
 await page.selectOption('#material','lit');await page.locator('#play').click();await page.waitForTimeout(250);await page.locator('#play').click();
 if(Number(await page.locator('#time').textContent())<=0)throw Error('Play failed');
 await page.locator('#reset').click();if(await page.locator('#time').textContent()!=='0.00')throw Error('Reset failed');
 await page.evaluate(()=>{const v=window.artViewer;v.controls.target.set(0,.23,0);v.camera.position.set(-2.5,1,-3.4);v.controls.update();v.setTime(3.2);});
 await page.screenshot({path:path.join(root,'head_turned.png')});
 if(errors.length)throw Error(errors.join('\n'));
 fs.writeFileSync(path.join(root,'browser_validation.json'),JSON.stringify({models,materials:['lit','unlit','grey'],play_pause_reset:true,errors},null,2));
 await page.addStyleTag({content:'header,.tools,#status,.note{display:none}'});await page.setViewportSize({width:1200,height:800});
 const frames='/tmp/heli-ircm-frames';fs.mkdirSync(frames,{recursive:true});
 for(let i=0;i<=90;i++){
  await page.evaluate(t=>{const v=window.artViewer;v.setTime(t);v.renderer.render(v.scene,v.camera)},i/15);
  await page.screenshot({path:path.join(frames,String(i).padStart(4,'0')+'.png')});
 }
 await browser.close();console.log('PASS: 2 actual WebGL models; 3 materials; playback/reset; 91 frames; no JS errors');
})().catch(e=>{console.error(e);process.exit(1)});
