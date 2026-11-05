const {chromium}=require('playwright');const fs=require('fs');const path=require('path');
const root=path.resolve(__dirname,'../../docs/ai/assets/sea_sparrow_quad_20261105');
(async()=>{
 const browser=await chromium.launch({executablePath:'/usr/bin/chromium',headless:true,args:['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader']});
 const page=await browser.newPage({viewport:{width:1400,height:1000},deviceScaleFactor:1});const errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:8777/preview/');await page.waitForFunction(()=>window.artReady==='display');
 await page.screenshot({path:path.join(root,'interactive_preview.png')});
 const tested=[];
 for(const name of ['rim7','quad_empty','quad_open','quad_vertical','quad_loaded']){
  await page.selectOption('#model',name);await page.waitForFunction(n=>window.artReady===n,name);
  const info=await page.evaluate(()=>{let meshes=0,positions=0;window.artViewer.root.traverse(o=>{if(o.isMesh){meshes++;positions+=o.geometry.attributes.position.count;}});return {meshes,positions}});
  if(!info.meshes)throw Error('Empty model '+name);tested.push({name,...info});
 }
 await page.selectOption('#material','unlit');await page.screenshot({path:path.join(root,'unlit_preview.png')});
 await page.selectOption('#material','grey');await page.screenshot({path:path.join(root,'grey_preview.png')});await page.selectOption('#material','lit');
 await page.locator('#play').click();await page.waitForTimeout(250);await page.locator('#play').click();
 const started=Number(await page.locator('#time').textContent());if(started<=0)throw Error('Play control failed');
 await page.locator('#reset').click();if((await page.locator('#time').textContent())!=='0.00')throw Error('Reset failed');
 await page.evaluate(()=>window.artViewer.setTime(6));
 const y=await page.evaluate(()=>window.artViewer.root.getObjectByName('round_1').position.y);
 if(y<8)throw Error('End state did not hold');
 const report={webgl_loaded_models:tested,materials:['lit','unlit','grey'],play_pause_reset_pass:true,end_state_pass:true,errors};
 if(errors.length)throw Error(errors.join('\n'));
 fs.writeFileSync(path.join(root,'browser_validation.json'),JSON.stringify(report,null,2));
 // Fixed-camera full sequence, generated directly from the exported GLB.
 await page.addStyleTag({content:'header,.tools,#status,.note{display:none}'});
 await page.setViewportSize({width:1200,height:800});
 await page.evaluate(()=>{const v=window.artViewer;v.controls.target.set(0,3.2,4.2);v.camera.position.set(-12,8.5,15);v.controls.update();});
 const frames='/tmp/sea-sparrow-frames';fs.mkdirSync(frames,{recursive:true});
 for(let i=0;i<=120;i++){
  await page.evaluate(t=>{const v=window.artViewer;v.setTime(t);v.renderer.render(v.scene,v.camera)},i/20);
  await page.screenshot({path:path.join(frames,String(i).padStart(4,'0')+'.png')});
 }
 await browser.close();console.log('PASS: viewer models/materials/play/pause/reset/hold; 121 animation frames; no JS errors');
})().catch(e=>{console.error(e);process.exit(1)});
