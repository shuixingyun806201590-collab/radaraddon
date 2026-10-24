const {chromium}=require('C:/Users/3k9s/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const path=require('path'),fs=require('fs');
(async()=>{
 const b=await chromium.launch({executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',headless:true});
 const p=await b.newPage({viewport:{width:1600,height:1000}}),errors=[];
 p.on('pageerror',e=>errors.push(e.message));p.on('response',r=>{if(r.status()>=400)errors.push(r.url()+':'+r.status())});
 await p.goto('http://127.0.0.1:8787/preview/');await p.waitForFunction(()=>window.ready,null,{timeout:20000});
 for(const [name,v,t] of [['hero','hero',0],['top','top',0],['side','side',0],['launch','hero',1.12],['blast','field',7],['empty','hero',11]]){
  await p.evaluate(([v,t])=>{view(v);seek(t);renderer.render(scene,camera)},[v,t]);
  await p.screenshot({path:path.join(__dirname,'screenshots',name+'.png')});
 }
 const checks=await p.evaluate(()=>{
  let nonFinite=0,maxFire=0,maxFragments=0,maxBatches=0;const states=[];
  for(const clip of ['salvo','single_fire']){
   selectMode(clip);
   for(const t of [0,.99,1,1.1,2,4,5.19,5.2,5.3,6,7,9,11,13,15,16,17.5]){
    seek(t);renderer.render(scene,camera);model.traverse(n=>{if(n.matrixWorld.elements.some(v=>!Number.isFinite(v)))nonFinite++});
    maxFire=Math.max(maxFire,fx.stats.fire);maxFragments=Math.max(maxFragments,fx.stats.fragments);maxBatches=Math.max(maxBatches,fx.stats.batches);
    for(const batch of fx.batches){for(let i=0;i<batch.count*4;i++){if(batch.shape[i*4]!==batch.shape[i*4+1])throw Error('Stretched FX');}if(batch.p.some(v=>!Number.isFinite(v)))nonFinite++}
    states.push({clip,t,ammo:document.querySelector('#ammo').textContent,visible:shots.filter(n=>n.scale.x>.01).length,...fx.stats});
   }
  }
  selectMode('salvo');seek(2);const before=shots.map(n=>n.matrixWorld.elements.slice());seek(17.5);seek(2);
  const rewind=shots.every((n,i)=>n.matrixWorld.elements.every((v,j)=>Math.abs(v-before[i][j])<1e-8));
  const resources=[];for(let i=0;i<3;i++){for(let t=0;t<=17.5;t+=.5){seek(t);renderer.render(scene,camera)}resources.push({...renderer.info.memory})}
  seek(17.5);const finalFx={...fx.stats};if(finalFx.fire||finalFx.rings||finalFx.fragments)throw Error('Final FX not faded');return{finalFx,nonFinite,maxFire,maxFragments,maxBatches,rewind,resources,states};
 });
 const result={errors,...checks};fs.writeFileSync(path.join(__dirname,'validation.json'),JSON.stringify(result,null,2));console.log(JSON.stringify({errors,nonFinite:checks.nonFinite,rewind:checks.rewind,maxFire:checks.maxFire,maxFragments:checks.maxFragments,resources:checks.resources}));
 await b.close();if(errors.length||checks.nonFinite||!checks.rewind)process.exit(1);
})();
