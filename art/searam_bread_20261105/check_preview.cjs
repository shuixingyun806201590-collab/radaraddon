const {chromium}=require('playwright');const fs=require('fs');const path=require('path');
const root=path.resolve(__dirname,'../../docs/ai/assets/searam_bread_20261105');
(async()=>{
 const browser=await chromium.launch({executablePath:'/usr/bin/chromium',headless:true,args:['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader']});
 const page=await browser.newPage({viewport:{width:1400,height:1000},deviceScaleFactor:1});const errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:8778/preview/');await page.waitForFunction(()=>window.artReady==='searam_bread');
 await page.screenshot({path:path.join(root,'interactive_preview.png')});
 const tested=[];
 for(const name of ['bread_ciws_reference','searam_service','searam_bread']){
  await page.selectOption('#model',name);await page.waitForFunction(n=>window.artReady===n,name);
  const info=await page.evaluate(()=>{let meshes=0,positions=0;window.artViewer.root.traverse(o=>{if(o.isMesh){meshes++;positions+=o.geometry.attributes.position.count;}});return {meshes,positions}});
  if(!info.meshes)throw Error('Empty model '+name);tested.push({name,...info});
  if(name==='searam_service'){await page.locator('#front').click();await page.waitForTimeout(500);await page.screenshot({path:path.join(root,'service_front.png')});}
 }
 for(const mode of ['unlit','grey','lit']){await page.selectOption('#material',mode);if(mode!=='lit')await page.screenshot({path:path.join(root,mode+'_preview.png')});}
 await page.locator('#side').click();await page.waitForTimeout(500);await page.evaluate(()=>window.artViewer.setTime(3));
 await page.screenshot({path:path.join(root,'pitch_side.png')});
 await page.locator('#reset').click();await page.locator('#play').click();await page.waitForTimeout(250);await page.locator('#play').click();
 if(Number(await page.locator('#time').textContent())<=0)throw Error('Play failed');
 await page.locator('#reset').click();if((await page.locator('#time').textContent())!=='0.00')throw Error('Reset failed');
 const loop=await page.evaluate(()=>{const v=window.artViewer;v.setTime(0);let start=v.root.getObjectByName('bread_pitch').quaternion.toArray();v.setTime(6);return JSON.stringify(start)===JSON.stringify(v.root.getObjectByName('bread_pitch').quaternion.toArray());});
 if(!loop)throw Error('Loop endpoint');
 if(errors.length)throw Error(errors.join('\n'));
 fs.writeFileSync(path.join(root,'browser_validation.json'),JSON.stringify({loaded_models:tested,materials:['lit','unlit','grey'],play_pause_reset:true,loop_endpoint:true,errors},null,2));
 await page.addStyleTag({content:'header,.tools,#status,.note{display:none}'});await page.setViewportSize({width:1200,height:900});
 await page.evaluate(()=>{const v=window.artViewer;v.controls.enableDamping=false;v.controls.target.set(0,1.75,-.55);v.camera.position.set(-6.1,4.5,-8.9);v.controls.update();});
 const frames='/tmp/searam-frames';fs.mkdirSync(frames,{recursive:true});
 for(let i=0;i<=90;i++){
  await page.evaluate(t=>{const v=window.artViewer;v.setTime(t);v.renderer.render(v.scene,v.camera)},i/15);
  await page.screenshot({path:path.join(frames,String(i).padStart(4,'0')+'.png')});
 }
 await browser.close();console.log('PASS: 3 GLBs; 3 materials; play/pause/reset/loop; 91 frames; no JS errors');
})().catch(e=>{console.error(e);process.exit(1)});
