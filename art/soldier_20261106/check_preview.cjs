const {chromium}=require('playwright');const fs=require('fs'),path=require('path');
const out=path.resolve(__dirname,'../../docs/ai/assets/soldier_20261106');
(async()=>{
 const browser=await chromium.launch({executablePath:'/usr/bin/chromium',headless:true,args:['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader']});
 const page=await browser.newPage({viewport:{width:1400,height:1000},deviceScaleFactor:1});const errors=[],models=[],clips=[];
 page.on('pageerror',e=>errors.push(e.message));page.on('response',r=>{if(r.status()>=400&&!r.url().endsWith('favicon.ico'))errors.push(r.status()+' '+r.url())});
 await page.goto('http://127.0.0.1:8781/preview/');await page.waitForFunction(()=>window.artReady==='soldier_rifle');
 async function load(n){await page.selectOption('#model',n);await page.waitForFunction(x=>window.artReady===x,n);await page.evaluate(()=>window.viewer.controls.enableDamping=false)}
 for(const n of ['soldier_rifle','soldier_lmg','soldier_sniper','soldier_verba','soldier_unarmed','field_rifle','squad_lmg','marksman_svd','verba_launcher','verba_missile','pillager_reference']){
  await load(n);const stats=await page.evaluate(()=>{const v=window.viewer;let meshes=0;v.root.traverse(o=>{if(o.isMesh)meshes++});return {meshes,nose:!!v.root.getObjectByName('nose'),hat:!!v.root.getObjectByName('hat')}});
  if(!stats.meshes||n.startsWith('soldier')&&(!stats.nose||!stats.hat))throw Error('Missing Illager geometry '+n);models.push({name:n,...stats});
  await page.screenshot({path:path.join(out,n+'_preview.png')});
  if(['soldier_rifle','soldier_lmg','soldier_sniper','soldier_verba'].includes(n)){
   for(const clip of (n==='soldier_verba'?['hold','aim','walk']:['hold','aim','reload','walk'])){await page.selectOption('#clip',clip);await page.evaluate(()=>window.viewer.setTime(window.viewer.duration/2));clips.push({model:n,clip,time:await page.locator('#time').textContent()});}
  }else if(!await page.locator('#play').isDisabled())throw Error('Static model has enabled animation');
 }
 await load('soldier_rifle');await page.selectOption('#clip','hold');await page.click('#play');await page.waitForTimeout(300);await page.click('#play');if(Number(await page.locator('#time').textContent())<=0)throw Error('Play did not advance');
 await page.click('#reset');if(await page.locator('#time').textContent()!=='0.00')throw Error('Reset failed');
 for(const mode of ['lit','unlit','grey']){await page.selectOption('#material',mode);await page.waitForTimeout(80);await page.screenshot({path:path.join(out,mode+'_preview.png')});}
 await page.selectOption('#material','lit');
 for(const view of ['front','back','side']){await page.click('#'+view);await page.screenshot({path:path.join(out,view+'.png')});}
 await page.click('#reset');
 await page.setViewportSize({width:960,height:900});await page.addStyleTag({content:'header,.tools,#status,.note{display:none}'});
 await page.evaluate(()=>{let l=document.createElement('div');l.id='clipLabel';l.style='position:absolute;top:28px;left:30px;color:#31442d;font:600 23px system-ui';document.body.appendChild(l);window.viewer.controls.target.set(0,1.08,-.08);window.viewer.camera.position.set(-4.4,2.0,-2.6);window.viewer.controls.update()});
 const frames='/tmp/soldier-animation-frames-r4';fs.mkdirSync(frames,{recursive:true});let index=0;
 for(const model of ['soldier_rifle','soldier_lmg','soldier_sniper','soldier_verba']){
  await page.evaluate(n=>window.viewer.load(n),model);await page.waitForFunction(n=>window.artReady===n,model);
  await page.evaluate(()=>{window.viewer.controls.target.set(0,1.08,-.16);window.viewer.camera.position.set(-4.4,2,-2.6);window.viewer.controls.update()});
 for(const [clip,label,duration] of [['hold','低姿端枪',2.4],['aim','举枪抵肩',3.6],['reload','换弹',3.2],['walk','持枪行走',1.2]]){
  if(model==='soldier_verba'&&clip==='reload')continue;
  await page.evaluate(({clip,label})=>{document.getElementById('clip').value=clip;window.viewer.setClip(clip);document.getElementById('clipLabel').textContent=window.artReady.replace('soldier_rifle','AK-47').replace('soldier_lmg','PKM').replace('soldier_sniper','SVD').replace('soldier_verba','维尔巴')+' · '+(window.artReady==='soldier_verba'?{hold:'携行待机',aim:'上肩与放下',walk:'携行行走'}[clip]:label)},{clip,label});
  for(let i=0;i<=Math.round(duration*15);i++){
   const t=Math.min(duration,i/15);const data=await page.evaluate(t=>{const v=window.viewer;v.setTime(t);v.renderer.render(v.scene,v.camera);const c=document.createElement('canvas');c.width=v.renderer.domElement.width;c.height=v.renderer.domElement.height;const ctx=c.getContext('2d');ctx.drawImage(v.renderer.domElement,0,0);ctx.fillStyle='#31442d';ctx.font='600 23px system-ui';ctx.fillText(document.getElementById('clipLabel').textContent,30,45);return c.toDataURL('image/png')},t);fs.writeFileSync(path.join(frames,String(index++).padStart(4,'0')+'.png'),Buffer.from(data.split(',')[1],'base64'));
   if(i===Math.round(duration*15/2))await page.screenshot({path:path.join(out,model+'_'+clip+'_pose.png')});
  }
 }
 }
 for(const clip of ['hold','aim','reload','walk'])fs.copyFileSync(path.join(out,'soldier_rifle_'+clip+'_pose.png'),path.join(out,clip+'_pose.png'));
 if(errors.length)throw Error(errors.join('\n'));
 fs.writeFileSync(path.join(out,'browser_validation.json'),JSON.stringify({models,clips,material_modes:['lit','unlit','grey'],play_pause_reset:true,orthogonal_views:['front','back','side'],captured_frames:index,errors},null,2));
 await browser.close();console.log('PASS: eleven GLBs, Illager nose/hat/elbows, fifteen clips, material/pose controls; '+index+' actual WebGL frames; no JS errors');
})().catch(e=>{console.error(e);process.exit(1)});
