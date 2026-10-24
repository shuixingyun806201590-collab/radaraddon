const {chromium}=require(process.env.PLAYWRIGHT_MODULE || 'C:/Users/3k9s/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const path=require('path'),fs=require('fs'),crypto=require('crypto');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.EDGE_PATH || 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',headless:true});
 const page=await browser.newPage({viewport:{width:1600,height:960}}),errors=[],badResponses=[];
 page.on('pageerror',e=>errors.push(e.message));page.on('console',e=>{if(e.type()==='error')errors.push(e.text())});
 page.on('response',r=>{if(r.status()>=400&&!r.url().endsWith('favicon.ico'))badResponses.push(r.url()+': '+r.status())});
 await page.goto('http://127.0.0.1:8785/preview/?rev=native-aspect-10');await page.waitForFunction(()=>window.ready);
 for(const [name,v,t] of [['hero','hero',0],['stock','stock',2.3],['launch','hero',5],['laid-200m','wide',16],['rope','rope',16],['blast-wide','wide',18.65],['blast-close','blast',18.65],['blast-developed','wide',19.25],['blast-late','blast',23.2],['spent','wide',28]]){
   await page.evaluate(([v,t,name])=>{view(v);if(name==='launch')document.querySelector('#follow').checked=true;seek(t,name==='launch')},[v,t,name]);
   await page.screenshot({path:path.join(__dirname,'preview/'+name+'.png')});
 }
 const result=await page.evaluate(async()=>{
   let nonFinite=0,maxHeadGap=0,maxSupportGap=0,minY=Infinity,maxSprites=0,maxFrags=0,maxRings=0,maxBatches=0;
   const samples=[0,.5,1.1,2.3,2.6,2.8,3.4,5,7,10,12.8,12.99,13,13.01,15,17.99,18,18.05,18.25,18.55,18.7,19.2,20.5,22.1,24.6,26,28],states=[];
   view('blast');
   for(const t of samples){seek(t);model.updateMatrixWorld(true);
     model.traverse(n=>{if(n.matrixWorld.elements.some(v=>!Number.isFinite(v)))nonFinite++});
     for(const side of [-1,1]){
       const base=new T.Vector3(side*5.75/16,6/16,9/16),cover=model.getObjectByName('launch_cover');
       const top=cover.localToWorld(new T.Vector3(side*5.75/16,(14.5-12)/16,(-8-14)/16));
       const support=model.getObjectByName('support_'+side),rod=model.getObjectByName('rod_'+side);
       maxSupportGap=Math.max(maxSupportGap,base.distanceTo(support.localToWorld(new T.Vector3(0,-.5,0))),top.distanceTo(rod.localToWorld(new T.Vector3(0,.5,0))));
     }
     maxHeadGap=Math.max(maxHeadGap,rope.current.headGap);
     for(let j=0;j<rope.current.rings*8*3;j++){if(!Number.isFinite(rope.position[j]))nonFinite++;if(j%3===1)minY=Math.min(minY,rope.position[j])}
     for(const b of fx.batches)for(const a of [b.p,b.uv,b.shape])if(a.some(x=>!Number.isFinite(x)))nonFinite++;
     maxSprites=Math.max(maxSprites,fx.stats.sprites);maxFrags=Math.max(maxFrags,fx.stats.fragments);maxRings=Math.max(maxRings,fx.stats.rings);maxBatches=Math.max(maxBatches,fx.stats.batches);
     states.push({t,payout:rope.current.payout,head:rope.getHead().toArray(),...fx.stats});
   }
   const framing=[];document.querySelector('#follow').checked=true;
   for(const t of [3,4,5,7,9,12,13]){seek(t,true);const p=rope.getHead().project(camera);framing.push({t,x:p.x,y:p.y})}
   document.querySelector('#follow').checked=false;view('blast');seek(16);const endpoint=rope.getHead().toArray(),lod=[];
   for(const d of [5,70,180,70,5]){
     rope.setViewDistance(d);const count=rope.geometry.drawRange.count;
     lod.push({d,rings:rope.current.rings,maxIndex:Math.max(...rope.geometry.index.array.slice(0,count)),uvEnd:rope.uv[(rope.current.rings*8-1)*2+1]});
   }
   let maxTransferDisplacement=0;
   for(let frame=380;frame<396;frame++){
     const a=rope.frames[frame],b=rope.frames[frame+1];
     for(let j=0;j<a.length;j+=3)maxTransferDisplacement=Math.max(maxTransferDisplacement,Math.hypot(a[j]-b[j],a[j+1]-b[j+1],a[j+2]-b[j+2]));
   }
   seek(18.65);const before=fx.large.p.slice(),beforeShape=fx.large.shape.slice(),beforeRope=rope.position.slice();seek(28);seek(18.65);
   const rewind=Math.max(...before.map((v,i)=>Math.abs(v-fx.large.p[i])),...beforeShape.map((v,i)=>Math.abs(v-fx.large.shape[i])),...beforeRope.map((v,i)=>Math.abs(v-rope.position[i])));
   const resources=[];
   for(let repeat=0;repeat<3;repeat++){
     for(const t of [0,5,13,18.05,18.3,18.65,20,23,28]){seek(t);renderer.render(scene,camera)}
     resources.push({...renderer.info.memory});
   }
   seek(17.99);const beforeBlast={...fx.stats};seek(28);const afterBlast={...fx.stats};
   const originRange=[Math.min(...fx.cells.map(c=>c.d)),Math.max(...fx.cells.map(c=>c.d))];
   const maxSampleGap=Math.max(...fx.cells.slice(1).map((c,i)=>c.d-fx.cells[i].d));
   const originalSeed=fx.seed;fx.setSeed(3011);const firstPattern=JSON.stringify(fx.cells);
   fx.setSeed(8127);const secondPattern=JSON.stringify(fx.cells);fx.setSeed(3011);
   const seededPattern={reproducible:firstPattern===JSON.stringify(fx.cells),different:firstPattern!==secondPattern};
   const seedBudgets=[];
   for(const seed of [1,3011,8127,77,24680,4294967295]){
     fx.setSeed(seed);let sprites=0,fragments=0;
     for(const t of [18.1,18.4,18.8,19.3,21,25,28]){seek(t);sprites=Math.max(sprites,fx.stats.sprites);fragments=Math.max(fragments,fx.stats.fragments)}
     seedBudgets.push({seed,sprites,fragments,plumes:fx.cells.reduce((n,c)=>n+c.plumes.length,0),rings:fx.cells.filter(c=>c.ring).length});
   }
   fx.setSeed(originalSeed);seek(28);
   const audio=[];const ac=new AudioContext();
   for(const src of ['./fx/jdam_explode_near.ogg','./fx/jdam_explode_far.ogg']){
     const buffer=await ac.decodeAudioData(await(await fetch(src)).arrayBuffer());audio.push({file:src,duration:buffer.duration});
   }await ac.close();
   return {samples,nonFinite,maxHeadGap,maxSupportGap,minY,endpoint,lod,maxTransferDisplacement,rewind,framing,
     maxSprites,maxFrags,maxRings,maxBatches,resources,beforeBlast,afterBlast,originRange,maxSampleGap,audio,states,seededPattern,seedBudgets};
 });
 const manifest=JSON.parse(fs.readFileSync(path.join(__dirname,'preview/fx/sources.json')));
 const hashes=manifest.assets.map(a=>({file:a.file,match:crypto.createHash('sha256').update(fs.readFileSync(path.join(__dirname,'preview/fx',a.file))).digest('hex')===a.sha256}));
 const failures=[];function check(ok,msg){if(!ok)failures.push(msg)}
 check(!errors.length&&!badResponses.length,'browser/shader/network errors');check(result.nonFinite===0,'non-finite transforms');
 check(result.maxHeadGap<.001&&result.maxSupportGap<.001,'attachment mismatch');check(Math.abs(result.endpoint[2]+200)<.001,'200m endpoint');
 check(result.minY>=-.008,'rope below floor');check(result.rewind===0,'rewind differs');check(result.maxTransferDisplacement<1,'stock-empty transfer discontinuity');
 check(result.framing.every(p=>Math.abs(p.x)<.95&&Math.abs(p.y)<.95),'rocket out of automatic view');
 check(result.lod.map(x=>x.rings).join(',')==='512,256,128,256,512','LOD tiers');check(result.lod.every(x=>x.maxIndex<x.rings*8),'LOD index bounds');
 check(Math.max(...result.lod.map(x=>x.uvEnd))-Math.min(...result.lod.map(x=>x.uvEnd))<1e-5,'LOD UV swim');
 check(result.originRange[0]===25&&result.originRange[1]===200&&result.maxSampleGap<4,'charged visual coverage');
 check(result.maxSprites<=180&&result.maxFrags<=270&&result.maxRings<=12&&result.maxBatches<=7,'FX budget');
 check(result.beforeBlast.sprites===0&&result.afterBlast.sprites===0&&result.afterBlast.fragments===0&&result.afterBlast.rings===0,'effect lifecycle');
 check(result.resources.every(r=>JSON.stringify(r)===JSON.stringify(result.resources[0])),'GPU resources grew on replay');check(hashes.every(h=>h.match),'texture/sound source hashes');
 check(result.seededPattern.reproducible&&result.seededPattern.different,'event random seed lifecycle');
 check(result.seedBudgets.every(s=>s.sprites<=180&&s.fragments<=270&&s.plumes<=90&&s.rings<=6),'seed variant budget');
 const report={pass:failures.length===0,failures,errors,badResponses,source:manifest.source_commit,hashes,...result};
 fs.writeFileSync(path.join(__dirname,'preview/validation.json'),JSON.stringify(report,null,2));
 console.log(JSON.stringify({pass:report.pass,failures,errors,badResponses,endpoint:result.endpoint,maxSprites:result.maxSprites,maxFrags:result.maxFrags,maxBatches:result.maxBatches,maxTransferDisplacement:result.maxTransferDisplacement,resources:result.resources}));
 await browser.close();if(failures.length)process.exitCode=1;
})().catch(e=>{console.error(e);process.exitCode=1});
