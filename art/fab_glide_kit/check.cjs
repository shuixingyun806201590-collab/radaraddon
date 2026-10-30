const {chromium}=require('playwright');const fs=require('fs');const path=require('path');
(async()=>{const browser=await chromium.launch({executablePath:'/usr/bin/chromium',headless:true,args:['--no-sandbox']});const page=await browser.newPage({viewport:{width:1500,height:1000},deviceScaleFactor:1});const errors=[],stats=[];page.on('pageerror',e=>errors.push(e.message));page.on('response',r=>{if(r.status()>=400)errors.push(r.status()+' '+r.url())});await page.goto('http://localhost:8792/preview/');await page.waitForFunction(()=>window.ready);
for(const id of ['fab3000','fab9000']){
 await page.evaluate(id=>{select(id);view('hero')},id);
 for(const[t,label]of [[0,'folded'],[1.15,'rolling'],[2.4,'open']]){await page.evaluate(t=>setPose(t),t);await page.waitForTimeout(150);await page.screenshot({path:path.join(__dirname,'preview',id+'_'+label+'.png')});}
 const result=await page.evaluate(id=>{
  const model=models[id],rack=racks[id];const problems=[];let rackRef;
  for(let step=0;step<=48;step++){
   const t=step*.05;setPose(t);scene.updateMatrixWorld(true);
   const roll=model.getObjectByName('bomb_roll'),motion=model.getObjectByName('release_motion');
   const kit=model.getObjectByName('kit_spine');const kitBounds=new T.Box3().setFromObject(kit);const center=motion.getWorldPosition(new T.Vector3());
   const eyes=new T.Box3().setFromObject(model.getObjectByName('fittings'));
   const rb=new T.Box3().setFromObject(rack);const signature=[...rb.min.toArray(),...rb.max.toArray()].join();if(rackRef&&signature!==rackRef)problems.push('rack moved');rackRef=signature;
   if(step===0&&(kitBounds.max.y>=center.y||eyes.min.y<=center.y))problems.push('mounted orientation incorrect');
   if(step===48&&(kitBounds.min.y<=center.y||eyes.max.y>=center.y))problems.push('flight orientation incorrect');
   const forward=new T.Vector3(-1,0,0).applyQuaternion(roll.getWorldQuaternion(new T.Quaternion()));if(forward.distanceTo(new T.Vector3(-1,0,0))>1e-6)problems.push('roll changed longitudinal axis');
   for(const name of ['kit_wing_left','kit_wing_right']){const wing=new T.Box3().setFromObject(model.getObjectByName(name));if(wing.max.y>=rb.min.y)problems.push('wing reaches rack at '+t)}
  }
  let triangles=0,bad=0,degenerate=0;model.traverse(n=>{if(!n.isMesh)return;const p=n.geometry.attributes.position,u=n.geometry.attributes.uv;for(let i=0;i<p.count;i++){if(![p.getX(i),p.getY(i),p.getZ(i)].every(Number.isFinite)||u.getX(i)<0||u.getX(i)>1||u.getY(i)<0||u.getY(i)>1)bad++;}for(let i=0;i<p.count;i+=3){const a=new T.Vector3().fromBufferAttribute(p,i),b=new T.Vector3().fromBufferAttribute(p,i+1),c=new T.Vector3().fromBufferAttribute(p,i+2);if(b.sub(a).cross(c.sub(a)).length()<1e-9)degenerate++;triangles++;}});
  return{id,problems,triangles,bad,degenerate,sequenceSamples:49};
 },id);stats.push(result);errors.push(...result.problems);
 await page.evaluate(()=>view('top'));await page.waitForTimeout(100);await page.screenshot({path:path.join(__dirname,'preview',id+'_top.png')});
}
await page.click('#fold');await page.click('#play');await page.waitForTimeout(2800);const value=+(await page.inputValue('#pose'));if(value!==2.4)errors.push('animation did not complete');
// Render a deterministic demonstration, with pauses at the two endpoint poses.
await page.setViewportSize({width:1200,height:800});await page.evaluate(()=>{select('fab9000');view('hero')});const frames='/workspace/fab-glide-deliverables/roll_frames';fs.mkdirSync(frames,{recursive:true});for(let i=0;i<76;i++){const t=Math.max(0,Math.min(2.4,(i-12)/20));await page.evaluate(t=>setPose(t),t);await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))));await page.screenshot({path:path.join(frames,String(i).padStart(3,'0')+'.png')});}
fs.writeFileSync(path.join(__dirname,'validation.json'),JSON.stringify({errors,stats,animationComplete:value===2.4,scope:'asset geometry, preview sequence and sampled wing/rack vertical clearance; no game simulation'},null,2));console.log(JSON.stringify({errors,stats}));await browser.close();if(errors.length||stats.some(s=>s.bad||s.degenerate))process.exit(1);
})()
